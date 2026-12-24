package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogCategoryReferenceProbe
import com.unifiedledger.application.CatalogCommandReceipt
import com.unifiedledger.application.CatalogCommandRequest
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogEntityIdSource
import com.unifiedledger.application.CatalogEntityIds
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogManagementCommitPort
import com.unifiedledger.application.CatalogManagementRequestIdSource
import com.unifiedledger.application.CatalogReceiptOutcome
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CatalogWrite
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.CatalogCommandLanding
import com.unifiedledger.ui.shell.DARK_CATALOG_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_CATEGORY_TARGET_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetAccountManageController
import com.unifiedledger.ui.shell.DarkCatalogCommandResult
import com.unifiedledger.ui.shell.DarkCatalogGateway
import com.unifiedledger.ui.shell.DarkCatalogSnapshotResult
import com.unifiedledger.ui.shell.DarkCatalogStepOutcome
import com.unifiedledger.ui.shell.DarkCategoryDialogState
import com.unifiedledger.ui.shell.DarkCategoryManagementController
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.LedgerLeaseDarkCatalogGateway
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.executeDarkCatalogCommandWithRetry
import com.unifiedledger.ui.shell.landCatalogReadOutcome
import com.unifiedledger.ui.shell.landCatalogWriteOutcome
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class DarkCatalogManagementTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun sampleSnapshot(version: Long = 3L): CatalogSnapshotView =
        CatalogSnapshotView(
            catalogVersion = version,
            manageableAccounts =
                listOf(
                    ManageableAccountView(
                        accountId = AccountId("acc-cash"),
                        name = "现金账户",
                        kind = AccountKind.ASSET,
                        currency = cny,
                        active = true,
                        balanceMinorUnits = 12_500L,
                    ),
                ),
            categories =
                listOf(
                    CategoryTreeView(
                        categoryId = CategoryId("cat-food"),
                        parentId = null,
                        name = "餐饮",
                        kind = CategoryKind.EXPENSE,
                        active = true,
                        postingAccountId = null,
                    ),
                    CategoryTreeView(
                        categoryId = CategoryId("cat-food-lunch"),
                        parentId = CategoryId("cat-food"),
                        name = "午餐",
                        kind = CategoryKind.EXPENSE,
                        active = true,
                        postingAccountId = AccountId("post-food-lunch"),
                    ),
                    CategoryTreeView(
                        categoryId = CategoryId("cat-salary"),
                        parentId = null,
                        name = "薪资",
                        kind = CategoryKind.INCOME,
                        active = false,
                        postingAccountId = null,
                    ),
                    CategoryTreeView(
                        categoryId = CategoryId("cat-salary-base"),
                        parentId = CategoryId("cat-salary"),
                        name = "基本工资",
                        kind = CategoryKind.INCOME,
                        active = false,
                        postingAccountId = AccountId("post-salary-base"),
                    ),
                ),
        )

    private class FakeDarkCatalogGateway(
        override val available: Boolean = true,
        var snapshot: CatalogSnapshotView =
            CatalogSnapshotView(
                catalogVersion = 1L,
                manageableAccounts = emptyList(),
                categories = emptyList(),
            ),
        var onCreateGroup: suspend (CategoryKind, String, String) -> DarkCatalogCommandResult = { _, _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onAppendChild: suspend (CategoryId, String) -> DarkCatalogCommandResult = { _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onRenameCategory: suspend (CategoryId, String) -> DarkCatalogCommandResult = { _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onSetCategoryActive: suspend (CategoryId, Boolean) -> DarkCatalogCommandResult = { _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onEnableCategoryGroup: suspend (CategoryId) -> DarkCatalogCommandResult = {
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onDeleteCategory: suspend (CategoryId) -> DarkCatalogCommandResult = {
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onRenameAccount: suspend (AccountId, String) -> DarkCatalogCommandResult = { _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onSetAccountActive: suspend (AccountId, Boolean) -> DarkCatalogCommandResult = { _, _ ->
            DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
        },
        var onLoadSnapshot: (suspend () -> DarkCatalogSnapshotResult)? = null,
    ) : DarkCatalogGateway {
        override suspend fun loadCatalogSnapshot(): DarkCatalogSnapshotResult = onLoadSnapshot?.invoke() ?: DarkCatalogSnapshotResult.Loaded(snapshot)

        override suspend fun renameAccount(
            accountId: AccountId,
            newName: String,
        ): DarkCatalogCommandResult = onRenameAccount(accountId, newName)

        override suspend fun setAccountActive(
            accountId: AccountId,
            active: Boolean,
        ): DarkCatalogCommandResult = onSetAccountActive(accountId, active)

        override suspend fun createCategoryGroup(
            kind: CategoryKind,
            groupName: String,
            firstChildName: String,
        ): DarkCatalogCommandResult = onCreateGroup(kind, groupName, firstChildName)

        override suspend fun appendCategoryChild(
            parentId: CategoryId,
            name: String,
        ): DarkCatalogCommandResult = onAppendChild(parentId, name)

        override suspend fun renameCategory(
            categoryId: CategoryId,
            newName: String,
        ): DarkCatalogCommandResult = onRenameCategory(categoryId, newName)

        override suspend fun setCategoryActive(
            categoryId: CategoryId,
            active: Boolean,
        ): DarkCatalogCommandResult = onSetCategoryActive(categoryId, active)

        override suspend fun enableCategoryGroup(
            parentId: CategoryId,
        ): DarkCatalogCommandResult = onEnableCategoryGroup(parentId)

        override suspend fun deleteCategory(
            categoryId: CategoryId,
        ): DarkCatalogCommandResult = onDeleteCategory(categoryId)
    }

    @Test
    fun retryHelperReadsCatalogVersionRetriesOnceOnVersionConflictAndNotifiesOnSuccess() {
        var currentVersion = 5L
        var refreshCount = 0
        var writeSuccessCount = 0
        val seenVersions = mutableListOf<Long>()

        val result =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { sampleSnapshot(version = currentVersion) },
                refreshCatalog = {
                    refreshCount += 1
                    currentVersion += 1L
                },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) { expectedVersion ->
                seenVersions += expectedVersion
                if (seenVersions.size == 1) {
                    DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else {
                    DarkCatalogStepOutcome.Accepted()
                }
            }

        assertIs<DarkCatalogCommandResult.Succeeded>(result)
        assertFalse(result.noChange)
        assertEquals(listOf(5L, 6L), seenVersions)
        assertEquals(2, refreshCount)
        assertEquals(1, writeSuccessCount)
    }

    @Test
    fun retryHelperRefreshesAndReturnsConflictMessageWhenConflictPersists() {
        var refreshCount = 0
        var writeSuccessCount = 0

        val result =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { sampleSnapshot(version = 9L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
            }

        val failed = assertIs<DarkCatalogCommandResult.Failed>(result)
        assertEquals(CatalogFailureCode.CATALOG_VERSION_CONFLICT, failed.failureCode)
        assertEquals("目录已变化，请刷新", failed.message)
        assertEquals(2, refreshCount)
        assertEquals(0, writeSuccessCount)
    }

    @Test
    fun retryHelperHandlesNoChangeAndCategoryHasReferencesAndCancellation() {
        var refreshCount = 0
        var writeSuccessCount = 0

        val noChange =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { sampleSnapshot(version = 2L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.NoChange()
            }
        val ok = assertIs<DarkCatalogCommandResult.Succeeded>(noChange)
        assertTrue(ok.noChange)
        assertEquals(1, refreshCount)
        assertEquals(1, writeSuccessCount)

        val referenced =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { sampleSnapshot(version = 2L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATEGORY_HAS_REFERENCES)
            }
        val refFailed = assertIs<DarkCatalogCommandResult.Failed>(referenced)
        assertEquals(CatalogFailureCode.CATEGORY_HAS_REFERENCES, refFailed.failureCode)
        assertEquals("已有引用，不能删除，请改用停用", refFailed.message)
        assertEquals(1, refreshCount)
        assertEquals(1, writeSuccessCount)

        assertFailsWith<CancellationException> {
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { sampleSnapshot(version = 2L) },
                refreshCatalog = {},
                onWriteSuccess = {},
            ) {
                throw CancellationException("cancelled")
            }
        }
    }

    @Test
    fun ledgerLeaseCatalogGatewayLoadsSnapshotReportsUnwiredAndRethrowsCancellation() {
        runBlocking {
            val expectedSnapshot = sampleSnapshot(version = 7L)
            var throwCancellation = false
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = {
                        minimalP503LedgerFacade(
                            catalogSnapshot = {
                                if (throwCancellation) throw CancellationException("read cancelled")
                                expectedSnapshot
                            },
                        )
                    },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val gateway = LedgerLeaseDarkCatalogGateway(LedgerLeaseScope(owner))

            assertFalse(gateway.available)
            val loaded = assertIs<DarkCatalogSnapshotResult.Loaded>(gateway.loadCatalogSnapshot())
            assertEquals(7L, loaded.snapshot.catalogVersion)

            val unwiredWrite = gateway.renameAccount(AccountId("acc-cash"), "新名称")
            assertIs<DarkCatalogCommandResult.Failed>(unwiredWrite)

            throwCancellation = true
            assertFailsWith<CancellationException> {
                gateway.loadCatalogSnapshot()
            }
        }
    }

    @Test
    fun categoryManagementControllerEnforcesC2ValidationEnableGroupAndDeleteReferenceError() =
        runBlocking {
            var catalogChangedCount = 0
            var createdTuple: Triple<CategoryKind, String, String>? = null
            var enabledGroupId: CategoryId? = null
            var deletedCategoryId: CategoryId? = null
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(),
                    onCreateGroup = { kind, group, child ->
                        createdTuple = Triple(kind, group, child)
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onEnableCategoryGroup = { parentId ->
                        enabledGroupId = parentId
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onDeleteCategory = { id ->
                        deletedCategoryId = id
                        DarkCatalogCommandResult.Failed(
                            message = catalogFailureMessage(CatalogFailureCode.CATEGORY_HAS_REFERENCES),
                            failureCode = CatalogFailureCode.CATEGORY_HAS_REFERENCES,
                        )
                    },
                )
            val controller =
                DarkCategoryManagementController(
                    gateway = gateway,
                    onCatalogChanged = { catalogChangedCount += 1 },
                )

            controller.loadSnapshot()
            assertEquals(1, controller.groups.size)
            assertEquals(
                "餐饮",
                controller.groups
                    .first()
                    .group.name,
            )

            controller.openCreateGroup()
            assertIs<DarkCategoryDialogState.CreateGroup>(controller.dialog)
            assertFalse(controller.dialogConfirmEnabled)

            controller.updateCreateGroupName("交通")
            assertFalse(controller.dialogConfirmEnabled)

            controller.updateCreateFirstChildName("地铁")
            assertTrue(controller.dialogConfirmEnabled)

            controller.submitDialog(this)!!.join()
            assertEquals(Triple(CategoryKind.EXPENSE, "交通", "地铁"), createdTuple)
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertEquals(1, catalogChangedCount)

            controller.selectKind(CategoryKind.INCOME)
            assertEquals(1, controller.groups.size)
            val inactiveIncomeGroup = controller.groups.first().group
            assertFalse(inactiveIncomeGroup.active)

            assertNull(controller.toggleCategoryActive(this, inactiveIncomeGroup))
            val toggleConfirm = assertIs<DarkCategoryDialogState.ConfirmToggleActive>(controller.dialog)
            assertTrue(toggleConfirm.isGroup)
            assertTrue(toggleConfirm.targetActive)
            assertNull(enabledGroupId)
            assertTrue(controller.dialogConfirmEnabled)
            controller.submitDialog(this)!!.join()
            assertEquals(inactiveIncomeGroup.categoryId, enabledGroupId)
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertEquals(2, catalogChangedCount)

            val incomeChild =
                controller.groups
                    .first()
                    .children
                    .first()
            controller.openDeleteConfirm(incomeChild)
            assertIs<DarkCategoryDialogState.ConfirmDelete>(controller.dialog)
            controller.submitDialog(this)!!.join()
            assertEquals(incomeChild.categoryId, deletedCategoryId)
            assertEquals("已有引用，不能删除，请改用停用", controller.notice?.message)
            assertTrue(controller.notice?.error == true)
            assertEquals(2, catalogChangedCount)
        }

    @Test
    fun assetAccountManageControllerRenamesAndTogglesActiveWithConfirmation() =
        runBlocking {
            val account =
                DarkAssetAccountItem(
                    accountId = AccountId("acc-cash"),
                    name = "现金账户",
                    kindLabel = "资产",
                    active = true,
                    currency = cny,
                    minorUnits = 12_500L,
                )
            var renamedTo: String? = null
            var toggledTo: Boolean? = null
            var catalogChangedCount = 0
            val gateway =
                FakeDarkCatalogGateway(
                    onRenameAccount = { _, newName ->
                        renamedTo = newName
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onSetAccountActive = { _, active ->
                        toggledTo = active
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                )
            val controller =
                DarkAssetAccountManageController(
                    gateway = gateway,
                    onCatalogChanged = { catalogChangedCount += 1 },
                )

            controller.toggleExpand(account)
            assertEquals(account.accountId, controller.expandedAccountId)
            assertEquals("现金账户", controller.renameText)

            controller.updateRenameText("   ")
            assertNull(controller.submitRename(this, account))
            assertTrue(controller.feedbackIsError)

            controller.updateRenameText("日常现金")
            controller.submitRename(this, account)!!.join()
            assertEquals("日常现金", renamedTo)
            assertFalse(controller.feedbackIsError)
            assertEquals(1, catalogChangedCount)

            controller.requestToggleActive(account)
            assertNotNull(controller.pendingToggleAccount)
            controller.confirmToggleActive(this)!!.join()
            assertEquals(false, toggledTo)
            assertNull(controller.pendingToggleAccount)
            assertFalse(controller.feedbackIsError)
            assertEquals(2, catalogChangedCount)
        }

    @Test
    fun mineCategoryManagementStepAndBackLeaveGuardsBlockWhileSubmitting() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(),
                    onCreateGroup = { _, _, _ ->
                        started.complete(Unit)
                        release.await()
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                )
            val categoryController = DarkCategoryManagementController(gateway = gateway)
            val mineController = DarkMineController(gateway = null)
            val exportController = DarkReadableExportController(gateway = null)

            mineController.openCategoryManagement()
            assertEquals(DarkMineStep.CATEGORY_MANAGEMENT, mineController.step)

            categoryController.openCreateGroup()
            categoryController.updateCreateGroupName("生活")
            categoryController.updateCreateFirstChildName("日用")
            val job = categoryController.submitDialog(this)!!
            started.await()
            assertTrue(categoryController.isBusy)

            var leftMine = false
            dispatchDarkMineSystemBack(
                controller = mineController,
                exportController = exportController,
                backupRestoreController = null,
                categoryManagementController = categoryController,
                onBack = { leftMine = true },
            )
            assertEquals(DarkMineStep.CATEGORY_MANAGEMENT, mineController.step)
            assertFalse(leftMine)

            val guardedLeave =
                launchGuardedMineLeave(
                    controller = mineController,
                    scope = this,
                    categoryManagementBusy = categoryController.isBusy,
                    navigate = { leftMine = true },
                )
            assertNull(guardedLeave)
            assertFalse(leftMine)

            release.complete(Unit)
            job.join()
            assertFalse(categoryController.isBusy)

            dispatchDarkMineSystemBack(
                controller = mineController,
                exportController = exportController,
                backupRestoreController = null,
                categoryManagementController = categoryController,
                onBack = { leftMine = true },
            )
            assertEquals(DarkMineStep.ENTRY, mineController.step)
            assertFalse(leftMine)
        }

    @Test
    fun categoryToggleRequiresConfirmationAndCancelOrBackClearsIt() =
        runBlocking {
            val setActiveCalls = mutableListOf<Pair<CategoryId, Boolean>>()
            val enableGroupCalls = mutableListOf<CategoryId>()
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(),
                    onSetCategoryActive = { id, active ->
                        setActiveCalls += id to active
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onEnableCategoryGroup = { id ->
                        enableGroupCalls += id
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                )
            val controller = DarkCategoryManagementController(gateway = gateway)
            controller.loadSnapshot()

            val expenseGroup = controller.groups.first().group
            controller.toggleCategoryActive(this, expenseGroup)
            val groupConfirm = assertIs<DarkCategoryDialogState.ConfirmToggleActive>(controller.dialog)
            assertTrue(groupConfirm.isGroup)
            assertFalse(groupConfirm.targetActive)
            assertTrue(setActiveCalls.isEmpty())
            controller.cancelToggleActive()
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertTrue(setActiveCalls.isEmpty())

            controller.requestToggleActive(expenseGroup)
            assertIs<DarkCategoryDialogState.ConfirmToggleActive>(controller.dialog)
            assertTrue(controller.goBack())
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertTrue(setActiveCalls.isEmpty())

            controller.requestToggleActive(expenseGroup)
            controller.submitDialog(this)!!.join()
            assertEquals(listOf(expenseGroup.categoryId to false), setActiveCalls)
            assertEquals(DarkCategoryDialogState.None, controller.dialog)

            controller.selectKind(CategoryKind.INCOME)
            val incomeGroup = controller.groups.first().group
            controller.toggleCategoryActive(this, incomeGroup)
            val incomeConfirm = assertIs<DarkCategoryDialogState.ConfirmToggleActive>(controller.dialog)
            assertTrue(incomeConfirm.isGroup)
            assertTrue(incomeConfirm.targetActive)
            controller.confirmToggleActive(this)!!.join()
            assertEquals(listOf(incomeGroup.categoryId), enableGroupCalls)

            controller.selectKind(CategoryKind.EXPENSE)
            val child =
                controller.groups
                    .first()
                    .children
                    .first()
            controller.toggleCategoryActive(this, child)
            val childConfirm = assertIs<DarkCategoryDialogState.ConfirmToggleActive>(controller.dialog)
            assertFalse(childConfirm.isGroup)
            assertFalse(childConfirm.targetActive)
            controller.dismissDialog()
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertEquals(1, setActiveCalls.size)
        }

    @Test
    fun categoryDialogBlocksKindSwitchAndRejectsStaleTargetOnSubmit() =
        runBlocking {
            var createdKind: CategoryKind? = null
            var renamedId: CategoryId? = null
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(),
                    onCreateGroup = { kind, _, _ ->
                        createdKind = kind
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onRenameCategory = { id, _ ->
                        renamedId = id
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                )
            val controller = DarkCategoryManagementController(gateway)
            controller.loadSnapshot()

            controller.openCreateGroup()
            val create = assertIs<DarkCategoryDialogState.CreateGroup>(controller.dialog)
            assertEquals(CategoryKind.EXPENSE, create.kind)
            controller.selectKind(CategoryKind.INCOME)
            assertEquals(CategoryKind.EXPENSE, controller.selectedKind)
            assertEquals(create, controller.dialog)
            controller.openDeleteConfirm(controller.groups.first().group)
            assertEquals(create, controller.dialog)
            controller.dismissDialog()
            assertNull(createdKind)

            val expenseChild =
                controller.groups
                    .first()
                    .children
                    .first()
            controller.openRename(expenseChild)
            assertIs<DarkCategoryDialogState.Rename>(controller.dialog)
            gateway.snapshot =
                sampleSnapshot().copy(
                    categories =
                        sampleSnapshot().categories.map { category ->
                            if (category.categoryId == expenseChild.categoryId) {
                                category.copy(kind = CategoryKind.INCOME)
                            } else {
                                category
                            }
                        },
                )
            controller.loadSnapshot()
            assertNull(controller.submitDialog(this))
            assertNull(renamedId)
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            assertEquals(DARK_CATEGORY_TARGET_CHANGED_MESSAGE, controller.notice?.message)
            assertTrue(controller.notice?.error == true)
        }

    @Test
    fun categorySnapshotRefreshDiscardsOutOfOrderResults() =
        runBlocking {
            val firstStarted = CompletableDeferred<Unit>()
            val secondStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<DarkCatalogSnapshotResult>()
            val secondGate = CompletableDeferred<DarkCatalogSnapshotResult>()
            var loadIndex = 0
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(),
                    onLoadSnapshot = {
                        when (++loadIndex) {
                            1 -> {
                                firstStarted.complete(Unit)
                                firstGate.await()
                            }
                            2 -> {
                                secondStarted.complete(Unit)
                                secondGate.await()
                            }
                            else -> DarkCatalogSnapshotResult.Loaded(sampleSnapshot())
                        }
                    },
                )
            val controller = DarkCategoryManagementController(gateway)
            val firstJob = async { controller.loadSnapshot() }
            firstStarted.await()
            val secondJob = async { controller.loadSnapshot() }
            secondStarted.await()
            secondGate.complete(DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 9L)))
            secondJob.await()
            assertEquals(9L, controller.snapshot?.catalogVersion)
            assertFalse(controller.loading)
            firstGate.complete(DarkCatalogSnapshotResult.Unavailable("旧请求失败"))
            firstJob.await()
            assertEquals(9L, controller.snapshot?.catalogVersion)
            assertNull(controller.loadError)
            assertFalse(controller.loading)
        }

    @Test
    fun categoryWriteSuccessWithFailedRefreshKeepsErrorVisibleAndBusyUntilRefreshCompletes() =
        runBlocking {
            val refreshStarted = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            var loadCount = 0
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(version = 3L),
                    onCreateGroup = { _, _, _ ->
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onLoadSnapshot = {
                        when (++loadCount) {
                            1 -> DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 3L))
                            2 -> {
                                refreshStarted.complete(Unit)
                                refreshGate.await()
                                DarkCatalogSnapshotResult.Unavailable("目录刷新失败")
                            }
                            else -> DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 4L))
                        }
                    },
                )
            val controller = DarkCategoryManagementController(gateway)
            controller.loadSnapshot()
            assertEquals(3L, controller.snapshot?.catalogVersion)
            controller.openCreateGroup()
            controller.updateCreateGroupName("交通")
            controller.updateCreateFirstChildName("地铁")
            val job = controller.submitDialog(this)!!
            refreshStarted.await()
            assertTrue(controller.isBusy)
            assertEquals(DarkCategoryDialogState.None, controller.dialog)
            refreshGate.complete(Unit)
            job.join()
            assertFalse(controller.isBusy)
            assertEquals(3L, controller.snapshot?.catalogVersion)
            assertEquals("目录刷新失败", controller.loadError)
            assertEquals("已保存", controller.notice?.message)
            assertFalse(controller.notice?.error == true)

            controller.loadSnapshot()
            assertEquals(4L, controller.snapshot?.catalogVersion)
            assertNull(controller.loadError)
        }

    @Test
    fun categoryVersionConflictReloadsAuthoritativeSnapshotAndManualRefreshWorks() =
        runBlocking {
            val refreshStarted = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            var loadCount = 0
            val gateway =
                FakeDarkCatalogGateway(
                    snapshot = sampleSnapshot(version = 3L),
                    onCreateGroup = { _, _, _ ->
                        DarkCatalogCommandResult.Failed(
                            message = catalogFailureMessage(CatalogFailureCode.CATALOG_VERSION_CONFLICT),
                            failureCode = CatalogFailureCode.CATALOG_VERSION_CONFLICT,
                        )
                    },
                    onLoadSnapshot = {
                        when (++loadCount) {
                            1 -> DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 3L))
                            2 -> {
                                refreshStarted.complete(Unit)
                                refreshGate.await()
                                DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 8L))
                            }
                            else -> DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 9L))
                        }
                    },
                )
            val controller = DarkCategoryManagementController(gateway)
            controller.loadSnapshot()
            controller.openCreateGroup()
            controller.updateCreateGroupName("交通")
            controller.updateCreateFirstChildName("地铁")
            val job = controller.submitDialog(this)!!
            refreshStarted.await()
            assertTrue(controller.isBusy)
            refreshGate.complete(Unit)
            job.join()
            assertFalse(controller.isBusy)
            assertEquals(2, loadCount)
            assertEquals(8L, controller.snapshot?.catalogVersion)
            assertEquals(
                catalogFailureMessage(CatalogFailureCode.CATALOG_VERSION_CONFLICT),
                controller.notice?.message,
            )
            assertTrue(controller.notice?.error == true)

            controller.loadSnapshot()
            assertEquals(3, loadCount)
            assertEquals(9L, controller.snapshot?.catalogVersion)
            assertNull(controller.loadError)
        }

    @Test
    fun ledgerLeaseCatalogGatewayLoadsSnapshotWithAcquireFirstLease() =
        runBlocking {
            val expectedSnapshot = sampleSnapshot(version = 11L)
            val facade = minimalP503LedgerFacade(catalogSnapshot = { expectedSnapshot })
            val depths = mutableListOf<Int>()
            val (scope, owner) = ownerForFacade(facade, depths)
            val gateway = LedgerLeaseDarkCatalogGateway(scope)

            val loaded = assertIs<DarkCatalogSnapshotResult.Loaded>(gateway.loadCatalogSnapshot())

            assertEquals(11L, loaded.snapshot.catalogVersion)
            assertTrue(depths.contains(1), "the snapshot read must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
        }

    @Test
    fun ledgerLeaseCatalogGatewayCommandUsesAcquireFirstLeaseAndNotifiesOnceForRealWrite() =
        runBlocking {
            val snapshot = sampleSnapshot(version = 5L)
            var refreshCalls = 0
            var writeNotifications = 0
            var committedRequest: CatalogCommandRequest? = null
            val facade =
                catalogTestFacade(
                    catalogSnapshot = { snapshot },
                    commit = { request, _ ->
                        committedRequest = request
                        CatalogCommandResult.Accepted(
                            CatalogCommandReceipt(
                                requestId = request.requestId,
                                outcome = CatalogReceiptOutcome.ACCEPTED,
                                newCatalogVersion = request.expectedCatalogVersion + 1L,
                            ),
                        )
                    },
                    refreshCatalog = { refreshCalls += 1 },
                )
            val depths = mutableListOf<Int>()
            val (scope, owner) = ownerForFacade(facade, depths)
            val gateway = LedgerLeaseDarkCatalogGateway(scope, onWriteSuccess = { writeNotifications += 1 })

            val result = gateway.createCategoryGroup(CategoryKind.EXPENSE, "交通", "地铁")

            assertIs<DarkCatalogCommandResult.Succeeded>(result)
            assertTrue(depths.contains(1), "the catalog command must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
            assertEquals(1, refreshCalls)
            assertEquals(1, writeNotifications)
            assertEquals(5L, committedRequest?.expectedCatalogVersion)
        }

    @Test
    fun ledgerLeaseCatalogGatewayDoesNotNotifyOnFailedWrite() =
        runBlocking {
            val snapshot = sampleSnapshot(version = 5L)
            var refreshCalls = 0
            var writeNotifications = 0
            val facade =
                catalogTestFacade(
                    catalogSnapshot = { snapshot },
                    commit = { _, _ -> CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT) },
                    refreshCatalog = { refreshCalls += 1 },
                )
            val (scope, owner) = ownerForFacade(facade, mutableListOf())
            val gateway = LedgerLeaseDarkCatalogGateway(scope, onWriteSuccess = { writeNotifications += 1 })

            val failed =
                assertIs<DarkCatalogCommandResult.Failed>(
                    gateway.createCategoryGroup(CategoryKind.EXPENSE, "交通", "地铁"),
                )

            assertEquals(CatalogFailureCode.CATALOG_VERSION_CONFLICT, failed.failureCode)
            assertEquals(2, refreshCalls)
            assertEquals(0, writeNotifications)
            assertEquals(0, owner.inFlightLeaseCount)
        }

    @Test
    fun catalogLandingDiscardsSupersededGenerationReadsAndWrites() =
        runBlocking {
            val facade = minimalP503LedgerFacade(catalogSnapshot = { sampleSnapshot(version = 1L) })
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { facade },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            assertIs<ReopenResult.Reopened>(owner.reopen())
            val scope = LedgerLeaseScope(owner)
            assertEquals(2, owner.activeGeneration)

            val staleRead = LeaseOutcome.Completed(1, DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 1L)))
            val staleReadResult =
                landCatalogReadOutcome(
                    outcome = staleRead,
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogSnapshotResult.Unavailable("not ready") },
                    stale = { DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                )
            assertEquals(
                DARK_CATALOG_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkCatalogSnapshotResult.Unavailable>(staleReadResult).message,
            )

            val currentRead = LeaseOutcome.Completed(2, DarkCatalogSnapshotResult.Loaded(sampleSnapshot(version = 2L)))
            val currentLoaded =
                assertIs<DarkCatalogSnapshotResult.Loaded>(
                    landCatalogReadOutcome(
                        outcome = currentRead,
                        isCurrentGeneration = scope::isCurrentGeneration,
                        notReady = { DarkCatalogSnapshotResult.Unavailable("not ready") },
                        stale = { DarkCatalogSnapshotResult.Unavailable("stale") },
                    ),
                )
            assertEquals(2L, currentLoaded.snapshot.catalogVersion)

            var notifications = 0
            val writeLanding =
                CatalogCommandLanding(
                    result = DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false)),
                    writeSucceeded = true,
                )
            val staleWriteResult =
                landCatalogWriteOutcome(
                    outcome = LeaseOutcome.Completed(1, writeLanding),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogCommandResult.Failed("not ready") },
                    stale = { DarkCatalogCommandResult.Failed(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                    onWriteSuccess = { notifications += 1 },
                )
            assertEquals(
                DARK_CATALOG_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkCatalogCommandResult.Failed>(staleWriteResult).message,
            )
            assertEquals(0, notifications)

            val currentWriteResult =
                landCatalogWriteOutcome(
                    outcome = LeaseOutcome.Completed(2, writeLanding),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogCommandResult.Failed("not ready") },
                    stale = { DarkCatalogCommandResult.Failed("stale") },
                    onWriteSuccess = { notifications += 1 },
                )
            assertIs<DarkCatalogCommandResult.Succeeded>(currentWriteResult)
            assertEquals(1, notifications)
        }

    private fun ownerForFacade(
        facade: P503LedgerFacade,
        depths: MutableList<Int>,
    ): Pair<LedgerLeaseScope, LedgerRuntimeOwner<P503LedgerFacade>> {
        val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<P503LedgerFacade>>(1)
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { facade },
                closeGraph = {},
                facadeOf = { graph ->
                    val current = ownerHolder[0] ?: error("owner not initialized")
                    depths += current.inFlightLeaseCount
                    graph
                },
            )
        ownerHolder[0] = owner
        owner.startup()
        return LedgerLeaseScope(owner) to owner
    }

    private fun catalogTestFacade(
        catalogSnapshot: () -> CatalogSnapshotView?,
        commit: (CatalogCommandRequest, (CatalogAuthority) -> DomainResult<List<CatalogWrite>>) -> CatalogCommandResult,
        refreshCatalog: () -> Unit = {},
    ): P503LedgerFacade {
        val ledgerId = LedgerId("ledger-local-test")
        val catalog =
            (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
        val readPort = EmptyCatalogReadPort()
        val resolver = ResolveManualExpenseCommitStatus(readPort)
        val tracker =
            CommitOnceInvocationTracker(
                ConfirmedManualExpenseCommitPort { _, _, _, _ ->
                    ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
                },
            )
        var requestCounter = 0
        val executeCatalogCommand =
            ExecuteCatalogCommand(
                commitPort = CatalogManagementCommitPort { request, apply -> commit(request, apply) },
                requestIdSource = CatalogManagementRequestIdSource { CatalogRequestId("cat-request-${requestCounter++}") },
                entityIdSource =
                    CatalogEntityIdSource {
                        CatalogEntityIds(
                            manageableAccountId = AccountId("gen-account"),
                            postingAccountId = AccountId("gen-posting"),
                            parentCategoryId = CategoryId("gen-parent"),
                            childCategoryId = CategoryId("gen-child"),
                        )
                    },
                categoryReferenceProbe = CatalogCategoryReferenceProbe { _, _ -> false },
            )
        val executeConfirmed =
            ExecuteConfirmedManualExpense(
                tracker,
                ConfirmedManualExpenseIdSource { error("unused id source") },
                ConfirmedExpenseTransactionFactory { _, _ -> error("unused factory") },
            )
        return P503LedgerFacade(
            ledgerId = ledgerId,
            currency = cny,
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, catalog),
            resolveCommitStatus = resolver,
            submitExpense = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver),
            requestIdSource = ManualExpenseRequestIdSource { RequestId("req-catalog-test") },
            ledgerClock = LedgerClock { Clock.System.now() },
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            catalogSnapshot = catalogSnapshot,
            executeCatalogCommand = executeCatalogCommand,
            refreshCatalog = refreshCatalog,
        )
    }

    private class EmptyCatalogReadPort : LedgerCurrentStateReadPort {
        override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

        override fun findManualExpenseByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualExpenseCommitRecord? = null

        override fun findManualExpenseByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedExpenseReceipt,
        ): ManualExpenseCommitRecord? = null

        override fun findManualIncomeByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualIncomeCommitRecord? = null

        override fun findManualIncomeByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedIncomeReceipt,
        ): ManualIncomeCommitRecord? = null

        override fun findManualTransferByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualTransferCommitRecord? = null

        override fun findManualTransferByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedTransferReceipt,
        ): ManualTransferCommitRecord? = null
    }
}
