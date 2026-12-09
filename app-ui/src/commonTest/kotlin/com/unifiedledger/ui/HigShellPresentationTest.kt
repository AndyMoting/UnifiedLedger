package com.unifiedledger.ui

import com.unifiedledger.ui.components.hig.HIG_DRAWER_CLOSE_ENTRY
import com.unifiedledger.ui.components.hig.HIG_DRAWER_NEW_LEDGER_SUFFIX
import com.unifiedledger.ui.components.hig.HIG_DRAWER_UNAVAILABLE_SUFFIX
import com.unifiedledger.ui.components.hig.HigDrawerAction
import com.unifiedledger.ui.components.hig.HigDrawerEntry
import com.unifiedledger.ui.components.hig.HigDrawerSection
import com.unifiedledger.ui.components.hig.HigTabBarForm
import com.unifiedledger.ui.components.hig.higDrawerRowDescription
import com.unifiedledger.ui.components.hig.higDrawerSections
import com.unifiedledger.ui.components.hig.higSegmentedSelectedIndex
import com.unifiedledger.ui.components.hig.higTabBarForm
import com.unifiedledger.ui.components.hig.higTopBarBackText
import com.unifiedledger.ui.hig.settings.HIG_APPEARANCE_MODE_LABELS
import com.unifiedledger.ui.hig.settings.higGlassLevelChecked
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G8's shell presentation projection (spec §9.1/§9.2/§9.3/§9.4/§9.5): every decision the HIG shell makes
 * before it composes anything — which Tab-bar form, whether the FAB and the accessory exist, the toolbar
 * title, and the drawer's four groups with their exact rows, suffixes and disabled rows.
 *
 * These are pure so they run in `commonTest` with no composition, no device and no clock.
 */
class HigShellPresentationTest {
    // ---- §9.2 Tab-bar forms ----

    @Test
    fun theRestingShellUsesTheExpandedTabBar() {
        assertEquals(HigTabBarForm.EXPANDED, higTabBarForm(shellPageOpen = false, minimized = false))
    }

    @Test
    fun pastOneHundredAndTwentyDpTheTabBarMinimizes() {
        assertEquals(HigTabBarForm.MINIMIZED, higTabBarForm(shellPageOpen = false, minimized = true))
    }

    @Test
    fun aPushedShellPageHidesTheTabBarEvenWhenMinimized() {
        assertEquals(HigTabBarForm.HIDDEN, higTabBarForm(shellPageOpen = true, minimized = false))
        assertEquals(HigTabBarForm.HIDDEN, higTabBarForm(shellPageOpen = true, minimized = true))
    }

    @Test
    fun theThreeTabBarFormsAreDistinct() {
        assertEquals(3, HigTabBarForm.entries.size)
    }

    // ---- §9.3/§9.4 FAB and accessory ----

    @Test
    fun theComposeFabExistsOnTheHomeTabOnly() {
        assertTrue(higShowsComposeFab(P503Tab.HOME))
        assertFalse(higShowsComposeFab(P503Tab.ACCOUNTS))
        assertFalse(higShowsComposeFab(P503Tab.ANALYSIS))
        assertFalse(higShowsComposeFab(null))
    }

    @Test
    fun theAccessoryNeedsTheHomeTabAndAPositiveCount() {
        assertTrue(higShowsPendingAccessory(P503Tab.HOME, 3, minimized = false))
        assertFalse(higShowsPendingAccessory(P503Tab.HOME, 0, minimized = false), "0 renders nothing (the §9.4 opacity-0 equivalent)")
        assertFalse(higShowsPendingAccessory(P503Tab.HOME, null, minimized = false), "null means no count is known")
        assertFalse(higShowsPendingAccessory(P503Tab.ACCOUNTS, 3, minimized = false))
        assertFalse(higShowsPendingAccessory(P503Tab.ANALYSIS, 1, minimized = false))
        assertFalse(higShowsPendingAccessory(null, 1, minimized = false))
    }

