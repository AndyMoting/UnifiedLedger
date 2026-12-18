package com.unifiedledger.ui

import com.unifiedledger.application.CatalogCommandReceipt
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogReceiptOutcome
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_BASELINE_ACCOUNTS
import com.unifiedledger.ui.shell.DARK_BASELINE_CATEGORY_GROUPS
import com.unifiedledger.ui.shell.DarkCatalogBootstrapEngine
import com.unifiedledger.ui.shell.isMinimalCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkCatalogBootstrapperTest {
    private val cny = CurrencyUnit("CNY", 2)
    private var nextId = 0

    private class FakeCatalog {
        var version: Long = 1L
        val accounts = mutableListOf<ManageableAccountView>()
        val categories = mutableListOf<CategoryTreeView>()
        var refreshCalls = 0
        var commandCalls = 0
        var failFirstCreateWithVersionConflict = false
        var failFirstCreateWithNameConflict = false
        var accountAttempts = 0

        fun snapshot(): CatalogSnapshotView =
            CatalogSnapshotView(
                catalogVersion = version,
                manageableAccounts = accounts.toList(),
                categories = categories.toList(),
            )

        fun receipt(): CatalogCommandReceipt =
            CatalogCommandReceipt(
                requestId = CatalogRequestId("req-${version + 1}"),
                outcome = CatalogReceiptOutcome.ACCEPTED,
                newCatalogVersion = version + 1,
            )
    }

    private fun engineFor(catalog: FakeCatalog): DarkCatalogBootstrapEngine =
        DarkCatalogBootstrapEngine(
            readSnapshot = { catalog.snapshot() },
            createAccount = { name, kind, expectedVersion ->
                catalog.commandCalls += 1
                catalog.accountAttempts += 1
                if (catalog.failFirstCreateWithVersionConflict && catalog.accountAttempts == 1) {
                    catalog.version += 1
                    CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else if (catalog.failFirstCreateWithNameConflict && catalog.accountAttempts == 1) {
                    CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
                } else if (expectedVersion != catalog.version) {
                    CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else if (catalog.accounts.any { it.kind == kind && it.name == name }) {
                    CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
                } else {
                    catalog.version += 1
                    catalog.accounts +=
                        ManageableAccountView(
                            accountId = AccountId("acc-${nextId++}"),
                            name = name,
                            kind = kind,
                            currency = cny,
                            active = true,
                            balanceMinorUnits = null,
                        )
                    CatalogCommandResult.Accepted(catalog.receipt())
                }
            },
            createCategoryGroup = { kind, groupName, firstChild, expectedVersion ->
                catalog.commandCalls += 1
                if (expectedVersion != catalog.version) {
                    CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else {
                    catalog.version += 1
                    val groupId = CategoryId("cat-${nextId++}")
                    catalog.categories +=
                        CategoryTreeView(
                            categoryId = groupId,
                            parentId = null,
                            name = groupName,
                            kind = kind,
                            active = true,
                            postingAccountId = null,
                        )
                    catalog.categories +=
                        CategoryTreeView(
                            categoryId = CategoryId("cat-${nextId++}"),
                            parentId = groupId,
                            name = firstChild,
                            kind = kind,
                            active = true,
                            postingAccountId = AccountId("posting-${nextId++}"),
                        )
                    CatalogCommandResult.Accepted(catalog.receipt())
                }
            },
            appendCategoryChild = { parentId, name, expectedVersion ->
                catalog.commandCalls += 1
                if (expectedVersion != catalog.version) {
                    CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else if (catalog.categories.any { it.parentId == parentId && it.name == name }) {
                    CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
                } else {
                    catalog.version += 1
                    val parentKind = catalog.categories.firstOrNull { it.categoryId == parentId }?.kind ?: CategoryKind.EXPENSE
                    catalog.categories +=
                        CategoryTreeView(
                            categoryId = CategoryId("cat-${nextId++}"),
                            parentId = parentId,
                            name = name,
                            kind = parentKind,
                            active = true,
                            postingAccountId = AccountId("posting-${nextId++}"),
                        )
                    CatalogCommandResult.Accepted(catalog.receipt())
                }
            },
            refresh = { catalog.refreshCalls += 1 },
        )

    private fun defaultAccount(): ManageableAccountView =
        ManageableAccountView(
            accountId = AccountId("asset-payment-local"),
            name = "默认支付账户",
            kind = AccountKind.ASSET,
            currency = cny,
            active = true,
            balanceMinorUnits = null,
        )

    private fun seedFoodGroup(catalog: FakeCatalog) {
        val groupId = CategoryId("expense-category-food")
        catalog.categories +=
            CategoryTreeView(
                categoryId = groupId,
                parentId = null,
                name = "餐饮",
                kind = CategoryKind.EXPENSE,
                active = true,
                postingAccountId = null,
            )
        catalog.categories +=
            CategoryTreeView(
                categoryId = CategoryId("expense-category-breakfast"),
                parentId = groupId,
                name = "早餐",
                kind = CategoryKind.EXPENSE,
                active = true,
                postingAccountId = AccountId("expense-account-local"),
            )
    }

    @Test
    fun minimalDetectionRequiresAtMostOneAccountAndNoIncomeCategory() {
        val empty = CatalogSnapshotView(1L, emptyList(), emptyList())
        assertTrue(isMinimalCatalog(empty))

        val oneAccount = CatalogSnapshotView(1L, listOf(defaultAccount()), emptyList())
        assertTrue(isMinimalCatalog(oneAccount))

        val twoAccounts = CatalogSnapshotView(1L, listOf(defaultAccount(), defaultAccount().copy(accountId = AccountId("a2"))), emptyList())
        assertFalse(isMinimalCatalog(twoAccounts))

        val withIncomeCategory =
            CatalogSnapshotView(
                1L,
                listOf(defaultAccount()),
                listOf(
                    CategoryTreeView(
                        categoryId = CategoryId("c-income"),
                        parentId = null,
                        name = "工资薪酬",
                        kind = CategoryKind.INCOME,
                        active = true,
                        postingAccountId = null,
                    ),
                ),
            )
        assertFalse(isMinimalCatalog(withIncomeCategory))
    }

    @Test
    fun firstRunCreatesBaselineAndSecondRunIsIdempotent() {
        val catalog = FakeCatalog()
        catalog.accounts += defaultAccount()
        seedFoodGroup(catalog)
        val engine = engineFor(catalog)

        val first = engine.run(minimalOnly = true)
        assertTrue(first.changed)
        assertTrue(catalog.accounts.any { it.name == "默认支付账户" })
        DARK_BASELINE_ACCOUNTS.forEach { baseline ->
            assertEquals(
                1,
                catalog.accounts.count { it.kind == baseline.kind && it.name == baseline.name },
                "expected exactly one ${baseline.name}",
            )
        }
        val foodGroup = catalog.categories.single { it.parentId == null && it.name == "餐饮" && it.kind == CategoryKind.EXPENSE }
        assertTrue(catalog.categories.any { it.parentId == foodGroup.categoryId && it.name == "早餐" })
        DARK_BASELINE_CATEGORY_GROUPS.forEach { baseline ->
            val group = catalog.categories.single { it.parentId == null && it.kind == baseline.kind && it.name == baseline.groupName }
            baseline.children.forEach { child ->
                assertEquals(
                    1,
                    catalog.categories.count { it.parentId == group.categoryId && it.kind == baseline.kind && it.name == child },
                    "expected exactly one ${baseline.groupName}/$child",
                )
            }
        }

        val accountCount = catalog.accounts.size
        val categoryCount = catalog.categories.size
        val commandsAfterFirst = catalog.commandCalls

        val second = engineFor(catalog).run(minimalOnly = false)
        assertFalse(second.changed)
        assertEquals(accountCount, catalog.accounts.size)
        assertEquals(categoryCount, catalog.categories.size)
        assertEquals(commandsAfterFirst, catalog.commandCalls)
    }

    @Test
    fun versionConflictIsRetriedAndRefreshRunsAfterWrites() {
        val catalog = FakeCatalog()
        catalog.failFirstCreateWithVersionConflict = true
        val engine = engineFor(catalog)

        val result = engine.run(minimalOnly = true)

        assertTrue(result.changed)
        assertEquals(1, catalog.accounts.count { it.kind == AccountKind.ASSET && it.name == "微信零钱" })
        assertTrue(catalog.refreshCalls > 0)
        // The first account conflicted once before succeeding, and every remaining baseline account was created once.
        assertEquals(DARK_BASELINE_ACCOUNTS.size + 1, catalog.accountAttempts)
        assertTrue(catalog.categories.any { it.kind == CategoryKind.INCOME && it.name == "其他收入" })
    }

    @Test
    fun nameConflictIsTreatedAsAlreadyExisting() {
        val catalog = FakeCatalog()
        catalog.failFirstCreateWithNameConflict = true
        val engine = engineFor(catalog)

        val result = engine.run(minimalOnly = true)

        assertTrue(result.changed)
        assertEquals(0, catalog.accounts.count { it.name == "微信零钱" })
        assertTrue(catalog.accounts.any { it.name == "支付宝" })
    }

    @Test
    fun nonMinimalCatalogIsSkippedByAutoBootstrapButManualTriggerAddsMissing() {
        val catalog = FakeCatalog()
        catalog.accounts += defaultAccount()
        catalog.accounts +=
            ManageableAccountView(
                accountId = AccountId("a-cash"),
                name = "现金",
                kind = AccountKind.ASSET,
                currency = cny,
                active = true,
                balanceMinorUnits = null,
            )

        val auto = engineFor(catalog).run(minimalOnly = true)
        assertFalse(auto.changed)
        assertEquals(0, catalog.commandCalls)

        val manual = engineFor(catalog).run(minimalOnly = false)
        assertTrue(manual.changed)
        assertTrue(catalog.accounts.any { it.name == "微信零钱" })
        assertTrue(catalog.categories.any { it.kind == CategoryKind.INCOME && it.name == "工资" })
    }
}
