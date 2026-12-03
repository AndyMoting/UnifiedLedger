package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionListPage
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * D-372 batch 5 (task-19 continuation): the import-session management entry and the session-scoped
 * review list.
 *
 * What these tests pin, and nothing else:
 *
 * - opening one explicit handle filters the list, and a page read under another scope (another
 *   session, or the whole ledger) is ABSORBED — the late-page/refresh guard;
 * - two sessions never mix rows, and switching between them drops the previous scope's rows,
 *   cursor and selection;
 * - the filter is only ever left by the explicit 切回全部;
 * - a reopened session reports what the ledger authoritatively holds (creation confirmations) and
 *   what still needs the user's explicit grant, and it pre-checks nothing;
 * - a header-less pick shows only known facts and never claims completeness;
 * - management paging is round-tokened (a late page cannot land in a later round), appends dedupe
 *   by handle, and a failed read keeps the rows with a visible retry;
 * - the whole family is absorbed on every other surface instead of throwing (no new ISE path).
 */
class P503ImportSessionManagementTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer: P503Reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    // ---------------------------------------------------------------- fixtures

    private fun row(
        candidateId: String,
        sourceInputRef: String,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = "ordinary_flow",
            sourceInputRef = sourceInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "expense",
            statusToken = "trade_success",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private fun overview(view: ImportReviewView): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            selectedTab = P503Tab.HOME,
            importSurface = true,
            importReview = view,
        )

    private fun view(
        rows: List<ImportReviewRow> = emptyList(),
        management: ImportSessionManagementView? = null,
    ): ImportReviewView =
        ImportReviewView(
            rows = rows,
            sessionManagement = management,
        )

    private fun listItem(
        handle: String,
        headerBacked: Boolean = true,
    ): ImportSessionListItem =
        ImportSessionListItem(
            inputRef = handle,
            formatId = if (headerBacked) "cmb-csv" else null,
            expectedRecordCount = if (headerBacked) 2L else null,
            createdAt = if (headerBacked) "2026-09-01T00:00:00Z" else null,
            recordedItemCount = if (headerBacked) 2 else 0,
            sourceRecordCount = 2,
            headerBacked = headerBacked,
        )

    private fun pageLoad(
        vararg handles: String,
        next: String? = null,
    ): ImportSessionPageLoad =
        ImportSessionPageLoad.Page(
            ImportSessionListPage(
                sessions = handles.map { listItem(it) },
                nextAfterInputRef = next,
            ),
        )

    private fun item(
        ordinal: Int,
        disposition: ImportSessionItemDisposition = ImportSessionItemDisposition.INTAKEN,
        selected: Boolean = true,
        confirmedTransactionId: String? = null,
    ): ImportSessionItemRecord =
        ImportSessionItemRecord(
            recordOrdinal = ordinal,
            disposition = disposition,
            selected = selected,
            intakeRequestId = "request-$ordinal",
            sourceId = "source-$ordinal",
            provenance = ImportSessionItemProvenance.PERSISTED,
            confirmedTransactionId = confirmedTransactionId,
            confirmedAt = confirmedTransactionId?.let { "2026-09-02T00:00:00Z" },
        )

    private fun recovery(
        inputRef: String = "session-a",
        items: List<ImportSessionItemRecord>,
        expectedRecordCount: Long? = items.size.toLong(),
        unprovenRows: List<ImportSessionUnprovenRow> = emptyList(),
        unlocatedRecordCount: Long = 0L,
    ): ImportSessionRecovery =
        ImportSessionRecovery(
            inputRef = inputRef,
            formatId = "cmb-csv",
            expectedRecordCount = expectedRecordCount,
            createdAt = "2026-09-01T00:00:00Z",
            items = items,
            unprovenRows = unprovenRows,
            unlocatedRecordCount = unlocatedRecordCount,
        )

    private fun filteredTo(
        handle: String,
        rows: List<ImportReviewRow>,
    ): P503AppState.OverviewEmpty =
        overview(view(rows = rows).copy(openSessionInputRef = handle))

    // ------------------------------------------------- opening one session = the filter

    @Test
    fun openingOneSessionFiltersTheListAndDropsThePreviousScopesView() {
        val state =
            overview(
                view(
                    rows = listOf(row("candidate-a", "session-a"), row("candidate-b", "session-b")),
                ),
            )

        val opened =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(state, P503UiEvent.OpenImportSession("session-a")))
        val view = assertNotNull(opened.importReview)
        assertEquals("session-a", view.openSessionInputRef)
        assertEquals(emptyList(), view.rows, "the previous scope's rows must not survive the switch")
        assertNull(view.nextAfterCandidateId)
        assertEquals(emptySet(), view.selectedCandidateIds)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals(listOf("candidate-a"), landed.importReview?.rows?.map { it.candidateId.value })
    }

    @Test
    fun aPageReadUnderAnotherScopeIsAbsorbed() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))

        val otherSession =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, otherSession, "another session's page must not repopulate a filtered list")

        val wholeLedger =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    scope = ImportReviewScope.All,
                ),
            )
        assertSame(filtered, wholeLedger, "the ledger-wide page must not repopulate a filtered list")

        val lateAppend =
            reducer.reduce(
                filtered,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-b", "session-b")),
                        nextAfterCandidateId = "candidate-b",
                    ),
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, lateAppend, "a continuation page of another scope must not be appended")
    }

    @Test
    fun onlyTheExplicitBackToAllLeavesTheFilter() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))
        // A successful landing for the SAME scope keeps the filter.
        val sameScope =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a2", "session-a"))),
                        nextAfterCandidateId = "candidate-a2",
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals("session-a", sameScope.importReview?.openSessionInputRef)

        val back =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(sameScope, P503UiEvent.ReturnToAllImportSessions))
        val view = assertNotNull(back.importReview)
        assertNull(view.openSessionInputRef, "切回全部 is the one explicit exit")
        assertEquals(emptyList(), view.rows)
        assertNull(view.nextAfterCandidateId)

        val ledgerWide =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    back,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"), row("candidate-b", "session-b"))),
                        scope = ImportReviewScope.All,
                    ),
                ),
            )
        assertEquals(2, ledgerWide.importReview?.rows?.size)
    }

    @Test
    fun twoSessionsNeverMixRowsAcrossSwitchAndLatePage() {
        val openedA =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(view(rows = emptyList())),
                    P503UiEvent.OpenImportSession("session-a"),
                ),
            )
        val landedA =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedA,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        scope = scopeA,
                    ),
                ),
            )
        val openedB = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(landedA, P503UiEvent.OpenImportSession("session-b")))
        val landedB =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedB,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                        scope = ImportReviewScope.Session("session-b"),
                    ),
                ),
            )
        assertEquals(listOf("candidate-b"), landedB.importReview?.rows?.map { it.candidateId.value })

        // The append that was still in flight for session A arrives now: absorbed.
        val lateAppend =
            reducer.reduce(
                landedB,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-a2", "session-a")),
                        nextAfterCandidateId = null,
                    ),
                    scope = scopeA,
                ),
            )
        assertSame(landedB, lateAppend)
        assertEquals(listOf("candidate-b"), landedB.importReview?.rows?.map { it.candidateId.value })

        // A genuine continuation for session B appends.
        val appendB =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    landedB,
                    P503UiEvent.AppendImportReviewPage(
                        com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                            rows = listOf(row("candidate-b2", "session-b")),
                            nextAfterCandidateId = null,
                        ),
                        scope = ImportReviewScope.Session("session-b"),
                    ),
                ),
            )
        assertEquals(
            listOf("candidate-b", "candidate-b2"),
            appendB.importReview?.rows?.map { it.candidateId.value },
        )
    }

    /**
     * The A→B→A race the scope VALUE cannot see: re-entering the same session makes the abandoned
     * visit's scope compare equal again. The epoch is what separates the two visits, so the first
     * visit's late page — and its late next page, whose cursor would otherwise move the new visit's
     * resume point — land nowhere.
     */
    @Test
    fun aPageFromAnEarlierVisitToTheSameSessionIsAbsorbed() {
        val openedFirst =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSession("session-a")),
            )
        val firstEpoch = assertNotNull(openedFirst.importReview).sessionScopeEpoch
        val landedFirst =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedFirst,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "candidate-a",
                        scope = scopeA,
                        scopeEpoch = firstEpoch,
                    ),
                ),
            )
        assertEquals("candidate-a", landedFirst.importReview?.nextAfterCandidateId)

        val openedB = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(landedFirst, P503UiEvent.OpenImportSession("session-b")))
        val openedAgain =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(openedB, P503UiEvent.OpenImportSession("session-a")))
        val secondEpoch = assertNotNull(openedAgain.importReview).sessionScopeEpoch
        assertTrue(secondEpoch > firstEpoch, "every scope entry advances the epoch: $firstEpoch -> $secondEpoch")

        val newVisit =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedAgain,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "fresh-cursor",
                        scope = scopeA,
                        scopeEpoch = secondEpoch,
                    ),
                ),
            )

        // The abandoned visit's first page (same scope, older epoch) is absorbed.
        val stalePage =
            reducer.reduce(
                newVisit,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-stale", "session-a"))),
                    nextAfterCandidateId = "stale-cursor",
                    scope = scopeA,
                    scopeEpoch = firstEpoch,
                ),
            )
        assertSame(newVisit, stalePage)

        // …and so is its late NEXT page, so the new visit keeps its own rows and resume point.
        val staleAppend =
            reducer.reduce(
                newVisit,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-stale", "session-a")),
                        nextAfterCandidateId = "stale-cursor",
                    ),
                    scope = scopeA,
                    scopeEpoch = firstEpoch,
                ),
            )
        assertSame(newVisit, staleAppend)
        assertEquals(listOf("candidate-a"), newVisit.importReview?.rows?.map { it.candidateId.value })
        assertEquals("fresh-cursor", newVisit.importReview?.nextAfterCandidateId)
    }

    @Test
    fun thePostConfirmWindowRefreshOfAnotherScopeIsAbsorbed() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))
        val lateRefresh =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    nextAfterCandidateId = "candidate-b",
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, lateRefresh)

        val ownedRefresh =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "candidate-a",
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals("candidate-a", ownedRefresh.importReview?.nextAfterCandidateId)
    }

    // ------------------------------------------------- reopened session: authority, no grant

    @Test
    fun reopeningAConfirmedSessionReportsAuthorityAndPreChecksNothing() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed"),
                        item(1),
                    ),
            )
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))

        val openedManagement =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.OpenImportSessionManagement,
                ),
            )
        val detailRound = assertNotNull(openedManagement.importReview?.sessionManagement).detailRequestId
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedManagement,
                    P503UiEvent.OpenImportSession("session-a"),
                ),
            )
        val round = assertNotNull(withHandle.importReview?.sessionManagement).detailRequestId
        assertTrue(round >= detailRound)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(
                        requestId = round,
                        inputRef = "session-a",
                        load = ImportSessionDetailLoad.Found(ImportSessionDetail.Recorded(recovery)),
                    ),
                ),
            )
        val management = assertNotNull(landed.importReview?.sessionManagement)
        assertEquals(ImportSessionDetail.Recorded(recovery), management.openedDetail)

        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertTrue(lines.any { it.contains("已入账 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("待明确授权 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("重开不会自动入账") }, lines.toString())
        assertEquals(1, recovery.confirmedCount)
        assertEquals(1, recovery.awaitingAuthorizationCount)

        // The reopen authorised nothing: no row arrives pre-checked and no selection was seeded.
        assertEquals(emptySet(), landed.importReview?.selectedCandidateIds)
        assertNull(landed.importReview?.seedingSessionInputRef)
    }

    @Test
    fun aRowThatNeverBecameAPostingIsNeitherRecordedNorAwaitingAuthorization() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0),
                        item(1, disposition = ImportSessionItemDisposition.PARSER_REJECTED, selected = false),
                        item(2, disposition = ImportSessionItemDisposition.INTAKE_FAILED, selected = false),
                        item(3, disposition = ImportSessionItemDisposition.SKIPPED_NO_FUNDS, selected = false),
                    ),
            )
        assertEquals(0, recovery.confirmedCount)
        assertEquals(1, recovery.awaitingAuthorizationCount)
        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertTrue(lines.any { it.contains("已入账 0 条") }, lines.toString())
        assertTrue(lines.any { it.contains("待明确授权 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("不会入账 3 条") }, lines.toString())
    }

    @Test
    fun aHeaderLessSessionViewClaimsNoTotalAndNeverLooksComplete() {
        val aggregated =
            ImportSessionDetail.Aggregated(
                inputRef = "session-legacy",
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed"),
                    ),
                unprovenRows = listOf(ImportSessionUnprovenRow(recordOrdinal = 1, sourceId = "source-1")),
            )
        val lines = importSessionDetailLines(aggregated)
        assertTrue(lines.any { it.contains("无会话表头") }, lines.toString())
        assertTrue(lines.any { it.contains("解析物理行总数未知") }, lines.toString())
        assertTrue(lines.any { it.contains("不声称完整") }, lines.toString())
        assertTrue(lines.any { it.contains("无法证明 1 条") }, lines.toString())
        assertFalse(lines.any { it.contains("全部物理行已知或可证明") }, lines.toString())

        val headerlessItem = listItem("session-legacy", headerBacked = false)
        val itemLines = importSessionListItemLines(headerlessItem)
        assertTrue(itemLines.any { it.contains("无会话表头") }, itemLines.toString())
        assertTrue(itemLines.any { it.contains("仅显示已提交来源行 2 条") }, itemLines.toString())
        assertFalse(itemLines.any { it.contains("创建于") }, itemLines.toString())
    }

    // ------------------------------------------------------------- management list paging

    @Test
    fun managementPagingUsesItsRoundTokenAndNeverAppendsALatePage() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val requestId = assertNotNull(opened.importReview?.sessionManagement).requestId

        // A page from an earlier round (the panel was opened twice) is a late page: absorbed.
        val staleRound =
            reducer.reduce(
                opened,
                P503UiEvent.ImportSessionsLanded(requestId = requestId - 1L, load = pageLoad("session-a"), append = false),
            )
        assertSame(opened, staleRound)

        val firstPage =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportSessionsLanded(requestId = requestId, load = pageLoad("session-a", next = "session-a"), append = false),
                ),
            )
        assertEquals(listOf("session-a"), assertNotNull(firstPage.importReview?.sessionManagement).sessions.map { it.inputRef })

        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    firstPage,
                    P503UiEvent.ImportSessionsLanded(
                        requestId = requestId,
                        load = pageLoad("session-a", "session-b", next = null),
                        append = true,
                    ),
                ),
            )
        val afterAppend = assertNotNull(appended.importReview?.sessionManagement)
        assertEquals(listOf("session-a", "session-b"), afterAppend.sessions.map { it.inputRef })
        assertNull(afterAppend.nextAfterInputRef, "a short page is the end of the list")
    }

    @Test
    fun aFailedManagementReadKeepsItsRowsAndOffersAVisibleRetry() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val requestId = assertNotNull(opened.importReview?.sessionManagement).requestId
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportSessionsLanded(requestId, pageLoad("session-a", next = "session-a"), append = false),
                ),
            )

        val failed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    landed,
                    P503UiEvent.ImportSessionsLanded(requestId, ImportSessionPageLoad.Unavailable, append = true),
                ),
            )
        val management = assertNotNull(failed.importReview?.sessionManagement)
        assertEquals(listOf("session-a"), management.sessions.map { it.inputRef })
        assertEquals("session-a", management.nextAfterInputRef)
        assertEquals(ImportSessionManagementNotice.ListReadFailed, management.notice)
        val retryCopy = importSessionManagementNoticeText(ImportSessionManagementNotice.ListReadFailed)
        assertTrue(retryCopy.contains("请重试"), retryCopy)

        // 刷新会话 starts a new round and keeps the rows already read (读失败不篡改).
        val refreshed =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(failed, P503UiEvent.RefreshImportSessions))
        val refreshedManagement = assertNotNull(refreshed.importReview?.sessionManagement)
        assertEquals(requestId + 1L, refreshedManagement.requestId)
        assertEquals(listOf("session-a"), refreshedManagement.sessions.map { it.inputRef })
        assertNull(refreshedManagement.notice)
    }

    @Test
    fun aDetailLandingIsMatchedOnItsRoundAndItsHandle() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(opened, P503UiEvent.OpenImportSession("session-a")))
        val management = assertNotNull(withHandle.importReview?.sessionManagement)
        val round = management.detailRequestId
        val recorded = ImportSessionDetail.Recorded(recovery(items = listOf(item(0))))

        val otherHandle =
            reducer.reduce(
                withHandle,
                P503UiEvent.ImportSessionDetailLanded(round, "session-b", ImportSessionDetailLoad.Found(recorded)),
            )
        assertSame(withHandle, otherHandle, "counts read for another handle must never be shown as this one's")

        val staleRound =
            reducer.reduce(
                withHandle,
                P503UiEvent.ImportSessionDetailLanded(round - 1L, "session-a", ImportSessionDetailLoad.Found(recorded)),
            )
        assertSame(withHandle, staleRound)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(round, "session-a", ImportSessionDetailLoad.Found(recorded)),
                ),
            )
        assertEquals(recorded, assertNotNull(landed.importReview?.sessionManagement).openedDetail)

        val absent =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(round, "session-a", ImportSessionDetailLoad.Absent),
                ),
            )
        val absentManagement = assertNotNull(absent.importReview?.sessionManagement)
        assertEquals(ImportSessionManagementNotice.NotFound, absentManagement.notice)
        assertNull(absentManagement.openedDetail, "an absent handle is 未找到, never an empty session")
    }

    @Test
    fun closingThePanelKeepsTheSessionFilter() {
        val filtered =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(view(rows = listOf(row("candidate-a", "session-a")))),
                    P503UiEvent.OpenImportSessionManagement,
                ),
            )
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(filtered, P503UiEvent.OpenImportSession("session-a")))
        val closed =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(withHandle, P503UiEvent.CloseImportSessionManagement))
        assertNull(closed.importReview?.sessionManagement)
        assertEquals("session-a", closed.importReview?.openSessionInputRef, "closing the list is not leaving the filter")
    }

    @Test
    fun everyManagementEventIsAbsorbedOnASurfaceThatIsNotTheImportList() {
        val ready = P503AppState.Ready()
        val events =
            listOf(
                P503UiEvent.OpenImportSessionManagement,
                P503UiEvent.CloseImportSessionManagement,
                P503UiEvent.RefreshImportSessions,
                P503UiEvent.ImportSessionsLanded(1L, pageLoad("session-a"), append = false),
                P503UiEvent.OpenImportSession("session-a"),
                P503UiEvent.ReturnToAllImportSessions,
                P503UiEvent.ImportSessionDetailLanded(1L, "session-a", ImportSessionDetailLoad.Absent),
            )
        events.forEach { event -> assertSame(ready, reducer.reduce(ready, event), "absorbed: $event") }
    }

    private companion object {
        private val scopeA = ImportReviewScope.Session("session-a")
    }
}
