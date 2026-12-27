package com.unifiedledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.EntryType
import com.unifiedledger.ui.shell.DARK_MINE_LABEL
import com.unifiedledger.ui.shell.DARK_MINE_PLACEHOLDER
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkLedgerShell
import com.unifiedledger.ui.shell.DarkReconciliationGateway
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.DarkShellNavigation
import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.DarkShellTopAction
import com.unifiedledger.ui.shell.darkDecodeExternalNavigationRequest
import com.unifiedledger.ui.shell.darkEncodeExternalNavigationRequest
import com.unifiedledger.ui.shell.darkEntryKindForEntryType
import com.unifiedledger.ui.shell.darkNextEntrySheetRequestKey
import com.unifiedledger.ui.shell.darkReleasedShareDeliveryOnDefer
import com.unifiedledger.ui.shell.darkReleasedShareDeliveryOnReplace
import com.unifiedledger.ui.shell.darkSettleShareDeliveryId
import com.unifiedledger.ui.shell.darkShareRejectionMessage
import com.unifiedledger.ui.shell.darkShellBumpedDataVersion
import com.unifiedledger.ui.shell.darkShellMineAvatarTabs
import com.unifiedledger.ui.shell.darkShellMineReadinessPending
import com.unifiedledger.ui.shell.darkShellOverlayDismissBlocked
import com.unifiedledger.ui.shell.darkShellOverlayRenderOrder
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.darkShellTabForDockIndex
import com.unifiedledger.ui.shell.darkShellTabForName
import com.unifiedledger.ui.shell.darkShellTopAction
import com.unifiedledger.ui.shell.darkShellTopOverlay
import com.unifiedledger.ui.shell.resolveDarkShellExternalNavigation
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.darkLedgerAmountTextStyle
import com.unifiedledger.ui.theme.darkLedgerColorScheme
import com.unifiedledger.ui.theme.darkLedgerTypography
import com.unifiedledger.ui.theme.tabularNumbers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkLedgerShellTest {
    @Test
    fun darkLedgerColorsMatchWarmPaperDarkDefaults() {
        val colors = DarkLedgerColors()
        assertEquals(Color(0xFF1C1C1A), colors.bg)
        assertEquals(Color(0xFF141412), colors.bgDeep)
        assertEquals(Color(0xFF24231F), colors.surface)
        assertEquals(Color(0xFF2E2C27), colors.surface2)
        assertEquals(Color(0xFF393630), colors.surface3)
        assertEquals(Color(0xED24231F), colors.surfaceGlass)
        assertEquals(Color(0xFFF4EFE6), colors.ink)
        assertEquals(Color(0xFFCFC7BA), colors.ink2)
        assertEquals(Color(0xFFB3AA9B), colors.muted)
        assertEquals(Color(0xFFADA495), colors.faint)
        assertEquals(Color(0x1AFFFFFF), colors.line)
        assertEquals(Color(0x2EFFFFFF), colors.line2)
        assertEquals(Color(0xFFE5926F), colors.accent)
        assertEquals(Color(0xFFE5926F), colors.accentStrong)
        assertEquals(Color(0x24E5926F), colors.accentSoft)
        assertEquals(Color(0xFF1C1C1A), colors.accentOn)
        assertEquals(Color(0xFFE5926F), colors.accentText)
        assertEquals(Color(0xFFFF8A78), colors.signal)
        assertEquals(Color(0x29FF8A78), colors.signalSoft)
        assertEquals(Color(0xFF9DB88F), colors.green)
        assertEquals(Color(0xFFF4EFE6), colors.red)
        assertEquals(Color(0xFFE0B36A), colors.amber)
        assertEquals(Color(0xFFE5926F), colors.teal)
        assertEquals(Color(0xFFE5926F), colors.violet)
        assertEquals(Color(0xFFFF8A78), colors.rose)
        assertEquals(Color(0xFF9CA8B8), colors.transfer)
        assertEquals(Color(0xFF24231F), colors.heroBg)
        assertEquals(Color(0xFFF4EFE6), colors.heroInk)
        assertEquals(Color(0xFF1C1C1A), colors.inkOn)
        assertEquals(Color(0xFFB3AA9B), colors.heroMuted)
    }

    @Test
    fun darkLedgerTypographyHierarchyUsesSerifDisplayAndSansBody() {
        val typography = darkLedgerTypography()
        assertEquals(FontFamily.Serif, typography.displaySmall.fontFamily)
        assertEquals(FontFamily.Serif, typography.headlineMedium.fontFamily)
        assertEquals(FontFamily.Serif, typography.headlineSmall.fontFamily)
        assertEquals(FontFamily.SansSerif, typography.bodyLarge.fontFamily)
        assertEquals(FontFamily.SansSerif, typography.bodyMedium.fontFamily)
        assertEquals(FontFamily.SansSerif, typography.bodySmall.fontFamily)
        assertEquals(FontFamily.SansSerif, typography.titleLarge.fontFamily)
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, typography.displaySmall.fontFeatureSettings)
    }

    @Test
    fun darkShellTabsHaveExactlyFourEntriesInCurrentOrder() {
        assertEquals(
            listOf("账本", "日历", "洞察", "资产"),
            DarkShellTab.entries.map { it.label },
        )
        assertEquals(
            listOf("账本（占位）", "日历（占位）", "洞察（占位）", "资产（占位）"),
            DarkShellTab.entries.map { it.placeholderText },
        )
        assertEquals(
            setOf(DarkShellTab.LEDGER, DarkShellTab.CALENDAR, DarkShellTab.INSIGHTS, DarkShellTab.ASSETS),
            darkShellMineAvatarTabs,
        )
        assertFalse(DarkShellTab.entries.any { it.label == DARK_MINE_LABEL })
    }

    @Test
    fun savedTabNamesResolveAndUnknownNamesFallBackToLedger() {
        assertEquals(DarkShellTab.LEDGER, darkShellTabForName("LEDGER"))
        assertEquals(DarkShellTab.CALENDAR, darkShellTabForName("CALENDAR"))
        assertEquals(DarkShellTab.INSIGHTS, darkShellTabForName("INSIGHTS"))
        assertEquals(DarkShellTab.ASSETS, darkShellTabForName("ASSETS"))
        assertEquals(DarkShellTab.LEDGER, darkShellTabForName("unknown"))
        assertEquals(DarkShellTab.LEDGER, darkShellTabForName(null))
        assertEquals(DarkShellTab.CALENDAR, darkShellTabForDockIndex(1))
        assertEquals(DarkShellTab.INSIGHTS, darkShellTabForDockIndex(2))
        assertEquals(DarkShellTab.ASSETS, darkShellTabForDockIndex(3))
        assertNull(darkShellTabForDockIndex(4))
        assertNull(darkShellTabForDockIndex(-1))
    }

    @Test
    fun topActionOnlyShowsQuickEntryOnLedgerAndCreateAccountOnAssetsWhenAvailable() {
        assertEquals(DarkShellTopAction.QUICK_ENTRY, darkShellTopAction(DarkShellTab.LEDGER, assetsCanCreate = false))
        assertEquals(DarkShellTopAction.CREATE_ACCOUNT, darkShellTopAction(DarkShellTab.ASSETS, assetsCanCreate = true))
        assertEquals(DarkShellTopAction.NONE, darkShellTopAction(DarkShellTab.ASSETS, assetsCanCreate = false))
        assertEquals(DarkShellTopAction.NONE, darkShellTopAction(DarkShellTab.CALENDAR, assetsCanCreate = true))
        assertEquals(DarkShellTopAction.NONE, darkShellTopAction(DarkShellTab.INSIGHTS, assetsCanCreate = true))
    }

    @Test
    fun everyTabAvatarOpensMineAndBackReturnsToOriginalTab() {
        DarkShellTab.entries.forEach { tab ->
            val opened = DarkShellNavigation(selectedTab = tab).openMine()
            assertTrue(opened.showMine)
            assertEquals(tab, opened.selectedTab)

            val returned = opened.closeMine()
            assertFalse(returned.showMine)
            assertEquals(tab, returned.selectedTab)
        }
        assertEquals("我的", DARK_MINE_LABEL)
        assertEquals("我的（占位）", DARK_MINE_PLACEHOLDER)
    }

    @Test
    fun selectingTabLeavesMineAndKeepsTheSelectedTab() {
        val navigation =
            DarkShellNavigation(selectedTab = DarkShellTab.ASSETS)
                .openMine()
                .selectTab(DarkShellTab.INSIGHTS)
        assertFalse(navigation.showMine)
        assertEquals(DarkShellTab.INSIGHTS, navigation.selectedTab)
    }

    @Test
    fun darkLedgerColorSchemeMapsCoreRoles() {
        val colors = DarkLedgerColors()
        val scheme = darkLedgerColorScheme(colors)
        assertEquals(colors.bg, scheme.background)
        assertEquals(colors.ink, scheme.onBackground)
        assertEquals(colors.surface, scheme.surface)
        assertEquals(colors.ink, scheme.onSurface)
        assertEquals(colors.surface2, scheme.surfaceVariant)
        assertEquals(colors.ink2, scheme.onSurfaceVariant)
        assertEquals(colors.accent, scheme.primary)
        assertEquals(colors.accentOn, scheme.onPrimary)
        assertEquals(colors.signal, scheme.error)
        assertEquals(colors.line2, scheme.outline)
        assertEquals(colors.line, scheme.outlineVariant)
    }

    @Test
    fun darkShellTopOverlayPrioritizesOverlaysAboveMine() {
        assertEquals(
            DarkShellOverlay.ENTRY_SHEET,
            darkShellTopOverlay(
                showEntrySheet = true,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.DETAIL,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.ACCOUNT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = true,
                showSearch = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.SEARCH,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = true,
            ),
        )
        assertEquals(
            null,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = false,
            ),
        )
    }

    @Test
    fun recycleBinOverlayIsLowestPriorityAndClosesLast() {
        assertEquals(
            DarkShellOverlay.RECYCLE_BIN,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = false,
                showRecycleBin = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.ENTRY_SHEET,
            darkShellTopOverlay(
                showEntrySheet = true,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.DETAIL,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.ACCOUNT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.SEARCH,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = true,
                showRecycleBin = true,
            ),
        )
        assertNull(
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = false,
                showRecycleBin = false,
            ),
        )
        assertEquals(DarkShellOverlay.RECYCLE_BIN, DarkShellOverlay.entries.last())
    }

    @Test
    fun overlayRenderOrderMatchesBackPriorityAndDismissalIsBlockedWhileSubmitting() {
        assertEquals(DarkShellOverlay.entries.reversed(), darkShellOverlayRenderOrder)
        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.DETAIL, detailSubmitting = true, recycleSubmitting = false))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.DETAIL, detailSubmitting = false, recycleSubmitting = true))
        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.RECYCLE_BIN, detailSubmitting = false, recycleSubmitting = true))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.RECYCLE_BIN, detailSubmitting = true, recycleSubmitting = false))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.SEARCH, detailSubmitting = true, recycleSubmitting = true))
        assertFalse(darkShellOverlayDismissBlocked(null, detailSubmitting = true, recycleSubmitting = true))
    }

    @Test
    fun darkLedgerTypographyConfiguresScaleAndTabularNumbers() {
        val typography = darkLedgerTypography()
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, typography.displaySmall.fontFeatureSettings)
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, typography.headlineMedium.fontFeatureSettings)
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, typography.headlineSmall.fontFeatureSettings)
        assertEquals(18.sp, typography.titleLarge.fontSize)
        assertEquals(14.sp, typography.bodyMedium.fontSize)
        assertEquals(12.sp, typography.bodySmall.fontSize)
        assertEquals(14.sp, typography.labelLarge.fontSize)

        val customAmount = TextStyle(fontSize = 16.sp).tabularNumbers()
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, customAmount.fontFeatureSettings)
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, darkLedgerAmountTextStyle().fontFeatureSettings)
    }

    @Test
    fun resolveDarkShellExternalNavigationHandlesShortcutsAndShares() {
        val openExpense =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.ASSETS,
                request = ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE),
            )
        assertEquals(DarkShellTab.ASSETS, openExpense.selectedTab)
        assertFalse(openExpense.showMine)
        assertTrue(openExpense.showEntrySheet)
        assertFalse(openExpense.showSearch)
        assertTrue(openExpense.clearDetail)
        assertTrue(openExpense.clearAccount)
        assertFalse(openExpense.resetLedgerMonth)
        assertNull(openExpense.pendingShareDeliveryId)
        assertEquals(EntryType.EXPENSE, openExpense.pendingEntryType)
        assertEquals(DarkEntryKind.EXPENSE, darkEntryKindForEntryType(openExpense.pendingEntryType))

        val openIncome =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.LEDGER,
                request = ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME),
            )
        assertEquals(EntryType.INCOME, openIncome.pendingEntryType)
        assertEquals(DarkEntryKind.INCOME, darkEntryKindForEntryType(openIncome.pendingEntryType))
        assertTrue(openIncome.showEntrySheet)

        val openShare =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.LEDGER,
                request = ExternalNavigationRequest.OpenImport("delivery-42"),
            )
        assertEquals(DarkShellTab.LEDGER, openShare.selectedTab)
        assertTrue(openShare.showMine)
        assertFalse(openShare.showEntrySheet)
        assertEquals("delivery-42", openShare.pendingShareDeliveryId)

        val openImportTab =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.INSIGHTS,
                request = ExternalNavigationRequest.OpenImportTab,
            )
        assertEquals(DarkShellTab.INSIGHTS, openImportTab.selectedTab)
        assertTrue(openImportTab.showMine)
        assertFalse(openImportTab.showEntrySheet)
        assertNull(openImportTab.pendingShareDeliveryId)

        val openCurrentMonth =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.ASSETS,
                request = ExternalNavigationRequest.OpenCurrentMonth,
            )
        assertEquals(DarkShellTab.LEDGER, openCurrentMonth.selectedTab)
        assertFalse(openCurrentMonth.showMine)
        assertFalse(openCurrentMonth.showEntrySheet)
        assertTrue(openCurrentMonth.resetLedgerMonth)

        val calendarEntry =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.CALENDAR,
                request = ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE),
            )
        assertEquals(DarkShellTab.CALENDAR, calendarEntry.selectedTab)
        assertTrue(calendarEntry.showEntrySheet)
        val calendarImport =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.CALENDAR,
                request = ExternalNavigationRequest.OpenImport("delivery-calendar"),
            )
        assertEquals(DarkShellTab.CALENDAR, calendarImport.selectedTab)
        assertTrue(calendarImport.showMine)
        val calendarImportTab =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.CALENDAR,
                request = ExternalNavigationRequest.OpenImportTab,
            )
        assertEquals(DarkShellTab.CALENDAR, calendarImportTab.selectedTab)
        assertTrue(calendarImportTab.showMine)
        val calendarMonth =
            resolveDarkShellExternalNavigation(
                currentTab = DarkShellTab.CALENDAR,
                request = ExternalNavigationRequest.OpenCurrentMonth,
            )
        assertEquals(DarkShellTab.LEDGER, calendarMonth.selectedTab)
        assertTrue(calendarMonth.resetLedgerMonth)
    }

    @Test
    fun busyShellDefersExternalNavigationUntilOperationsSettle() {
        val request = ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME)
        assertFalse(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState()))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(quickEntryHasUnsavedInput = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(quickEntryBusy = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(importInProgress = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(importUnsavedDrafts = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(importUnknownPending = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(exportRunning = true)))
    }

    @Test
    fun inFlightDetailOrRecycleSubmissionDefersExternalNavigationAndDrain() {
        val request = ExternalNavigationRequest.OpenImport("delivery-retained")
        val idle = DarkShellBusyState()
        assertTrue(darkShellShouldDeferExternalNavigation(request, idle, detailSubmitting = true))
        assertTrue(darkShellShouldDeferExternalNavigation(request, idle, recycleSubmitting = true))
        assertFalse(
            darkShellShouldDeferExternalNavigation(
                request,
                idle,
                detailSubmitting = false,
                recycleSubmitting = false,
            ),
        )
        assertFalse(darkShellShouldDrainDeferredNavigation(idle, request, detailSubmitting = true))
        assertFalse(darkShellShouldDrainDeferredNavigation(idle, request, recycleSubmitting = true))
        assertTrue(
            darkShellShouldDrainDeferredNavigation(
                idle,
                request,
                detailSubmitting = false,
                recycleSubmitting = false,
            ),
        )
    }

    @Test
    fun darkShareRejectionMessageCoversEveryReasonInConciseChinese() {
        ShareRejectionReason.entries.forEach { reason ->
            val message = darkShareRejectionMessage(reason)
            assertTrue(message.startsWith("无法接收分享："), "unexpected copy for $reason: $message")
            assertTrue(message.length > "无法接收分享：".length)
        }
    }

    @Test
    fun externalNavigationChannelDeliversToResumedHostAndUnsubscribesCleanly() {
        val channel = ExternalNavigationChannel()
        val hostToken = Any()
        val receivedRequests = mutableListOf<ExternalNavigationRequest>()
        val receivedRejections = mutableListOf<ShareRejectionReason>()

        channel.deliver(ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME))
        channel.subscribe(hostToken) { receivedRequests += it }
        channel.subscribeShareRejections(hostToken) { receivedRejections += it }
        assertTrue(receivedRequests.isEmpty())

        channel.onHostResumed(hostToken)
        assertEquals(
            listOf<ExternalNavigationRequest>(ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME)),
            receivedRequests,
        )

        channel.notifyShareRejection(ShareRejectionReason.DECLARED_SIZE_EXCEEDS_LIMIT)
        assertEquals(listOf(ShareRejectionReason.DECLARED_SIZE_EXCEEDS_LIMIT), receivedRejections)

        channel.subscribe(hostToken, null)
        channel.subscribeShareRejections(hostToken, null)
        channel.deliver(ExternalNavigationRequest.OpenImportTab)
        channel.notifyShareRejection(ShareRejectionReason.MISSING_STREAM)
        assertEquals(1, receivedRequests.size)
        assertEquals(1, receivedRejections.size)
    }

    @Test
    fun pendingExternalNavigationSurvivesSaveableEncodingAndReleasesReplacedShare() {
        val requests =
            listOf(
                ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE),
                ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME),
                ExternalNavigationRequest.OpenNewEntry(EntryType.TRANSFER),
                ExternalNavigationRequest.OpenImport("delivery-1"),
                ExternalNavigationRequest.OpenImportTab,
                ExternalNavigationRequest.OpenCurrentMonth,
            )
        requests.forEach { request ->
            val encoded = darkEncodeExternalNavigationRequest(request)
            assertEquals(request, darkDecodeExternalNavigationRequest(encoded))
        }
        assertNull(darkDecodeExternalNavigationRequest(darkEncodeExternalNavigationRequest(null)))

        assertEquals(
            "delivery-1",
            darkReleasedShareDeliveryOnReplace(
                ExternalNavigationRequest.OpenImport("delivery-1"),
                ExternalNavigationRequest.OpenImport("delivery-2"),
            ),
        )
        assertEquals(
            "delivery-1",
            darkReleasedShareDeliveryOnReplace(
                ExternalNavigationRequest.OpenImport("delivery-1"),
                ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE),
            ),
        )
        assertNull(
            darkReleasedShareDeliveryOnReplace(
                ExternalNavigationRequest.OpenImport("delivery-1"),
                ExternalNavigationRequest.OpenImport("delivery-1"),
            ),
        )
    }

    @Test
    fun repeatedShortcutIncrementsTheQuickEntryRequestKey() {
        val income = ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME)
        val first = darkNextEntrySheetRequestKey(income, 3)
        val second = darkNextEntrySheetRequestKey(income, first)
        assertEquals(4, first)
        assertEquals(5, second)
        assertEquals(
            3,
            darkNextEntrySheetRequestKey(ExternalNavigationRequest.OpenImportTab, 3),
        )
    }

    @Test
    fun deferredExternalNavigationWaitsForQuickEntryReadinessReport() {
        val request = ExternalNavigationRequest.OpenImportTab
        val idle = DarkShellBusyState()
        assertFalse(darkShellShouldDeferExternalNavigation(request, idle, editorReadinessPending = false))
        assertTrue(darkShellShouldDeferExternalNavigation(request, idle, editorReadinessPending = true))
        assertTrue(darkShellShouldDrainDeferredNavigation(idle, request, editorReadinessPending = false))
        assertFalse(darkShellShouldDrainDeferredNavigation(idle, request, editorReadinessPending = true))
        assertFalse(
            darkShellShouldDrainDeferredNavigation(
                DarkShellBusyState(quickEntryHasUnsavedInput = true),
                request,
                editorReadinessPending = false,
            ),
        )
        assertFalse(darkShellShouldDrainDeferredNavigation(idle, null, editorReadinessPending = false))
    }

    @Test
    fun restoredMineDefersExternalNavigationUntilMineReadinessIsReported() {
        val request = ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE)
        val idle = DarkShellBusyState()
        assertTrue(darkShellMineReadinessPending(showMine = true, mineReady = false))
        assertFalse(darkShellMineReadinessPending(showMine = true, mineReady = true))
        assertFalse(darkShellMineReadinessPending(showMine = false, mineReady = false))

        assertTrue(darkShellShouldDeferExternalNavigation(request, idle, mineReadinessPending = true))
        assertFalse(darkShellShouldDrainDeferredNavigation(idle, request, mineReadinessPending = true))
        assertTrue(darkShellShouldDrainDeferredNavigation(idle, request, mineReadinessPending = false))
        assertFalse(darkShellShouldDeferExternalNavigation(request, idle, mineReadinessPending = false))
    }

    @Test
    fun deferringIncomingShareNeverReleasesTheAlreadyClaimedShare() {
        val incomingB = ExternalNavigationRequest.OpenImport("delivery-B")
        // A is already claimed/in-flight by Mine; deferring B must not release A.
        assertNull(darkReleasedShareDeliveryOnDefer(null, incomingB, claimedShareDeliveryId = "delivery-A"))
        assertNull(darkReleasedShareDeliveryOnDefer(incomingB, incomingB, claimedShareDeliveryId = "delivery-A"))
        // A previously deferred un-claimed share being replaced is still released.
        assertEquals(
            "delivery-C",
            darkReleasedShareDeliveryOnDefer(
                ExternalNavigationRequest.OpenImport("delivery-C"),
                incomingB,
                claimedShareDeliveryId = "delivery-A",
            ),
        )
        assertEquals(
            "delivery-C",
            darkReleasedShareDeliveryOnDefer(
                ExternalNavigationRequest.OpenImport("delivery-C"),
                ExternalNavigationRequest.OpenNewEntry(EntryType.EXPENSE),
                claimedShareDeliveryId = "delivery-A",
            ),
        )
    }

    @Test
    fun shareDeliverySettlesOnlyTheMatchingDeliveryId() {
        assertEquals("delivery-1", darkSettleShareDeliveryId("delivery-1", "delivery-2"))
        assertEquals("delivery-2", darkSettleShareDeliveryId("delivery-2", "delivery-1"))
        assertEquals(null, darkSettleShareDeliveryId("delivery-1", "delivery-1"))
        assertEquals("delivery-1", darkSettleShareDeliveryId("delivery-1", null))
        assertEquals(null, darkSettleShareDeliveryId(null, "delivery-1"))
    }

    @Test
    fun budgetWriteBumpsShellDataVersionForLedgerAndInsightsReload() {
        assertEquals(1, darkShellBumpedDataVersion(0))
        assertEquals(4, darkShellBumpedDataVersion(3))
    }

    @Test
    fun appearanceModeSwitchingResolvesShellDarkThemeAcrossAllModes() {
        val preferences = InMemoryAppearancePreferences()
        for (systemDark in listOf(false, true)) {
            for (mode in listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark)) {
                preferences.setAppearance(mode)
                assertEquals(
                    resolveDarkMode(mode, systemDark),
                    resolveDarkMode(preferences.appearance(), systemDark),
                )
            }
            preferences.setAppearance(AppearanceMode.FollowSystem)
            assertEquals(systemDark, resolveDarkMode(preferences.appearance(), systemDark))
            preferences.setAppearance(AppearanceMode.Light)
            assertFalse(resolveDarkMode(preferences.appearance(), systemDark))
            preferences.setAppearance(AppearanceMode.Dark)
            assertTrue(resolveDarkMode(preferences.appearance(), systemDark))
        }
    }

    @Test
    fun shellAcceptsReconciliationGatewayAndKeepsLegacyDefault() {
        val gateway = object : DarkReconciliationGateway {}
        val wired: @Composable () -> Unit = { DarkLedgerShell(reconciliationGateway = gateway) }
        val legacy: @Composable () -> Unit = { DarkLedgerShell() }
        assertNotNull(wired)
        assertNotNull(legacy)
        assertFalse(gateway.available)
    }
}
