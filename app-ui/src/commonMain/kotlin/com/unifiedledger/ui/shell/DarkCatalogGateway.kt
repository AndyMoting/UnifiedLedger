package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.catalogFailureMessage
import com.unifiedledger.ui.catalogNoticeFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val DARK_CATALOG_UNWIRED_MESSAGE = "当前版本暂不支持目录管理"
internal const val DARK_CATALOG_READ_FAILED_MESSAGE = "暂时读不到目录数据，请稍后再试"
internal const val DARK_CATALOG_COMMAND_FAILED_MESSAGE = "操作失败，请稍后再试"
internal const val DARK_CATALOG_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重试"
private const val DARK_CATALOG_CONFLICT_MAX_RETRIES = 1

sealed interface DarkCatalogSnapshotResult {
    data class Loaded(
        val snapshot: CatalogSnapshotView,
    ) : DarkCatalogSnapshotResult

    data class Unavailable(
        val message: String,
    ) : DarkCatalogSnapshotResult
}

sealed interface DarkCatalogCommandResult {
    data class Succeeded(
        val notice: CatalogNotice,
        val noChange: Boolean = false,
    ) : DarkCatalogCommandResult

    data class Failed(
        val message: String,
        val failureCode: CatalogFailureCode? = null,
    ) : DarkCatalogCommandResult
}

/**
 * Platform-independent dark-shell catalog management seam for accounts and categories.
 * Every mutation runs inside a ledger operation lease with optimistic catalog-version checks.
 */
interface DarkCatalogGateway {
    val available: Boolean get() = false

