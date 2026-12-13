package com.unifiedledger.application

import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CatalogWrite
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-376 batch 2: the lazy fallback-category owner.
 *
 * The fake commit boundary applies the real domain writes to an in-memory catalog, so the tests
 * observe the actual leaf rule and the actual name/version conflict surfaces. The write count is
 * the load-bearing assertion: a reused fallback costs ZERO commits, and only the requested
 * fallbacks are ever created.
 */
class D376ImportFallbackCategoryTest {
    private val ledgerId = LedgerId("ledger-fallback")
    private val currency = CurrencyUnit("CNY", 2)
    private val expensePostingAccountId = AccountId("expense-posting")
    private val incomePostingAccountId = AccountId("income-posting")
    private val expensePostingAccount =
        Account(
            id = expensePostingAccountId,
            ledgerId = ledgerId,
            kind = AccountKind.EXPENSE,
            currency = currency,
            ownedByUser = false,
            realAccount = false,
            name = "隐藏费用过账账户",
        )
    private val incomePostingAccount =
        Account(
            id = incomePostingAccountId,
            ledgerId = ledgerId,
            kind = AccountKind.INCOME,
            currency = currency,
            ownedByUser = false,
            realAccount = false,
            name = "隐藏收入过账账户",
        )

    @Test
    fun anExistingValidLeafIsReusedWithZeroWrites() {
        val parent = group("category-group-other-expense", CategoryKind.EXPENSE, "其他支出")
        val leaf =
            leaf(
                id = "category-other-expense",
                parent = parent,
                postingAccountId = expensePostingAccountId,
                kind = CategoryKind.EXPENSE,
                name = "其他支出",
            )
        val world = World(catalogOf(accounts = listOf(expensePostingAccount), categories = listOf(parent, leaf)))
        val useCase = useCase(world)

        assertEquals(leaf.id, useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME))
        assertEquals(0, world.commitCount, "a hit must never write")
    }

    @Test
    fun onlyTheRequestedFallbacksAreCreated() {
        val world = World(catalogOf(accounts = emptyList(), categories = emptyList()))
        val useCase = useCase(world)

        val fallbacks =
            useCase.ensureStandardFallbacks(
                ledgerId = ledgerId,
                needExpenseOther = true,
                needIncomeOther = true,
                needRedPacketExpense = false,
                needRedPacketIncome = false,
            )

        assertNotNull(fallbacks.otherExpenseCategoryId)
        assertNotNull(fallbacks.otherIncomeCategoryId)
        assertNull(fallbacks.wechatRedPacketExpenseCategoryId, "an unrequested fallback is never created")
        assertNull(fallbacks.wechatRedPacketIncomeCategoryId)
        val names = world.categories.map { it.name }
        assertTrue(IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME in names)
        assertTrue(IMPORT_FALLBACK_INCOME_CATEGORY_NAME in names)
        assertTrue(IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME !in names)

        val expenseLeaf = world.categories.first { it.id == fallbacks.otherExpenseCategoryId }
        val incomeLeaf = world.categories.first { it.id == fallbacks.otherIncomeCategoryId }
        assertEquals(CategoryKind.EXPENSE, expenseLeaf.kind)
        assertEquals(CategoryKind.INCOME, incomeLeaf.kind)
    }

    @Test
    fun anActiveTopLevelGroupSameNameIsExtendedWithAChild() {
        val parent = group("category-group-existing", CategoryKind.EXPENSE, "其他支出")
        val world = World(catalogOf(accounts = listOf(expensePostingAccount), categories = listOf(parent)))
        val useCase = useCase(world)

        val created = useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME)

        assertNotNull(created)
        assertEquals(1, world.commitCount)
        val leaf = world.categories.first { it.id == created }
        assertEquals(parent.id, leaf.parentId)
        assertEquals(CategoryKind.EXPENSE, leaf.kind)
        assertEquals(AccountId("posting-account-1"), leaf.postingAccountId)
    }

    @Test
    fun aVersionConflictReusesAConcurrentlyCreatedLeaf() {
        val world = World(catalogOf(accounts = listOf(expensePostingAccount), categories = emptyList()))
        val concurrentParent = group("category-group-concurrent", CategoryKind.EXPENSE, "其他支出")
        val concurrentLeaf =
            leaf(
                id = "category-concurrent-expense",
                parent = concurrentParent,
                postingAccountId = expensePostingAccountId,
                kind = CategoryKind.EXPENSE,
                name = "其他支出",
            )
        world.onNextCommit = {
            world.seed(catalogOf(accounts = listOf(expensePostingAccount), categories = listOf(concurrentParent, concurrentLeaf)))
        }
        world.nextCommitResult = CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
        val useCase = useCase(world)

        assertEquals(
            concurrentLeaf.id,
            useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME),
        )
        assertEquals(1, world.commitCount, "the retry must reuse the concurrent writer's leaf, not commit again")
    }

    @Test
    fun aVersionConflictWithoutAConcurrentLeafRetriesOnTheLatestVersion() {
        val world = World(catalogOf(accounts = listOf(expensePostingAccount), categories = emptyList()))
        world.nextCommitResult = CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
        val useCase = useCase(world)

        val created = useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME)

        assertNotNull(created)
        assertEquals(2, world.commitCount, "one conflict, then one successful retry")
        val leaf = world.categories.first { it.id == created }
        assertEquals("其他支出", leaf.name)
        assertEquals(CategoryKind.EXPENSE, leaf.kind)
    }

    @Test
    fun theSameNameProducesDistinctExpenseAndIncomeLeaves() {
        val world = World(catalogOf(accounts = listOf(expensePostingAccount, incomePostingAccount), categories = emptyList()))
        val useCase = useCase(world)

        val expense =
            useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME)
        val income =
            useCase.ensureFallbackCategory(ledgerId, CategoryKind.INCOME, IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME)

        assertNotNull(expense)
        assertNotNull(income)
        assertNotEquals(expense, income)
        assertEquals(CategoryKind.EXPENSE, world.categories.first { it.id == expense }.kind)
        assertEquals(CategoryKind.INCOME, world.categories.first { it.id == income }.kind)
    }

    @Test
    fun anInactiveSameNameGroupIsAvoidedWithTheImportQualifiedGroupName() {
        val inactiveParent =
            group("category-group-inactive", CategoryKind.EXPENSE, "其他支出").copy(active = false)
        val world = World(catalogOf(accounts = listOf(expensePostingAccount), categories = listOf(inactiveParent)))
        val useCase = useCase(world)

        val created = useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME)

        assertNotNull(created)
        val leaf = world.categories.first { it.id == created }
        val parent = assertNotNull(leaf.parentId?.let { parentId -> world.categories.first { it.id == parentId } })
        assertEquals("其他支出（导入）", parent.name)
        assertTrue(parent.active)
        assertEquals("其他支出", leaf.name, "the leaf keeps the requested fallback name")
    }

    @Test
    fun aLeafUnderAnInactiveParentIsNotReused() {
        val inactiveParent =
            group("category-group-inactive", CategoryKind.EXPENSE, "其他支出").copy(active = false)
        val staleLeaf =
            leaf(
                id = "category-stale-expense",
                parent = inactiveParent,
                postingAccountId = expensePostingAccountId,
                kind = CategoryKind.EXPENSE,
                name = "其他支出",
            )
        val world =
            World(
                catalogOf(
                    accounts = listOf(expensePostingAccount),
                    categories = listOf(inactiveParent, staleLeaf),
                ),
            )
        val useCase = useCase(world)

        val created = useCase.ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME)

        assertNotNull(created)
        assertNotEquals(staleLeaf.id, created, "an inactive parent's leaf must fall to the next level")
    }

    // ---- fixtures ----

    /** The fake world's current categories, split out so tests avoid a long member chain. */
    private val World.categories: List<Category>
        get() = authority.catalog.categories

    private fun useCase(world: World): EnsureImportFallbackCategory {
        var requestCounter = 0
        var entityCounter = 0
        val command =
            ExecuteCatalogCommand(
                commitPort = world,
                requestIdSource = CatalogManagementRequestIdSource { CatalogRequestId("request-${requestCounter++}") },
                entityIdSource =
                    CatalogEntityIdSource {
                        entityCounter += 1
                        CatalogEntityIds(
                            manageableAccountId = AccountId("managed-account-$entityCounter"),
                            postingAccountId = AccountId("posting-account-$entityCounter"),
                            parentCategoryId = CategoryId("parent-category-$entityCounter"),
                            childCategoryId = CategoryId("child-category-$entityCounter"),
                        )
                    },
                categoryReferenceProbe = world,
            )
        return EnsureImportFallbackCategory(world, command, maxConflictRetries = 3)
    }

    private fun catalogOf(
        accounts: List<Account>,
        categories: List<Category>,
    ): LedgerCatalog = (LedgerCatalog.create(accounts, categories) as DomainResult.Success).value

    private fun group(
        id: String,
        kind: CategoryKind,
        name: String,
    ): Category =
        Category(
            id = CategoryId(id),
            ledgerId = ledgerId,
            parentId = null,
            postingAccountId = null,
            active = true,
            kind = kind,
            name = name,
        )

    private fun leaf(
        id: String,
        parent: Category,
        postingAccountId: AccountId,
        kind: CategoryKind,
        name: String,
    ): Category =
        Category(
            id = CategoryId(id),
            ledgerId = ledgerId,
            parentId = parent.id,
            postingAccountId = postingAccountId,
            active = true,
            kind = kind,
            name = name,
        )

    /**
     * The fake claim-first catalog boundary: it applies the real domain writes to an in-memory
     * authority and can be told to answer one conflict first (optionally seeding a concurrent
     * writer's result) so the retry/reuse arms are exercised.
     */
    private class World(
        initial: LedgerCatalog,
    ) : CatalogAuthorityReader,
        CatalogManagementCommitPort,
        CatalogCategoryReferenceProbe {
        var authority = CatalogAuthority(LedgerId("ledger-fallback"), initial, 1L)
            private set
        var commitCount = 0
            private set
        var nextCommitResult: CatalogCommandResult? = null
        var onNextCommit: (() -> Unit)? = null

        fun seed(catalog: LedgerCatalog) {
            authority = authority.copy(catalog = catalog)
        }

        override fun load(ledgerId: LedgerId): CatalogAuthority? = authority

        override fun hasReferences(
            ledgerId: LedgerId,
            categoryId: CategoryId,
        ): Boolean = false

        override fun commitOnce(
            request: CatalogCommandRequest,
            apply: (CatalogAuthority) -> DomainResult<List<CatalogWrite>>,
        ): CatalogCommandResult {
            commitCount += 1
            onNextCommit?.let { hook ->
                onNextCommit = null
                hook()
            }
            nextCommitResult?.let { forced ->
                nextCommitResult = null
                return forced
            }
            return when (val writes = apply(authority)) {
                is DomainResult.Failure -> CatalogCommandResult.Rejected(CatalogFailureCode.of(writes.violation))
                is DomainResult.Success -> {
                    authority =
                        authority.copy(
                            catalog = applyCatalogWrites(authority.catalog, writes.value),
                            catalogVersion = authority.catalogVersion + 1,
                        )
                    CatalogCommandResult.Accepted(
                        CatalogCommandReceipt(
                            requestId = request.requestId,
                            outcome = CatalogReceiptOutcome.ACCEPTED,
                            newCatalogVersion = authority.catalogVersion,
                        ),
                    )
                }
            }
        }

        private fun applyCatalogWrites(
            catalog: LedgerCatalog,
            writes: List<CatalogWrite>,
        ): LedgerCatalog {
            val accounts = catalog.accounts.toMutableList()
            val categories = catalog.categories.toMutableList()
            for (write in writes) {
                when (write) {
                    is CatalogWrite.InsertAccount -> accounts += write.account
                    is CatalogWrite.InsertCategory -> categories += write.category
                    is CatalogWrite.SetAccountActive -> {
                        val index = accounts.indexOfFirst { account -> account.id == write.accountId }
                        if (index >= 0) accounts[index] = accounts[index].copy(active = write.active)
                    }
                    is CatalogWrite.SetAccountName -> {
                        val index = accounts.indexOfFirst { account -> account.id == write.accountId }
                        if (index >= 0) accounts[index] = accounts[index].copy(name = write.name)
                    }
                    is CatalogWrite.SetCategoryActive -> {
                        val index = categories.indexOfFirst { category -> category.id == write.categoryId }
                        if (index >= 0) categories[index] = categories[index].copy(active = write.active)
                    }
                    is CatalogWrite.DeleteCategory ->
                        categories.removeAll { category -> category.id == write.categoryId }
                    is CatalogWrite.AppendNameHistory -> Unit
                }
            }
            return (LedgerCatalog.create(accounts, categories) as DomainResult.Success).value
        }
    }
}
