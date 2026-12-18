package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Round 4.5 out-of-box catalog: a small, idempotent baseline of everyday accounts and categories.
// The existing 默认支付账户 and 餐饮 -> 早餐 are never touched; every write checks the current
// snapshot first, refreshes the shared catalog after each write and retries a bounded number of
// version conflicts. A failure degrades silently so startup is never blocked.

internal const val DARK_CATALOG_BOOTSTRAP_MAX_RETRIES = 2

internal data class DarkBaselineAccount(
    val kind: AccountKind,
    val name: String,
)

internal data class DarkBaselineCategoryGroup(
    val kind: CategoryKind,
    val groupName: String,
    val children: List<String>,
)

internal val DARK_BASELINE_ACCOUNTS: List<DarkBaselineAccount> =
    listOf(
        DarkBaselineAccount(AccountKind.ASSET, "微信零钱"),
        DarkBaselineAccount(AccountKind.ASSET, "支付宝"),
        DarkBaselineAccount(AccountKind.ASSET, "银行卡"),
        DarkBaselineAccount(AccountKind.ASSET, "现金"),
        DarkBaselineAccount(AccountKind.LIABILITY, "信用卡"),
        DarkBaselineAccount(AccountKind.LIABILITY, "花呗"),
    )

internal val DARK_BASELINE_CATEGORY_GROUPS: List<DarkBaselineCategoryGroup> =
    listOf(
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "餐饮", listOf("正餐", "饮品零食", "外卖")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "交通", listOf("公交地铁", "打车", "加油停车")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "购物", listOf("日用百货", "服饰鞋包", "数码家电")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "居家", listOf("房租物业", "水电燃气", "通讯网费")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "娱乐", listOf("休闲娱乐", "会员订阅")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "医疗", listOf("看病买药")),
        DarkBaselineCategoryGroup(CategoryKind.EXPENSE, "其他支出", listOf("其他支出")),
        DarkBaselineCategoryGroup(CategoryKind.INCOME, "工资薪酬", listOf("工资", "奖金")),
        DarkBaselineCategoryGroup(CategoryKind.INCOME, "副业理财", listOf("理财收益", "兼职外快")),
        DarkBaselineCategoryGroup(CategoryKind.INCOME, "人情往来", listOf("红包转账", "报销退款")),
        DarkBaselineCategoryGroup(CategoryKind.INCOME, "其他收入", listOf("其他收入")),
    )

data class DarkCatalogBootstrapResult(
    val createdCount: Int = 0,
) {
    val changed: Boolean get() = createdCount > 0
}

/** A brand-new ledger has at most the default payment account and no income category yet. */
internal fun isMinimalCatalog(snapshot: CatalogSnapshotView): Boolean =
    snapshot.manageableAccounts.size <= 1 &&
        snapshot.categories.none { it.kind == CategoryKind.INCOME }

/**
 * The pure-ish bootstrap core: every read/write is injected so the same logic is exercised by
 * the unit tests without a database. It keeps its own snapshot view and refreshes after each
 * accepted write, so version conflicts are retried against the latest catalog version.
 */
internal class DarkCatalogBootstrapEngine(
    private val readSnapshot: () -> CatalogSnapshotView?,
    private val createAccount: (String, AccountKind, Long) -> CatalogCommandResult,
    private val createCategoryGroup: (CategoryKind, String, String, Long) -> CatalogCommandResult,
    private val appendCategoryChild: (CategoryId, String, Long) -> CatalogCommandResult,
    private val refresh: () -> Unit,
    private val maxVersionRetries: Int = DARK_CATALOG_BOOTSTRAP_MAX_RETRIES,
) {
    private var snapshot: CatalogSnapshotView? = null
    private var createdCount = 0

    fun run(minimalOnly: Boolean): DarkCatalogBootstrapResult {
        val initial = readSnapshot() ?: return DarkCatalogBootstrapResult()
        snapshot = initial
        if (minimalOnly && !isMinimalCatalog(initial)) return DarkCatalogBootstrapResult()
        for (account in DARK_BASELINE_ACCOUNTS) ensureAccount(account)
        for (group in DARK_BASELINE_CATEGORY_GROUPS) ensureCategoryGroup(group)
        return DarkCatalogBootstrapResult(createdCount)
    }

    private fun ensureAccount(baseline: DarkBaselineAccount) {
        executeWithRetry(
            alreadyExists = { accountExists(baseline.kind, baseline.name) },
            action = { version -> createAccount(baseline.name, baseline.kind, version) },
        )
    }

    private fun ensureCategoryGroup(group: DarkBaselineCategoryGroup) {
        val firstChild = group.children.firstOrNull() ?: return
        if (findGroup(group.kind, group.groupName) == null) {
            executeWithRetry(
                alreadyExists = { findGroup(group.kind, group.groupName) != null },
                action = { version -> createCategoryGroup(group.kind, group.groupName, firstChild, version) },
            )
        }
        val groupId = findGroup(group.kind, group.groupName)?.categoryId ?: return
        for (child in group.children) {
            executeWithRetry(
                alreadyExists = { categoryExists(group.kind, groupId, child) },
                action = { version -> appendCategoryChild(groupId, child, version) },
            )
        }
    }

    private fun executeWithRetry(
        alreadyExists: () -> Boolean,
        action: (Long) -> CatalogCommandResult,
    ): CatalogCommandResult? {
        var attempts = 0
        while (attempts <= maxVersionRetries) {
            if (alreadyExists()) return null
            val current = snapshot ?: return null
            val result = action(current.catalogVersion)
            when {
                result is CatalogCommandResult.Accepted -> {
                    createdCount += 1
                    reloadAfterWrite()
                    return result
                }

                result is CatalogCommandResult.NoChange -> {
                    reloadAfterWrite()
                    return result
                }

                result.isCatalogVersionConflict() -> {
                    attempts += 1
                    reloadAfterWrite()
                }

                result.isCatalogNameConflict() -> {
                    reloadAfterWrite()
                    return result
                }

                else -> return result
            }
        }
        return null
    }

    private fun reloadAfterWrite() {
        runCatching { refresh() }
        val refreshed = runCatching { readSnapshot() }.getOrNull()
        if (refreshed != null) snapshot = refreshed
    }

    private fun accountExists(
        kind: AccountKind,
        name: String,
    ): Boolean = snapshot?.manageableAccounts?.any { it.kind == kind && it.name == name } == true

    private fun findGroup(
        kind: CategoryKind,
        name: String,
    ): CategoryTreeView? = snapshot?.categories?.firstOrNull { it.kind == kind && it.parentId == null && it.name == name }

    private fun categoryExists(
        kind: CategoryKind,
        parentId: CategoryId,
        name: String,
    ): Boolean = snapshot?.categories?.any { it.kind == kind && it.parentId == parentId && it.name == name } == true
}

