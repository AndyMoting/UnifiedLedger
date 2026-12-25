package com.unifiedledger.ui

import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.shell.DARK_CATEGORY_TARGET_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetAccountManageController
import com.unifiedledger.ui.shell.DarkCatalogCommandResult
import com.unifiedledger.ui.shell.DarkCatalogSnapshotResult
import com.unifiedledger.ui.shell.DarkCategoryDialogState
import com.unifiedledger.ui.shell.DarkCategoryManagementController
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkCategoryManagementControllerTest {
    @Test
    fun categoryManagementControllerEnforcesC2ValidationEnableGroupAndDeleteReferenceError() =
        runBlocking {
            var catalogChangedCount = 0
            var createdTuple: Triple<CategoryKind, String, String>? = null
            var enabledGroupId: CategoryId? = null
            var deletedCategoryId: CategoryId? = null
            val gateway =
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(),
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
                    currency = darkCatalogCny,
                    minorUnits = 12_500L,
                )
            var renamedTo: String? = null
            var toggledTo: Boolean? = null
            var catalogChangedCount = 0
            val gateway =
                DarkCatalogFakeGateway(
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(),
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(),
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(),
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
                darkCatalogSampleSnapshot().copy(
                    categories =
                        darkCatalogSampleSnapshot().categories.map { category ->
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(),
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
                            else -> DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot())
                        }
                    },
                )
            val controller = DarkCategoryManagementController(gateway)
            val firstJob = async { controller.loadSnapshot() }
            firstStarted.await()
            val secondJob = async { controller.loadSnapshot() }
            secondStarted.await()
            secondGate.complete(DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 9L)))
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(version = 3L),
                    onCreateGroup = { _, _, _ ->
                        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
                    },
                    onLoadSnapshot = {
                        when (++loadCount) {
                            1 -> DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 3L))
                            2 -> {
                                refreshStarted.complete(Unit)
                                refreshGate.await()
                                DarkCatalogSnapshotResult.Unavailable("目录刷新失败")
                            }
                            else -> DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 4L))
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
                DarkCatalogFakeGateway(
                    snapshot = darkCatalogSampleSnapshot(version = 3L),
                    onCreateGroup = { _, _, _ ->
                        DarkCatalogCommandResult.Failed(
                            message = catalogFailureMessage(CatalogFailureCode.CATALOG_VERSION_CONFLICT),
                            failureCode = CatalogFailureCode.CATALOG_VERSION_CONFLICT,
                        )
                    },
                    onLoadSnapshot = {
                        when (++loadCount) {
                            1 -> DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 3L))
                            2 -> {
                                refreshStarted.complete(Unit)
                                refreshGate.await()
                                DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 8L))
                            }
                            else -> DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 9L))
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
}