    suspend fun loadCatalogSnapshot(): DarkCatalogSnapshotResult = DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun renameAccount(
        accountId: AccountId,
        newName: String,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun setAccountActive(
        accountId: AccountId,
        active: Boolean,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun createCategoryGroup(
        kind: CategoryKind,
        groupName: String,
        firstChildName: String,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun appendCategoryChild(
        parentId: CategoryId,
        name: String,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun renameCategory(
        categoryId: CategoryId,
        newName: String,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun setCategoryActive(
        categoryId: CategoryId,
        active: Boolean,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun enableCategoryGroup(
        parentId: CategoryId,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)

    suspend fun deleteCategory(
        categoryId: CategoryId,
    ): DarkCatalogCommandResult = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)
}

internal sealed interface DarkCatalogStepOutcome {
    data class Accepted(
        val notice: CatalogNotice = CatalogNotice("已保存", error = false),
    ) : DarkCatalogStepOutcome

    data class NoChange(
        val notice: CatalogNotice = CatalogNotice("已保存", error = false),
    ) : DarkCatalogStepOutcome

    data class Failed(
        val failureCode: CatalogFailureCode,
        val message: String = catalogFailureMessage(failureCode),
    ) : DarkCatalogStepOutcome
}

internal data class CatalogCommandLanding(
    val result: DarkCatalogCommandResult,
    val writeSucceeded: Boolean,
)

internal fun <T> landCatalogReadOutcome(
    outcome: LeaseOutcome<T>,
    isCurrentGeneration: (Generation) -> Boolean,
    notReady: () -> T,
    stale: () -> T,
): T =
    when (outcome) {
        LeaseOutcome.NotReady -> notReady()
        is LeaseOutcome.Completed ->
            if (isCurrentGeneration(outcome.generation)) {
                outcome.value
            } else {
                stale()
            }
    }

internal fun landCatalogWriteOutcome(
    outcome: LeaseOutcome<CatalogCommandLanding>,
    isCurrentGeneration: (Generation) -> Boolean,
    notReady: () -> DarkCatalogCommandResult,
    stale: () -> DarkCatalogCommandResult,
    onWriteSuccess: () -> Unit,
): DarkCatalogCommandResult =
    when (outcome) {
        LeaseOutcome.NotReady -> notReady()
        is LeaseOutcome.Completed -> {
            if (!isCurrentGeneration(outcome.generation)) {
                stale()
            } else {
                if (outcome.value.writeSucceeded) onWriteSuccess()
                outcome.value.result
            }
        }
    }

internal fun executeDarkCatalogCommandWithRetry(
    readSnapshot: () -> CatalogSnapshotView?,
    refreshCatalog: () -> Unit,
    onWriteSuccess: () -> Unit,
    maxConflictRetries: Int = DARK_CATALOG_CONFLICT_MAX_RETRIES,
    runCommand: (expectedCatalogVersion: Long) -> DarkCatalogStepOutcome,
): DarkCatalogCommandResult {
    var attempts = 0
    while (attempts <= maxConflictRetries) {
        val snapshot =
            try {
                readSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkCatalogCommandResult.Failed(DARK_CATALOG_READ_FAILED_MESSAGE)
            } ?: return DarkCatalogCommandResult.Failed(DARK_LEDGER_NOT_READY_MESSAGE)

        val step =
            try {
                runCommand(snapshot.catalogVersion)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
            }

        when (step) {
            is DarkCatalogStepOutcome.Accepted -> {
                refreshCatalog()
                onWriteSuccess()
                return DarkCatalogCommandResult.Succeeded(notice = step.notice, noChange = false)
            }

            is DarkCatalogStepOutcome.NoChange -> {
                refreshCatalog()
                onWriteSuccess()
                return DarkCatalogCommandResult.Succeeded(notice = step.notice, noChange = true)
            }

            is DarkCatalogStepOutcome.Failed -> {
                if (step.failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT) {
                    refreshCatalog()
                    if (attempts < maxConflictRetries) {
                        attempts += 1
                        continue
                    }
                }
                return DarkCatalogCommandResult.Failed(
                    message = step.message,
                    failureCode = step.failureCode,
                )
            }
        }
    }
    return DarkCatalogCommandResult.Failed(
        message = catalogFailureMessage(CatalogFailureCode.CATALOG_VERSION_CONFLICT),
        failureCode = CatalogFailureCode.CATALOG_VERSION_CONFLICT,
    )
}

class LedgerLeaseDarkCatalogGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
) : DarkCatalogGateway {
    override val available: Boolean
        get() = leaseScope.surfaces.catalogCommands

    override suspend fun loadCatalogSnapshot(): DarkCatalogSnapshotResult =
        withContext(Dispatchers.IO) {
            try {
                val outcome =
                    leaseScope.leasedCurrentGraph { facade, _ ->
                        val snapshot =
                            facade.catalogSnapshot()
                                ?: return@leasedCurrentGraph DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_UNWIRED_MESSAGE)
                        DarkCatalogSnapshotResult.Loaded(snapshot)
                    }
                landCatalogReadOutcome(
                    outcome = outcome,
                    isCurrentGeneration = leaseScope::isCurrentGeneration,
                    notReady = { DarkCatalogSnapshotResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
                    stale = { DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun renameAccount(
        accountId: AccountId,
        newName: String,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.renameAccount(facade.ledgerId, accountId, newName.trim(), expectedVersion)
        }

    override suspend fun setAccountActive(
        accountId: AccountId,
        active: Boolean,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.setAccountActive(facade.ledgerId, accountId, active, expectedVersion)
        }

    override suspend fun createCategoryGroup(
        kind: CategoryKind,
        groupName: String,
        firstChildName: String,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.createCategoryGroup(
                ledgerId = facade.ledgerId,
                kind = kind,
                groupName = groupName.trim(),
                firstChildName = firstChildName.trim(),
                expectedCatalogVersion = expectedVersion,
            )
        }

    override suspend fun appendCategoryChild(
        parentId: CategoryId,
        name: String,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.appendCategoryChild(
                ledgerId = facade.ledgerId,
                parentId = parentId,
                name = name.trim(),
                expectedCatalogVersion = expectedVersion,
            )
        }

    override suspend fun renameCategory(
        categoryId: CategoryId,
        newName: String,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.renameCategory(
                ledgerId = facade.ledgerId,
                categoryId = categoryId,
                newName = newName.trim(),
                expectedCatalogVersion = expectedVersion,
            )
        }

    override suspend fun setCategoryActive(
        categoryId: CategoryId,
        active: Boolean,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.setCategoryActive(
                ledgerId = facade.ledgerId,
                categoryId = categoryId,
                active = active,
                expectedCatalogVersion = expectedVersion,
            )
        }

    override suspend fun enableCategoryGroup(
        parentId: CategoryId,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.enableCategoryGroup(
                ledgerId = facade.ledgerId,
                parentId = parentId,
                expectedCatalogVersion = expectedVersion,
            )
        }

    override suspend fun deleteCategory(
        categoryId: CategoryId,
    ): DarkCatalogCommandResult =
        runCatalogCommand { facade, expectedVersion ->
            val command = facade.executeCatalogCommand ?: return@runCatalogCommand null
            command.deleteCategory(
                ledgerId = facade.ledgerId,
                categoryId = categoryId,
                expectedCatalogVersion = expectedVersion,
            )
        }

    private suspend fun runCatalogCommand(
        invoke: (facade: P503LedgerFacade, expectedCatalogVersion: Long) -> CatalogCommandResult?,
    ): DarkCatalogCommandResult {
        if (!available) return DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE)
        return withContext(Dispatchers.IO) {
            try {
                val outcome =
                    leaseScope.leasedCurrentGraph<CatalogCommandLanding> { facade, generation ->
                        if (facade.executeCatalogCommand == null) {
                            return@leasedCurrentGraph CatalogCommandLanding(
                                result = DarkCatalogCommandResult.Failed(DARK_CATALOG_UNWIRED_MESSAGE),
                                writeSucceeded = false,
                            )
                        }
                        var writeSucceeded = false
                        val result =
                            executeDarkCatalogCommandWithRetry(
                                readSnapshot = { facade.catalogSnapshot() },
                                refreshCatalog = { facade.refreshCatalog() },
                                onWriteSuccess = {
                                    writeSucceeded = leaseScope.isCurrentGeneration(generation)
                                },
                            ) { expectedVersion ->
                                val raw =
                                    invoke(facade, expectedVersion)
                                        ?: return@executeDarkCatalogCommandWithRetry DarkCatalogStepOutcome.Failed(
                                            failureCode = CatalogFailureCode.CATALOG_CONSTRAINT_VIOLATION,
                                            message = DARK_CATALOG_UNWIRED_MESSAGE,
                                        )
                                raw.toStepOutcome()
                            }
                        CatalogCommandLanding(result = result, writeSucceeded = writeSucceeded)
                    }
                landCatalogWriteOutcome(
                    outcome = outcome,
                    isCurrentGeneration = leaseScope::isCurrentGeneration,
                    notReady = { DarkCatalogCommandResult.Failed(DARK_LEDGER_NOT_READY_MESSAGE) },
                    stale = { DarkCatalogCommandResult.Failed(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                    onWriteSuccess = onWriteSuccess,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
            }
        }
    }
}

private fun CatalogCommandResult.toStepOutcome(): DarkCatalogStepOutcome =
    when (this) {
        is CatalogCommandResult.Accepted -> DarkCatalogStepOutcome.Accepted(catalogNoticeFor(this))
        is CatalogCommandResult.NoChange -> DarkCatalogStepOutcome.NoChange(catalogNoticeFor(this))
        is CatalogCommandResult.Rejected ->
            DarkCatalogStepOutcome.Failed(
                failureCode = failureCode,
                message = catalogNoticeFor(this).message,
            )
        is CatalogCommandResult.Conflict ->
            DarkCatalogStepOutcome.Failed(
                failureCode = failureCode,
                message = catalogNoticeFor(this).message,
            )
    }
