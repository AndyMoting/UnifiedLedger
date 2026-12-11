package com.unifiedledger.ui

import com.unifiedledger.ui.components.hig.higSegmentedSelectedIndex
import com.unifiedledger.ui.components.hig.higTopBarBackText
import com.unifiedledger.ui.hig.settings.HIG_APPEARANCE_MODE_LABELS
import com.unifiedledger.ui.miuix.MIUIX_DRAWER_CLOSE_ENTRY
import com.unifiedledger.ui.miuix.MiuixDrawerAction
import com.unifiedledger.ui.miuix.MiuixDrawerEntry
import com.unifiedledger.ui.miuix.MiuixDrawerSection
import com.unifiedledger.ui.miuix.miuixDockIndex
import com.unifiedledger.ui.miuix.miuixDrawerSections
import com.unifiedledger.ui.miuix.miuixShowsAddAccount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 外壳的纯投影：dock 选中项、账户页「＋」、推入页返回标签、工具栏标题、抽屉四组。
 * 2026-12-11 界面修订后，Tab 栏形态、记一笔按钮和待核对条的判定并入 [com.unifiedledger.ui.miuix.MiuixShell]，
 * 不再有独立投影；抽屉只列已接线的入口，没有后缀和占位行。
 *
 * 这些投影是纯函数，在 `commonTest` 里不需要组合、设备和时钟。
 */
class HigShellPresentationTest {
    // ---- dock ----

    @Test
    fun theDockIndexFollowsTheSelectedTab() {
        assertEquals(0, miuixDockIndex(P503Tab.HOME))
        assertEquals(1, miuixDockIndex(P503Tab.ACCOUNTS))
        assertEquals(2, miuixDockIndex(P503Tab.ANALYSIS))
    }

    @Test
    fun theImportSurfaceHasNoSelectedDockItem() {
        assertEquals(-1, miuixDockIndex(null))
    }

    // ---- 账户页「＋」 ----

    @Test
    fun theAddAccountButtonNeedsTheAccountsTabAndAWiredHost() {
        val action: () -> Unit = {}
        assertTrue(miuixShowsAddAccount(P503Tab.ACCOUNTS, action))
        assertFalse(miuixShowsAddAccount(P503Tab.HOME, action))
        assertFalse(miuixShowsAddAccount(P503Tab.ANALYSIS, action))
        assertFalse(miuixShowsAddAccount(null, action))
        assertFalse(miuixShowsAddAccount(P503Tab.ACCOUNTS, null))
    }

    // ---- 推入页返回标签 ----

    @Test
    fun thePushedPageBackLabelNamesTheTabItWasPushedFrom() {
        // 宿主用 `higShellBackLabel(current.selectedTab)` 生成标签，所以从 账户 打开设置读作 `‹ 账户`，
        // 不会写死 `首页`。
        assertEquals("首页", higShellBackLabel(P503Tab.HOME))
        assertEquals("账户", higShellBackLabel(P503Tab.ACCOUNTS))
        assertEquals("分析", higShellBackLabel(P503Tab.ANALYSIS))
        assertEquals("导入账单", higShellBackLabel(null))
        assertEquals("‹ 账户", higTopBarBackText(higShellBackLabel(P503Tab.ACCOUNTS)))
        assertEquals("‹ 分析", higTopBarBackText(higShellBackLabel(P503Tab.ANALYSIS)))
    }

    // ---- 分段选择 ----

    @Test
    fun theSegmentedSelectionProjectionIsTheOnlyItemThatClaimsSelected() {
        assertEquals(0, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 0))
        assertEquals(2, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 2))
        assertEquals(-1, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 3), "past the last item nothing is selected")
        assertEquals(-1, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, -1), "before the first item nothing is selected")
        assertEquals(-1, higSegmentedSelectedIndex(emptyList(), 0))
    }

    // ---- 工具栏标题 ----

    @Test
    fun theToolbarTitleUsesTheFrozenTabCopy() {
        assertEquals("首页", higShellTitle(P503Tab.HOME))
        assertEquals("账户", higShellTitle(P503Tab.ACCOUNTS))
        assertEquals("分析", higShellTitle(P503Tab.ANALYSIS))
        assertEquals("导入账单", higShellTitle(null))
    }

    // ---- 抽屉投影 ----

    @Test
    fun theDrawerHasFourGroupsInOrder() {
        assertEquals(listOf("账本", "数据", "设置", "关于"), fullyWiredDrawer().map(MiuixDrawerSection::title))
    }

    @Test
    fun everyGroupCarriesItsWiredRows() {
        val sections = fullyWiredDrawer()
        assertEquals(listOf("账户与分类管理"), sections[0].entries.map(MiuixDrawerEntry::label))
        assertEquals(listOf("备份与恢复", "导出账目", "回收站", "导入账单"), sections[1].entries.map(MiuixDrawerEntry::label))
        assertEquals(listOf("外观与显示"), sections[2].entries.map(MiuixDrawerEntry::label))
        assertEquals(listOf("版本与许可"), sections[3].entries.map(MiuixDrawerEntry::label))
    }

    @Test
    fun everyRowMapsToOneHostRoute() {
        assertEquals(
            listOf(
                MiuixDrawerAction.ACCOUNTS,
                MiuixDrawerAction.BACKUP_RESTORE,
                MiuixDrawerAction.READABLE_EXPORT,
                MiuixDrawerAction.RECYCLE_BIN,
                MiuixDrawerAction.IMPORT_BILLS,
                MiuixDrawerAction.SETTINGS,
                MiuixDrawerAction.ABOUT,
            ),
            fullyWiredDrawer().flatMap { section -> section.entries.map(MiuixDrawerEntry::action) },
        )
        assertEquals(MiuixDrawerAction.CLOSE, MIUIX_DRAWER_CLOSE_ENTRY.action)
        assertEquals("关闭菜单", MIUIX_DRAWER_CLOSE_ENTRY.label)
    }

    @Test
    fun anUnwiredDataRowIsAbsentInsteadOfDisabled() {
        val data =
            miuixDrawerSections(
                backupRestoreWired = false,
                readableExportWired = false,
                recycleBinWired = false,
            )[1].entries
        assertEquals(listOf(MiuixDrawerAction.IMPORT_BILLS), data.map(MiuixDrawerEntry::action))
    }

    private fun fullyWiredDrawer(): List<MiuixDrawerSection> =
        miuixDrawerSections(
            backupRestoreWired = true,
            readableExportWired = true,
            recycleBinWired = true,
        )
}