private fun CatalogCommandResult.isCatalogVersionConflict(): Boolean = this is CatalogCommandResult.Conflict && failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT

private fun CatalogCommandResult.isCatalogNameConflict(): Boolean =
    when (this) {
        is CatalogCommandResult.Rejected -> failureCode == CatalogFailureCode.CATALOG_NAME_CONFLICT
        is CatalogCommandResult.Conflict -> failureCode == CatalogFailureCode.CATALOG_NAME_CONFLICT
        else -> false
    }

/** User-facing copy of a catalog failure code (never echoes the internal token). */
internal fun darkCatalogFailureMessage(code: CatalogFailureCode): String =
    when (code) {
        CatalogFailureCode.CATALOG_NAME_EMPTY -> "请填写名称"
        CatalogFailureCode.CATALOG_NAME_TOO_LONG -> "名称太长了"
        CatalogFailureCode.CATALOG_NAME_INVALID -> "名称包含不支持的字符"
        CatalogFailureCode.CATALOG_NAME_CONFLICT -> "已有同名项目，请换一个名称"
        CatalogFailureCode.CATALOG_VERSION_CONFLICT -> "账本刚被其他操作更新，请重试"
        CatalogFailureCode.ACCOUNT_KIND_NOT_MANAGEABLE -> "只能新建资产或负债账户"
        CatalogFailureCode.ACCOUNT_NOT_MANAGEABLE -> "这个账户不能修改"
        CatalogFailureCode.CATALOG_OBJECT_NOT_FOUND -> "找不到这个项目，请刷新后重试"
        CatalogFailureCode.PARENT_INACTIVE -> "上级分类已停用"
        else -> "操作没有成功，请稍后再试"
    }

/** Process-wide, ledger-deduplicated entry point used by the shell and the 「我的」 screen. */
internal object DarkCatalogBootstrapper {
    private val mutex = Mutex()
    private val autoCheckedLedgerIds = mutableSetOf<String>()

    suspend fun onShellMounted(leaseScope: LedgerLeaseScope): DarkCatalogBootstrapResult {
        val ledgerKey = runCatching { leaseScope.ledgerId.value }.getOrNull() ?: return DarkCatalogBootstrapResult()
        return mutex.withLock {
            if (ledgerKey in autoCheckedLedgerIds) return DarkCatalogBootstrapResult()
            val result = bootstrapInLease(leaseScope, minimalOnly = true)
            autoCheckedLedgerIds.add(ledgerKey)
            result
        }
    }

    suspend fun onManualRequest(leaseScope: LedgerLeaseScope): DarkCatalogBootstrapResult {
        val ledgerKey = runCatching { leaseScope.ledgerId.value }.getOrNull()
        return mutex.withLock {
            val result = bootstrapInLease(leaseScope, minimalOnly = false)
            if (ledgerKey != null) autoCheckedLedgerIds.add(ledgerKey)
            result
        }
    }

    private suspend fun bootstrapInLease(
        leaseScope: LedgerLeaseScope,
        minimalOnly: Boolean,
    ): DarkCatalogBootstrapResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> bootstrapFacade(facade, minimalOnly) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkCatalogBootstrapResult()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogBootstrapResult()
            }
        }

    private fun bootstrapFacade(
        facade: P503LedgerFacade,
        minimalOnly: Boolean,
    ): DarkCatalogBootstrapResult {
        val command = facade.executeCatalogCommand ?: return DarkCatalogBootstrapResult()
        val engine =
            DarkCatalogBootstrapEngine(
                readSnapshot = { runCatching { facade.catalogSnapshot() }.getOrNull() },
                createAccount = { name, kind, version -> command.createAccount(facade.ledgerId, name, kind, version) },
                createCategoryGroup = { kind, groupName, firstChild, version ->
                    command.createCategoryGroup(facade.ledgerId, kind, groupName, firstChild, version)
                },
                appendCategoryChild = { parentId, name, version ->
                    command.appendCategoryChild(facade.ledgerId, parentId, name, version)
                },
                refresh = { facade.refreshCatalog() },
            )
        return try {
            engine.run(minimalOnly)
        } catch (failure: Exception) {
            DarkCatalogBootstrapResult()
        }
    }
}