    @Test
    fun theAccessoryFadesWithTheMinimizedTabBar() {
        // §9.4 「Tab 最小化时同步淡出」: the minimized bar carries no accessory even with a real count (P2-6).
        assertFalse(higShowsPendingAccessory(P503Tab.HOME, 3, minimized = true))
        assertTrue(higShowsPendingAccessory(P503Tab.HOME, 3, minimized = false))
    }

    // ---- §9.1 pushed-page back label (P2-5) ----

    @Test
    fun thePushedPageBackLabelNamesTheTabItWasPushedFrom() {
        // The host builds `backLabel` with `higShellBackLabel(current.selectedTab)`, so opening the
        // settings/about page from 账户 reads `‹ 账户` — it must never hard-code `首页`.
        assertEquals("首页", higShellBackLabel(P503Tab.HOME))
        assertEquals("账户", higShellBackLabel(P503Tab.ACCOUNTS))
        assertEquals("分析", higShellBackLabel(P503Tab.ANALYSIS))
        assertEquals("导入账单", higShellBackLabel(null))
        assertEquals("‹ 账户", higTopBarBackText(higShellBackLabel(P503Tab.ACCOUNTS)))
        assertEquals("‹ 分析", higTopBarBackText(higShellBackLabel(P503Tab.ANALYSIS)))
    }

    // ---- §9.16 segmented + §7.1 glass single-choice projections (P2-7) ----

    @Test
    fun theSegmentedSelectionProjectionIsTheOnlyItemThatClaimsSelected() {
        assertEquals(0, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 0))
        assertEquals(2, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 2))
        assertEquals(-1, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, 3), "past the last item nothing is selected")
        assertEquals(-1, higSegmentedSelectedIndex(HIG_APPEARANCE_MODE_LABELS, -1), "before the first item nothing is selected")
        assertEquals(-1, higSegmentedSelectedIndex(emptyList(), 0))
    }

    @Test
    fun theGlassChoiceProjectionChecksExactlyOneLevel() {
        HigGlassLevel.entries.forEach { level ->
            assertEquals(level == HigGlassLevel.Default, higGlassLevelChecked(level, HigGlassLevel.Default))
        }
        assertTrue(higGlassLevelChecked(HigGlassLevel.Solid, HigGlassLevel.Solid))
        assertEquals(1, HigGlassLevel.entries.count { higGlassLevelChecked(it, HigGlassLevel.Fully) })
    }

    // ---- §9.1 toolbar title ----

    @Test
    fun theToolbarTitleUsesTheFrozenTabCopy() {
        assertEquals("首页", higShellTitle(P503Tab.HOME))
        assertEquals("账户", higShellTitle(P503Tab.ACCOUNTS))
        assertEquals("分析", higShellTitle(P503Tab.ANALYSIS))
        assertEquals("导入账单", higShellTitle(null))
    }

    // ---- §9.5 drawer projection ----

    @Test
    fun theDrawerHasFourGroupsInTheSpecOrder() {
        val sections = fullyWiredDrawer()
        assertEquals(listOf("账本", "数据", "设置", "关于"), sections.map(HigDrawerSection::title))
    }

    @Test
    fun everyGroupCarriesTheSpecRows() {
        val sections = fullyWiredDrawer()
        assertEquals(listOf("账户与分类管理", "新建账本"), sections[0].entries.map(HigDrawerEntry::label))
        assertEquals(listOf("备份与恢复", "导出账目", "回收站", "导入账单"), sections[1].entries.map(HigDrawerEntry::label))
        assertEquals(listOf("外观与显示"), sections[2].entries.map(HigDrawerEntry::label))
        assertEquals(listOf("版本与许可"), sections[3].entries.map(HigDrawerEntry::label))
    }

    @Test
    fun everyRowMapsToOneHostRoute() {
        val sections = fullyWiredDrawer()
        assertEquals(
            listOf(
                HigDrawerAction.ACCOUNTS,
                HigDrawerAction.NEW_LEDGER_PLACEHOLDER,
                HigDrawerAction.BACKUP_RESTORE,
                HigDrawerAction.READABLE_EXPORT,
                HigDrawerAction.RECYCLE_BIN,
                HigDrawerAction.IMPORT_BILLS,
                HigDrawerAction.SETTINGS,
                HigDrawerAction.ABOUT,
            ),
            sections.flatMap { section -> section.entries.map(HigDrawerEntry::action) },
        )
        assertEquals(HigDrawerAction.CLOSE, HIG_DRAWER_CLOSE_ENTRY.action)
        assertEquals("关闭菜单", HIG_DRAWER_CLOSE_ENTRY.label)
        assertTrue(HIG_DRAWER_CLOSE_ENTRY.enabled)
    }

    @Test
    fun theNewLedgerRowIsTheDisabledStaticExplanation() {
        val newLedger = fullyWiredDrawer()[0].entries.single { it.action == HigDrawerAction.NEW_LEDGER_PLACEHOLDER }
        assertFalse(newLedger.enabled, "新建账本 is the frozen placeholder, never a dead button")
        assertEquals(HIG_DRAWER_NEW_LEDGER_SUFFIX, newLedger.suffix)
    }

    @Test
    fun aFullyWiredDrawerHasNoSuffixOnTheDataRowsExceptTheBackupPair() {
        val data = fullyWiredDrawer()[1].entries
        assertEquals("导出 · 恢复备份", data[0].suffix)
        assertNull(data[1].suffix)
        assertNull(data[2].suffix)
        assertNull(data[3].suffix)
    }

    @Test
    fun aWiredCarrierWithAnUnwiredRestoreDegradesToTheExportSuffix() {
        val data =
            higDrawerSections(
                backupRestoreWired = true,
                restoreWired = false,
                readableExportWired = true,
                recycleBinWired = true,
            )[1].entries
        assertEquals("导出", data[0].suffix)
        assertTrue(data[0].enabled)
    }

    @Test
    fun anUnwiredDataRowIsTheHonestDisabledShape() {
        val data =
            higDrawerSections(
                backupRestoreWired = false,
                restoreWired = false,
                readableExportWired = false,
                recycleBinWired = false,
            )[1].entries
        val wiringGated =
            listOf(
                HigDrawerAction.BACKUP_RESTORE,
                HigDrawerAction.READABLE_EXPORT,
                HigDrawerAction.RECYCLE_BIN,
            )
        data.filter { it.action in wiringGated }.forEach { entry ->
            assertFalse(entry.enabled, "${entry.label} must be disabled when unwired")
            assertEquals(HIG_DRAWER_UNAVAILABLE_SUFFIX, entry.suffix)
        }
        // 导入账单 is the one data row that is always wired (it is the state-internal import surface).
        val importBills = data.single { it.action == HigDrawerAction.IMPORT_BILLS }
        assertTrue(importBills.enabled)
        assertNull(importBills.suffix)
    }

    @Test
    fun theRowAnnouncementCarriesTheHonestSuffix() {
        assertEquals(
            "备份与恢复，暂未开放",
            higDrawerRowDescription(HigDrawerEntry(HigDrawerAction.BACKUP_RESTORE, "备份与恢复", enabled = false, suffix = HIG_DRAWER_UNAVAILABLE_SUFFIX)),
        )
        assertEquals(
            "导入账单",
            higDrawerRowDescription(HigDrawerEntry(HigDrawerAction.IMPORT_BILLS, "导入账单", enabled = true)),
        )
    }

    private fun fullyWiredDrawer(): List<HigDrawerSection> =
        higDrawerSections(
            backupRestoreWired = true,
            restoreWired = true,
            readableExportWired = true,
            recycleBinWired = true,
        )
}
