package com.unifiedledger.ui

import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewRow
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFormatUnavailableReason
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P7-04.C pure presentation tests (D-146; spec sections 3.3.1/3.1.1/4.5.3/4.6, P704SPEC-12).
 *
 * Pins the six-class classification matrix with the incomplete-first RED LINE (a NO_FUNDS
 * candidate's folded DEFERRED duplicate status must never read as 疑似重复待审核), the D03 batch
 * group boundary (同次选择句柄 + EXACT_BUSINESS_TUPLE + DEFERRED 入组；异次选择/异 kind/非 DEFERRED
 * 出组), the honest format matrix (every format appears with its declared availability; all
 * four are available on both platforms since the A-04.2 flip), the session summary/failure
 * copy, and the decision form face + validation (mixed 确认时间必填， E13).
 */
class P503ImportReviewPresentationTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun row(
        candidateStatus: String,
        duplicateStatus: ImportDuplicateStatus? = null,
        candidateKind: String = "ordinary_flow",
        fundingState: ImportFundingState = ImportFundingState.SETTLED,
        completeness: ImportCompleteness = ImportCompleteness.VALID_COMPLETE,
        paymentProfileVariant: String? = null,
        candidateId: String = "candidate-1",
        sourceInputRef: String = "pick-handle-1",
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = candidateKind,
            sourceInputRef = sourceInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "expense",
            statusToken = "trade_success",
            fundingState = fundingState,
            completeness = completeness,
            contentHash = "sha256:fixed-content-hash",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = paymentProfileVariant,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private fun reviewRow(
        duplicateId: String,
        kind: String = "EXACT_BUSINESS_TUPLE",
        latestStatus: ImportDuplicateStatus = ImportDuplicateStatus.DEFERRED,
    ): ImportDuplicateReviewRow =
        ImportDuplicateReviewRow(
            duplicateCandidateId = ImportDuplicateCandidateId(duplicateId),
            kind = kind,
            comparisonFingerprint = "sha256:fixed-fingerprint",
            comparisonSnapshot = "{\"amount_minor\":3580,\"occurred_at\":\"2026-03-15T02:00:00Z\"}",
            latestStatus = latestStatus,
            reviewDecision = null,
            reviewReasonToken = null,
            reviewedAt = null,
            possibleExistingSource = null,
        )

    // ---- classification matrix: six classes, one vector each (spec section 3.3.1) ----

    @Test
    fun pendingCandidateWithoutUnreviewedDuplicatesIsTheUserDecisionClass() {
        assertEquals(ImportCandidateClass.PENDING_USER_DECISION, classifyImportCandidate(row("pending_confirmation", duplicateStatus = null)))
    }

    @Test
    fun pendingCandidateWithADeferredDuplicateIsSuspectedDuplicatePendingReview() {
        assertEquals(
            ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW,
            classifyImportCandidate(row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.DEFERRED)),
        )
    }

    @Test
    fun pendingCandidateWithAConfirmedDuplicateIsBlocked() {
        assertEquals(
            ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED,
            classifyImportCandidate(row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE)),
        )
    }

    @Test
    fun pendingCandidateWithARetainedSimilarVerdictIsRetainable() {
        assertEquals(
            ImportCandidateClass.RETAINABLE_SIMILAR,
            classifyImportCandidate(row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT)),
        )
        assertEquals(
            ImportCandidateClass.RETAINABLE_SIMILAR,
            classifyImportCandidate(row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.DISMISSED_LOOKALIKE)),
        )
    }

    @Test
    fun incompleteCandidateIsTheIncompleteSourceFactsClassRegardlessOfItsFoldedDuplicateStatus() {
        assertEquals(ImportCandidateClass.INCOMPLETE_SOURCE_FACTS, classifyImportCandidate(row("incomplete")))
    }

    @Test
    fun confirmedAndRejectedCandidatesAreTheResolvedHistoryClass() {
        assertEquals(ImportCandidateClass.RESOLVED, classifyImportCandidate(row("confirmed")))
        assertEquals(ImportCandidateClass.RESOLVED, classifyImportCandidate(row("rejected")))
    }

    /**
     * RED LINE（评审裁决）: a NO_FUNDS candidate carries a folded DEFERRED duplicate status (from
     * its CLOSED_OR_FAILED_NO_FUNDS group) — the incomplete-first rule must classify it 来源事实
     * 不完整, never 疑似重复待审核.
     */
    @Test
    fun noFundsCandidateWithAFoldedDeferredDuplicateIsIncompleteNotSuspectedDuplicate() {
        val noFundsCandidate =
            row(
                candidateStatus = "incomplete",
                duplicateStatus = ImportDuplicateStatus.DEFERRED,
                fundingState = ImportFundingState.NO_FUNDS,
                completeness = ImportCompleteness.VALID_INCOMPLETE,
            )
        val classified = classifyImportCandidate(noFundsCandidate)
        assertEquals(ImportCandidateClass.INCOMPLETE_SOURCE_FACTS, classified)
        assertFalse(classified.selectable)
        // R-Q10-3: the explanation names the missing source fact (NO_FUNDS), never a generic error.
        assertTrue(importIncompleteSourceFactsExplanation(noFundsCandidate).contains("NO_FUNDS"))
    }

    @Test
    fun selectableGateAllowsOnlyTheTwoUserDecidableClasses() {
        assertTrue(ImportCandidateClass.PENDING_USER_DECISION.selectable)
        assertTrue(ImportCandidateClass.RETAINABLE_SIMILAR.selectable)
        // 先审后勾 (R-Q10-1) + core block (D-104/D-105) + incomplete (R-Q10-3) + history.
        assertFalse(ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW.selectable)
        assertFalse(ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED.selectable)
        assertFalse(ImportCandidateClass.INCOMPLETE_SOURCE_FACTS.selectable)
        assertFalse(ImportCandidateClass.RESOLVED.selectable)
    }

    @Test
    fun aFoldedCoreRejectedVerdictStaysTheUserDecisionClassAndNeverBlocks() {
        // REJECTED 保留 core 值域、UI 不可达 (P704SPEC-09); nothing unreviewed remains and the
        // core blocks confirmation on CONFIRMED_DUPLICATE only.
        assertEquals(
            ImportCandidateClass.PENDING_USER_DECISION,
            classifyImportCandidate(row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.REJECTED)),
        )
    }

    @Test
    fun unknownCandidateStatusTokenFailsLoud() {
        assertFailsWith<IllegalStateException> { classifyImportCandidate(row("unknown_status")) }
    }

    @Test
    fun listGroupsFollowTheFrozenDisplayOrderByClass() {
        val rows =
            listOf(
                row("confirmed", candidateId = "a"),
                row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.DEFERRED, candidateId = "b"),
                row("pending_confirmation", candidateId = "c"),
                row("incomplete", candidateId = "d"),
            )
        val groups = importCandidateClassGroups(rows)
        assertEquals(
            listOf(
                ImportCandidateClass.PENDING_USER_DECISION,
                ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW,
                ImportCandidateClass.INCOMPLETE_SOURCE_FACTS,
                ImportCandidateClass.RESOLVED,
            ),
            groups.map { it.classToken },
        )
        assertEquals(listOf("c"), groups[0].rows.map { it.candidateId.value })
        assertEquals(listOf("b"), groups[1].rows.map { it.candidateId.value })
    }

    @Test
    fun incompleteExplanationsNameTheMissingSourceFacts() {
        assertTrue(
            importIncompleteSourceFactsExplanation(
                row("incomplete", fundingState = ImportFundingState.NO_FUNDS, completeness = ImportCompleteness.VALID_INCOMPLETE),
            ).contains("已关闭或失败"),
        )
        assertTrue(
            importIncompleteSourceFactsExplanation(row("incomplete", candidateKind = "transfer_flow_missing_leg")).contains("缺少对方腿"),
        )
        assertTrue(
            importIncompleteSourceFactsExplanation(row("incomplete", fundingState = ImportFundingState.UNRESOLVED)).contains("状态未解"),
        )
        assertTrue(importIncompleteSourceFactsExplanation(row("incomplete")).contains("来源事实不完整"))
    }

    // ---- D03 group boundary (P704SPEC-12; spec section 3.3.1) ----

    @Test
    fun sameSessionHandleExactBusinessTupleDeferredJoinsTheGroup() {
        assertTrue(
            isImportDuplicateBatchGroupMember(
                sessionInputRef = "pick-handle-1",
                subjectInputRef = "pick-handle-1",
                reviewRow = reviewRow("dup-1"),
            ),
        )
    }

    @Test
    fun differentPickSessionHandleIsOutOfTheGroup() {
        assertFalse(
            isImportDuplicateBatchGroupMember(
                sessionInputRef = "pick-handle-1",
                subjectInputRef = "pick-handle-2",
                reviewRow = reviewRow("dup-1"),
            ),
        )
    }

    @Test
    fun closedOrFailedNoFundsKindIsOutOfTheGroup() {
        assertFalse(
            isImportDuplicateBatchGroupMember(
                sessionInputRef = "pick-handle-1",
                subjectInputRef = "pick-handle-1",
                reviewRow = reviewRow("dup-1", kind = "CLOSED_OR_FAILED_NO_FUNDS"),
            ),
        )
    }

    @Test
    fun nonDeferredLatestStatusIsOutOfTheGroup() {
        ImportDuplicateStatus.entries
            .filterNot { it == ImportDuplicateStatus.DEFERRED }
            .forEach { status ->
                assertFalse(
                    isImportDuplicateBatchGroupMember(
                        sessionInputRef = "pick-handle-1",
                        subjectInputRef = "pick-handle-1",
                        reviewRow = reviewRow("dup-1", latestStatus = status),
                    ),
                )
            }
    }

    @Test
    fun rowLevelGroupCoversOnlyTheCurrentSessionSuspectedDuplicates() {
        val rows =
            listOf(
                row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.DEFERRED, candidateId = "in-session", sourceInputRef = "pick-handle-1"),
                row("pending_confirmation", duplicateStatus = ImportDuplicateStatus.DEFERRED, candidateId = "other-session", sourceInputRef = "pick-handle-2"),
                row("pending_confirmation", candidateId = "no-duplicate", sourceInputRef = "pick-handle-1"),
                row("incomplete", duplicateStatus = ImportDuplicateStatus.DEFERRED, candidateId = "incomplete-nofunds", sourceInputRef = "pick-handle-1", fundingState = ImportFundingState.NO_FUNDS, completeness = ImportCompleteness.VALID_INCOMPLETE),
            )
        val group = importDuplicateGroupRows(rows, "pick-handle-1")
        assertEquals(listOf("in-session"), group.map { it.candidateId.value })
    }

    @Test
    fun detailReviewTargetIsTheFirstExactBusinessTupleDeferredRow() {
        val reviews =
            ImportDuplicateReviewsResult.Reviews(
                listOf(
                    reviewRow("dup-reviewed", latestStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT),
                    reviewRow("dup-pending"),
                    reviewRow("dup-nofunds", kind = "CLOSED_OR_FAILED_NO_FUNDS"),
                    reviewRow("dup-pending-2"),
                ),
            )
        assertEquals("dup-pending", importDuplicateReviewTarget(reviews)?.duplicateCandidateId?.value)
        assertNull(importDuplicateReviewTarget(ImportDuplicateReviewsResult.NoDuplicates))
        assertNull(importDuplicateReviewTarget(ImportDuplicateReviewsResult.Reviews(emptyList())))
    }

    // ---- group enumeration (P704C-SPEC-05: pure, typed-abort, never a silent partial group) ----

    @Test
    fun groupEnumerationCollectsGroupMembersInRowOrder() {
        val rows =
            listOf(
                row("pending_confirmation", candidateId = "candidate-a", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-1"),
                row("pending_confirmation", candidateId = "candidate-b", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-1"),
                row("pending_confirmation", candidateId = "candidate-other-session", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-2"),
            )
        val byId =
            mapOf(
                "candidate-a" to ImportDuplicateReviewsResult.Reviews(listOf(reviewRow("dup-a-1"), reviewRow("dup-a-2", kind = "CLOSED_OR_FAILED_NO_FUNDS"))),
                "candidate-b" to ImportDuplicateReviewsResult.Reviews(listOf(reviewRow("dup-b-1", latestStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT), reviewRow("dup-b-2"))),
            )
        val enumeration =
            enumerateImportDuplicateGroupItems("pick-handle-1", rows) { candidateId ->
                byId[candidateId.value] ?: ImportDuplicateReviewsResult.Absent
            }
        val ready = assertIs<ImportDuplicateGroupEnumeration.Ready>(enumeration)
        // Only the P704SPEC-12 boundary members: the non-DEFERRED and non-EXACT rows are filtered
        // out per candidate, and the other session's candidate never loads.
        assertEquals(listOf("dup-a-1", "dup-b-2"), ready.items.map { it.duplicateCandidateId.value })
        assertEquals("candidate-a", ready.items[0].candidateId.value)
        assertEquals("sha256:fixed-fingerprint", ready.items[0].expectedComparisonFingerprint)
    }

    @Test
    fun groupEnumerationAbortsTypedOnAnyUnavailableRead() {
        val rows =
            listOf(
                row("pending_confirmation", candidateId = "candidate-a", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-1"),
                row("pending_confirmation", candidateId = "candidate-b", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-1"),
            )
        val byId =
            mapOf(
                "candidate-a" to ImportDuplicateReviewsResult.Reviews(listOf(reviewRow("dup-a-1"))),
                "candidate-b" to ImportDuplicateReviewsResult.Unavailable,
            )
        val enumeration =
            enumerateImportDuplicateGroupItems("pick-handle-1", rows) { candidateId ->
                byId[candidateId.value] ?: ImportDuplicateReviewsResult.Absent
            }
        // The FIRST typed read failure aborts wholesale even though candidate-a already yielded a
        // member — never a silently partial group (the host surfaces the typed banner instead).
        assertIs<ImportDuplicateGroupEnumeration.ReadFailed>(enumeration)
    }

    @Test
    fun groupEnumerationIgnoresNoDuplicatesAndAbsentWithoutFailing() {
        val rows = listOf(row("pending_confirmation", candidateId = "candidate-a", duplicateStatus = ImportDuplicateStatus.DEFERRED, sourceInputRef = "pick-handle-1"))
        val enumeration =
            enumerateImportDuplicateGroupItems("pick-handle-1", rows) { candidateId ->
                when (candidateId.value) {
                    "candidate-a" -> ImportDuplicateReviewsResult.NoDuplicates
                    else -> ImportDuplicateReviewsResult.Absent
                }
            }
        val ready = assertIs<ImportDuplicateGroupEnumeration.Ready>(enumeration)
        assertEquals(emptyList(), ready.items)
    }

    // ---- Option A flattened disposition-card copy (header/footer/item presentation functions) ----

    @Test
    fun theGroupDispositionCardHeaderAndFooterExposeInputRefAndItemCount() {
        // The header copy pins the open card's title + the per-item manual-review disclosure with
        // the exact item count; the footer copy pins the confirm/close affordance row.
        assertEquals(
            "整组标记为重复（逐条核对）",
            groupDispositionCardHeaderTitle(),
        )
        assertEquals(
            "将逐条提交人工审核判定为重复，每条独立生效；某一条失败不影响其余各条。共 7 条。",
            groupDispositionCardHeaderDisclosure(itemCount = 7),
        )
        assertEquals("本次会话：pick-handle-1", groupDispositionCardHeaderSessionText(inputRef = "pick-handle-1"))
        assertEquals("确认整组标记", groupDispositionCardFooterConfirmText())
        assertEquals("关闭", groupDispositionCardFooterCloseText())
        // D-332 (approved v2, Q3): the in-flight hint lives ONLY in contentDescription — the
        // visible confirm copy above stays frozen verbatim, and the enabled state carries no
        // description (the round-end a11y face is the pre-D-332 one).
        assertEquals("轮次整理中，完成后可确认", groupDispositionCardFooterInFlightDescription())
    }

    @Test
    fun theGroupDispositionItemCarriesStateSnapshotAndOutcome() {
        val pending =
            ImportDuplicateGroupItemState(
                item =
                    ImportDuplicateGroupDispositionItem(
                        candidateId = ImportCandidateId("candidate-dup-1"),
                        duplicateCandidateId = ImportDuplicateCandidateId("dup-1"),
                        comparisonSnapshot = "{\"amount_minor\":3580}",
                        expectedComparisonFingerprint = "sha256:fixed-fingerprint",
                    ),
            )
        // 待处置 / 已标记 / 失败: the per-item copy mirrors the pre-lazy card's outcome lines.
        assertEquals("候选 candidate-dup-1", groupDispositionItemCandidateText(pending))
        // A-VIS R1: the 整组确认页 defaults to expanded — the frozen 执行前逐条列出 duty lives on
        // this surface, so the confirm action is never one tap away from an unexpanded payload.
        // The candidate/outcome lines above and below are unaffected by the disclosure state.
        assertEquals("比较信息：{\"amount_minor\":3580}", groupDispositionItemComparisonText(pending))
        assertEquals(
            "比较信息（已折叠）：原文 21 个字符，展开后原样显示。",
            groupDispositionItemComparisonText(pending, expanded = false),
        )
        assertEquals("待处置", groupDispositionItemOutcomeText(pending))
        val reviewed = pending.copy(outcome = ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        assertEquals("已标记：CONFIRMED_DUPLICATE", groupDispositionItemOutcomeText(reviewed))
        val rejected = pending.copy(outcome = ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_NOT_PENDING"))
        assertEquals("失败（SPINE_DUPLICATE_NOT_PENDING）", groupDispositionItemOutcomeText(rejected))
    }

    // ---- A-VIS: narrow-screen comparison disclosure (J1–J4) ----

    private fun comparisonItem(
        duplicateCandidateId: String,
        snapshot: String,
    ): ImportDuplicateGroupItemState =
        ImportDuplicateGroupItemState(
            item =
                ImportDuplicateGroupDispositionItem(
                    candidateId = ImportCandidateId("candidate-$duplicateCandidateId"),
                    duplicateCandidateId = ImportDuplicateCandidateId(duplicateCandidateId),
                    comparisonSnapshot = snapshot,
                    expectedComparisonFingerprint = "sha256:fixed-fingerprint",
                ),
        )

    @Test
    fun collapsedComparisonSummaryDisclosesTheExactHiddenSizeAndNeverLeaksTheRawPayload() {
        // J2: the collapsed state must say exactly what it hides (character count), never a bare
        // ellipsis, and must not render the raw JSON whose tokens break mid-word on 309dp. On the
        // 整组确认页 collapse is opt-in (R1), so the state is asserted with the explicit flag.
        val snapshot = "{\"possible_existing_source_id\":\"source-1\",\"subject_source_id\":\"source-2\",\"tuple\":{\"amount_minor\":3580,\"currency_code\":\"CNY\"}}"
        val collapsed = groupDispositionItemComparisonText(comparisonItem("dup-1", snapshot), expanded = false)
        assertEquals("比较信息（已折叠）：原文 ${snapshot.length} 个字符，展开后原样显示。", collapsed)
        assertFalse(collapsed.contains(snapshot))
        assertTrue(collapsed.contains("${snapshot.length} 个字符"))
    }

    @Test
    fun groupCardComparisonDefaultsToExpandedWhileTheDetailFaceDefaultsToCollapsed() {
        // R1: the two surfaces have DIFFERENT defaults by design, and this test covers the PRODUCTION
        // wiring rather than a mere parameter default: both composables initialize their remember
        // state from the named initial functions below. The frozen 执行前逐条列出 duty binds the
        // 整组确认页 only, so that card renders the persisted snapshot verbatim by default; the
        // candidate-detail face is a user-opened inspection surface with no such enumeration duty
        // and starts folded through initialDetailExpandedRows() (its per-row flag starts false).
        val snapshot = "{\"amount_minor\":3580}"
        val item = comparisonItem("dup-1", snapshot)
        assertEquals("比较信息：$snapshot", groupDispositionItemComparisonText(item))
        assertEquals("比较信息：$snapshot", importComparisonSnapshotText(snapshot))
        assertEquals("比较信息（已折叠）：原文 21 个字符，展开后原样显示。", importComparisonSnapshotText(snapshot, expanded = false))

        // The production initial card state is fully expanded — including ids the card never saw.
        val initialCardState = initialGroupComparisonExpansion()
        assertTrue(initialCardState.isExpanded(ImportDuplicateCandidateId("dup-1")))
        assertTrue(initialCardState.isExpanded(ImportDuplicateCandidateId("dup-unseen")))
        val cardIds = listOf(ImportDuplicateCandidateId("dup-1"), ImportDuplicateCandidateId("dup-2"))
        assertFalse(initialCardState.allCollapsed(cardIds))
        // ... and the header's INITIAL text is therefore 收起全部比较信息 (the switch is the
        // user's own density reduction), never 展开全部.
        assertEquals("收起全部比较信息", groupDispositionComparisonBatchToggleText(initialCardState.allCollapsed(cardIds)))

        // The production initial detail state expands nothing: the derived per-row flag is false.
        val initialDetailRows = initialDetailExpandedRows()
        assertTrue(initialDetailRows.isEmpty())
        val detailRow = ImportDuplicateCandidateId("dup-1")
        assertFalse(detailRow in initialDetailRows, "the detail face starts collapsed")
        assertEquals(
            "比较信息（已折叠）：原文 ${snapshot.length} 个字符，展开后原样显示。",
            importComparisonSnapshotText(snapshot, detailRow in initialDetailRows),
        )
    }

    @Test
    fun expandedComparisonRendersThePersistedSnapshotVerbatimWithNoNormalization() {
        // J2: no key dropping, no re-ordering, no truncation — expanded text is the prefix plus
        // the persisted string byte-for-byte (the exact frozen P4-07 projection).
        val snapshot = "{ \"b\" : 1,  \"a\":{\"z\":null}, \"tuple\":[] }"
        val expanded = groupDispositionItemComparisonText(comparisonItem("dup-1", snapshot), expanded = true)
        assertEquals("比较信息：$snapshot", expanded)
        assertEquals("比较信息：".length + snapshot.length, expanded.length)
        assertTrue(expanded.endsWith(snapshot))
        // The 整组确认页 item and the candidate-detail row share the same disclosure rule, so the
        // verbatim/normalization contract cannot drift between the two rendering surfaces.
        assertEquals(importComparisonSnapshotText(snapshot, expanded = true), expanded)
    }

    @Test
    fun everyDisclosureStateStillCarriesTheCandidateAndOutcomeLines() {
        // J3: the disclosure only affects the comparison payload; candidate identity and the
        // 待处置/已标记/失败 result never disappear and never depend on the expansion flag.
        val pending = comparisonItem("dup-1", "{\"amount_minor\":3580}")
        assertEquals("候选 candidate-dup-1", groupDispositionItemCandidateText(pending))
        assertEquals("待处置", groupDispositionItemOutcomeText(pending))
        val failed = pending.copy(outcome = ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_NOT_PENDING"))
        assertEquals("失败（SPINE_DUPLICATE_NOT_PENDING）", groupDispositionItemOutcomeText(failed))
    }

    @Test
    fun perItemExpansionTogglesOnlyTheTargetedComparison() {
        val first = ImportDuplicateCandidateId("dup-1")
        val second = ImportDuplicateCandidateId("dup-2")
        val initial = initialGroupComparisonExpansion()
        // R1: the card starts fully expanded.
        assertTrue(initial.isExpanded(first))
        assertTrue(initial.isExpanded(second))

        val afterFirst = initial.toggle(first)
        assertFalse(afterFirst.isExpanded(first))
        assertTrue(afterFirst.isExpanded(second))
        assertTrue(initial.isExpanded(first), "toggle returns a new value, never mutates the old state")

        val afterSecond = afterFirst.toggle(second)
        assertFalse(afterSecond.isExpanded(first) || afterSecond.isExpanded(second))
        assertTrue(afterSecond.toggle(first).isExpanded(first))
        assertFalse(afterSecond.toggle(first).isExpanded(second))
    }

    @Test
    fun batchToggleCollapsesEveryComparedItemThenRestoresTheExpandedDefault() {
        // R1: the card-level switch now starts at 收起全部 (the card is expanded by default), and
        // its single action is the user's own density reduction; toggling again restores the
        // default full enumeration (the frozen duty stays one action away, never hidden).
        val ids = listOf(ImportDuplicateCandidateId("dup-1"), ImportDuplicateCandidateId("dup-2"), ImportDuplicateCandidateId("dup-3"))
        val expanded = initialGroupComparisonExpansion()
        assertTrue(ids.all { expanded.isExpanded(it) })
        assertFalse(expanded.allCollapsed(ids))
        // An empty card is never reported as fully collapsed (no phantom switch state).
        assertFalse(expanded.allCollapsed(emptyList()))
        assertEquals("收起全部比较信息", groupDispositionComparisonBatchToggleText(expanded.allCollapsed(ids)))

        val collapsed = expanded.batchToggle(ids)
        assertTrue(collapsed.allCollapsed(ids))
        assertTrue(ids.none { collapsed.isExpanded(it) })
        assertEquals("展开全部比较信息", groupDispositionComparisonBatchToggleText(collapsed.allCollapsed(ids)))

        // A partially collapsed card offers 收起全部, and the toggle then collapses the rest.
        val partial = expanded.toggle(ids[1])
        assertFalse(ids.all { partial.isExpanded(it) })
        assertFalse(partial.allCollapsed(ids))
        assertTrue(partial.batchToggle(ids).allCollapsed(ids))

        val restored = collapsed.batchToggle(ids)
        assertTrue(ids.all { restored.isExpanded(it) })
        // The batch switch is a no-op on an empty card (no phantom collapse state).
        assertEquals(expanded, expanded.batchToggle(emptyList()))
    }

    @Test
    fun disclosureControlsCarryExplicitAccessibilityCopy() {
        // J4: both the per-item and the card-level controls name their action and target, so a
        // screen-reader user can reach the full comparison that is visually collapsed.
        assertEquals("展开比较信息", groupDispositionItemComparisonToggleText(expanded = false))
        assertEquals("收起比较信息", groupDispositionItemComparisonToggleText(expanded = true))
        assertEquals(
            "展开候选 candidate-dup-1 的第 1 条比较信息",
            groupDispositionItemComparisonToggleDescription(expanded = false, candidateId = ImportCandidateId("candidate-dup-1"), itemOrdinal = 1),
        )
        assertEquals(
            "收起候选 candidate-dup-1 的第 1 条比较信息",
            groupDispositionItemComparisonToggleDescription(expanded = true, candidateId = ImportCandidateId("candidate-dup-1"), itemOrdinal = 1),
        )
        // R1: the card defaults to expanded, so the switch's initial action is 收起全部; the
        // description names the action it will perform and the exact item count.
        assertEquals(
            "收起全部比较信息（共 3 条）",
            groupDispositionComparisonBatchToggleDescription(collapsedAll = false, itemCount = 3),
        )
        assertEquals(
            "展开全部比较信息（共 3 条）",
            groupDispositionComparisonBatchToggleDescription(collapsedAll = true, itemCount = 3),
        )
        // The detail page's per-row control names the row ordinal (several duplicate rows can
        // coexist on one candidate, so 该条 alone would be ambiguous for a screen reader).
        assertEquals("展开第 2 条比较信息", importDuplicateReviewComparisonToggleDescription(expanded = false, itemOrdinal = 2))
        assertEquals("收起第 2 条比较信息", importDuplicateReviewComparisonToggleDescription(expanded = true, itemOrdinal = 2))
        assertEquals("展开该条比较信息", importDuplicateReviewComparisonToggleText(expanded = false))
        assertEquals("收起该条比较信息", importDuplicateReviewComparisonToggleText(expanded = true))
    }

    @Test
    fun groupCardRowsEntryAndCollapseCopyCarryTheWholeGroupSemantics() {
        // D-330 (Q1 案 C, the J4 discipline): the 查看全部 entry names the WHOLE-group count it
        // reveals, and the collapse control names the restore-to-default effect. Both labels are
        // pure functions of the counts they describe — never frozen literals.
        assertEquals("查看全部 49800 条", groupCardViewAllRowsText(49_800))
        assertEquals("查看全部 400 条", groupCardViewAllRowsText(400))
        assertEquals("查看全部 1 条", groupCardViewAllRowsText(1))
        assertEquals("查看全部组成员行：整组共 50000 条，逐条列出", groupCardViewAllRowsDescription(50_000))
        assertEquals("收起成员行", groupCardCollapseRowsText())
        // D-331 review P1-2: the restore copy names NO count — the retired D-330 restore-count
        // constant carried a 0-vs-200 ambiguity (the restored default is the zero-member-row
        // shape), so the copy states the effect without a number (frozen-literal copy pin).
        assertEquals("收起组成员行：回到默认打开形态", groupCardCollapseRowsDescription())
        // The initial member-row form is the ZERO-MEMBER-ROW default — the named production
        // decision the composable's remember sources from (Q2 recoupled by D-331: 恒默认零行、
        // 不记忆, the initialGroupComparisonExpansion precedent).
        assertFalse(initialGroupCardRowsExpanded(), "the card starts in the zero-member-row form on every (re)open — never remembered")
    }

    // ---- possibly-existing source facts copy (P704C-SPEC-04; spec section 4.5.4) ----

    @Test
    fun possibleExistingSourceFactsRenderExactly() {
        val text =
            importPossibleExistingSourceText(
                com.unifiedledger.application.ImportDuplicatePossibleExistingSourceFacts(
                    sourceId = com.unifiedledger.application.ImportSourceId("source-existing-1"),
                    amountMinor = 3_580L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    occurredAt = "2026-03-15T02:00:00+08:00",
                    directionToken = "out",
                    statusToken = "trade_success",
                ),
            )
        assertTrue(text.contains("35.80 CNY"))
        assertTrue(text.contains("2026-03-15 02:00"))
        assertTrue(text.contains("方向 out"))
        assertTrue(text.contains("状态 trade_success"))
        // D-105: a CLOSED_OR_FAILED_NO_FUNDS row has no directed target — the explicit copy.
        assertTrue(importPossibleExistingSourceText(null).contains("无指向目标"))
    }

    // ---- format capability matrix (R-Q08-3; A-04.2 flip: all four formats available on Android;
    // P8-04 i2 adds the fifth entry, D-13; P8-04 i4 flips it to available on Android) ----

    @Test
    fun androidShowsAllFourEntriesAllAvailable() {
        val entries = importFormatEntries(ImportPlatformKind.ANDROID)
        assertEquals(ImportFormatCapabilities.ALL.map { it.identifier }, entries.map { it.descriptor.identifier })
        // A-04.1's instrumented verification flipped the CCB XLS Android matrix unit to
        // AVAILABLE (A-04.2); every pre-P8-04 matrix format is offered as available on Android.
        // P8-04 i4: the fifth (SELF_ENTRY_XLSX) flipped to AVAILABLE on the on-device SAF
        // full-chain instrumented evidence — all five are offered as available, none hidden.
        assertEquals(5, entries.size)
        assertTrue(entries.all { it.availability == ImportFormatAvailability.AVAILABLE })
    }

    @Test
    fun desktopOffersAllFourFormatsAsAvailable() {
        val entries = importFormatEntries(ImportPlatformKind.DESKTOP)
        assertTrue(entries.all { it.availability == ImportFormatAvailability.AVAILABLE })
        // P8-04 i2 (D-13): the desktop leg of the fifth entry is AVAILABLE from the start
        // (desktop JVM CI covers the full contract), so the desktop matrix offers five.
        assertEquals(5, entries.size)
    }

    // ---- session summary / typed failure copy (spec sections 6.1/4.6) ----

    private fun record(
        ordinal: Int,
        disposition: ImportIntakeRecordDisposition,
    ): ImportIntakeRecordSummary = ImportIntakeRecordSummary(recordOrdinal = ordinal, disposition = disposition)

    @Test
    fun acceptedSessionSummaryCountsEveryDisposition() {
        val records =
            listOf(
                record(0, ImportIntakeRecordDisposition.INTAKE_ACCEPTED),
                record(1, ImportIntakeRecordDisposition.INTAKE_NO_CHANGE),
                record(2, ImportIntakeRecordDisposition.PARSER_REJECTED),
                record(3, ImportIntakeRecordDisposition.INTAKE_REJECTED),
            )
        val session =
            ImportIntakeSessionSummary(
                displayName = "synthetic-bill.csv",
                inputRef = "pick-handle-1",
                outcome =
                    ImportIntakePipelineOutcome.Intaken(
                        ImportFileIntakeOutcome.Accepted(
                            records = records,
                            newCandidateIds = listOf(ImportCandidateId("candidate-1")),
                        ),
                    ),
            )
        val lines = importIntakeSessionLines(session)
        assertEquals("最近导入：synthetic-bill.csv", lines[0])
        assertEquals(
            "读取完成：新增 1 条，与上次相同 1 条，格式未识别 1 条，提交前校验未通过 1 条。",
            lines[1],
        )
        // 逐项结果: every record line carries its ordinal and verdict.
        val recordLines = importIntakeRecordLines(records)
        assertEquals(4, recordLines.size)
        assertTrue(recordLines[0].contains("第 0 条：已读取（新增候选）"))
        assertTrue(recordLines[1].contains("与上次相同，无需重复提交"))
        assertTrue(recordLines[2].contains("单行无法解析"))
        assertTrue(recordLines[3].contains("提交前校验未通过"))
    }

    @Test
    fun recordLineRenderingDisclosesItsCap() {
        val records = (0..250).map { record(it, ImportIntakeRecordDisposition.INTAKE_NO_CHANGE) }
        val lines = importIntakeRecordLines(records, displayLimit = 200)
        assertEquals(200, lines.size - 1)
        assertTrue(lines.last().contains("其余 51 条"))
    }

    @Test
    fun typedBatchFailuresCarryTheirFrozenCopy() {
        val pendingVerification =
            importIntakeFailureText(
                ImportIntakeBatchFailure.FormatUnavailable(
                    ImportFormatId("ccb-xls"),
                    "建设银行账单（XLS）",
                    ImportFormatUnavailableReason.PENDING_DEVICE_VERIFICATION,
                ),
            )
        assertTrue(pendingVerification.contains("待运行验证"))
        val charset =
            importIntakeFailureText(
                ImportIntakeBatchFailure.FormatUnavailable(
                    ImportFormatId("alipay-csv"),
                    "支付宝账单（CSV）",
                    ImportFormatUnavailableReason.CHARSET_UNSUPPORTED,
                ),
            )
        assertTrue(charset.contains("GB18030"))
        val overLimit = importIntakeFailureText(ImportIntakeBatchFailure.BatchExceedsLimit(actualAcceptedRecords = 10_001))
        assertTrue(overLimit.contains("10,000"))
        assertTrue(overLimit.contains("10001"))
        assertTrue(overLimit.contains("未写入任何记录"))
        val parserRejected =
            importIntakeFailureText(
                ImportIntakeBatchFailure.ParserRejected(
                    com.unifiedledger.application.ImportBatchParserDiagnostic(
                        code = "WECHAT_UNSUPPORTED_INPUT",
                        severity = "fatal",
                        scope = "container",
                        inputRef = "pick-handle-1",
                        recordOrdinal = null,
                        fieldRole = null,
                    ),
                ),
            )
        assertTrue(parserRejected.contains("WECHAT_UNSUPPORTED_INPUT"))
    }

    /**
     * DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2): the mid-batch storage failure owns exactly one
     * fixed copy. Ruling B allows a committed prefix, so the sentence is "已成功的记录保留" — true
     * for every prefix including the empty one — and it must never fall back to the zero-write
     * claim the batch-gate members make. It carries no exception text, path, or URI (D06).
     */
    @Test
    fun storageUnavailableCarriesItsFixedScopedCopy() {
        val fixed = "导入已中止；已成功的记录保留。"
        val text = importIntakeFailureText(ImportIntakeBatchFailure.StorageUnavailable)
        assertEquals(fixed, text)
        // The frozen over-claim other family members may make and this one may not.
        assertFalse(text.contains("未写入任何记录"))
        assertTrue(text.contains("已成功的记录保留"), "the copy must scope the claim to the successful prefix: $text")
        val intaken = ImportIntakePipelineOutcome.Intaken(ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable))
        assertTrue(importIntakeSessionLines(ImportIntakeSessionSummary("synthetic-bill.csv", "pick-handle-1", intaken)).contains(fixed))
        assertTrue(importReviewNoticeText(ImportReviewNotice.IntakeFailed(intaken)).contains(fixed))
    }

    /**
     * D-372 batch 5: the session-identity conflict is a pre-dispatch rejection, so its
     * copy may claim the zero-write truth ("未写入任何记录") that the mid-batch storage failure must
     * never claim, and it sends the user back to a fresh pick instead of offering a retry of the
     * handle that already names another session.
     */
    @Test
    fun sessionIdentityConflictCarriesItsPreDispatchZeroWriteCopy() {
        val text = importIntakeFailureText(ImportIntakeBatchFailure.SessionIdentityConflict)
        assertTrue(text.contains("未写入任何记录"), text)
        assertTrue(text.contains("重新选择文件"), text)
        assertFalse(text.contains("已成功的记录保留"), "a pre-dispatch rejection keeps no committed prefix: $text")
        val intaken =
            ImportIntakePipelineOutcome.Intaken(ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.SessionIdentityConflict))
        assertTrue(importIntakeSessionLines(ImportIntakeSessionSummary("synthetic-bill.csv", "pick-handle-1", intaken)).contains(text))
    }

    @Test
    fun l0FailuresAndNoticesHaveDistinctTypedCopy() {
        val exceeds = importIntakeSessionLines(ImportIntakeSessionSummary("big.bin", "pick-handle-1", ImportIntakePipelineOutcome.ReadExceedsLimit(17_000_000)))
        assertTrue(exceeds.any { it.contains("16 MiB") })
        assertTrue(exceeds.any { it.contains("17000000") })
        val readFailed = importIntakeSessionLines(ImportIntakeSessionSummary("gone.bin", "pick-handle-1", ImportIntakePipelineOutcome.ReadFailed(ImportPickReadFailure.STREAM_OPEN_FAILED)))
        assertTrue(readFailed.any { it.contains("读取失败") })
        assertTrue(importReviewNoticeText(ImportReviewNotice.ReviewReadFailed).contains("保留上一次成功加载的清单"))
        assertTrue(importReviewNoticeText(ImportReviewNotice.ReviewRejected("SPINE_DUPLICATE_NOT_PENDING")).contains("SPINE_DUPLICATE_NOT_PENDING"))
        // P704D-SPEC-02: the UI-owned infrastructure-failure banner carries the code and zero
        // writes, and never claims 审核未通过 (the core never returned a verdict).
        val submitFailed = importReviewNoticeText(ImportReviewNotice.ReviewSubmitFailed(IMPORT_REVIEW_SUBMIT_UNAVAILABLE))
        assertTrue(submitFailed.contains(IMPORT_REVIEW_SUBMIT_UNAVAILABLE))
        assertTrue(submitFailed.contains("未写入任何记录"))
        assertFalse(submitFailed.contains("审核未通过"))
    }

    // ---- D06 sanitization: failure/diagnostic copy never echoes the pick's sensitive values ----

    /**
     * D06 (plan section 6.3; spec sections 6.4/7 D06): the sanitized failure and diagnostic
     * lines never leak the original file name, a URI, raw row content, personal identifiers or
     * underlying exception text. The display name's ONLY sanctioned surface is the in-session
     * summary line（文件显示名仅出现于当次会话摘要；the D06 acceptance row exempts 会话显示）， so the
     * absence assertions cover every line after that one plus the notice banner and the
     * per-record lines — never the 最近导入 session line itself.
     */
    @Test
    fun sanitizedFailureAndDiagnosticCopyNeverLeaksThePickSensitiveValues() {
        val sensitiveName = "张三"
        val sensitiveUri = "file:///vault/synthetic-user/个人账单-张三-2026-08.csv"
        val sensitiveFileName = "个人账单-$sensitiveName-2026-08.csv"
        val rawRow = "2026-09-01 08:30:00,张三,消费,6222020200112233445,12.34"
        val exceptionText = "FileNotFoundException: $sensitiveUri (系统找不到指定的路径)"
        val tokens = listOf(sensitiveName, sensitiveUri, sensitiveFileName, rawRow, exceptionText, "6222020200112233445")

        fun assertSanitized(lines: List<String>) = tokens.forEach { token -> assertTrue(lines.none { it.contains(token) }) }

        // (1) Every pipeline outcome renders the display name on the session line only; every
        // failure/diagnostic line after it stays token-free.
        val outcomes =
            listOf(
                ImportIntakePipelineOutcome.ReadFailed(ImportPickReadFailure.STREAM_OPEN_FAILED),
                ImportIntakePipelineOutcome.ReadFailed(ImportPickReadFailure.STREAM_READ_FAILED),
                ImportIntakePipelineOutcome.ReadExceedsLimit(actualBytes = 17_000_000),
                ImportIntakePipelineOutcome.Intaken(
                    ImportFileIntakeOutcome.Rejected(
                        ImportIntakeBatchFailure.ParserRejected(
                            com.unifiedledger.application.ImportBatchParserDiagnostic(
                                code = "SPINE_CMB_UNKNOWN_TOKEN",
                                severity = "fatal",
                                scope = "record",
                                inputRef = "pick-handle-1",
                                recordOrdinal = 3,
                                fieldRole = "tx_type",
                            ),
                        ),
                    ),
                ),
                ImportIntakePipelineOutcome.Intaken(
                    ImportFileIntakeOutcome.Accepted(
                        records =
                            listOf(
                                ImportIntakeRecordSummary(
                                    recordOrdinal = 0,
                                    disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                                    diagnosticCode = "SPINE_CMB_UNKNOWN_TOKEN",
                                ),
                                ImportIntakeRecordSummary(
                                    recordOrdinal = 1,
                                    disposition = ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                                ),
                            ),
                        newCandidateIds = listOf(ImportCandidateId("candidate-1")),
                    ),
                ),
            )
        outcomes.forEach { outcome ->
            val lines = importIntakeSessionLines(ImportIntakeSessionSummary(sensitiveFileName, "pick-handle-1", outcome))
            // The spec-sanctioned session display line: the ONLY surface allowed to show the name.
            assertEquals("最近导入：$sensitiveFileName", lines.first())
            assertSanitized(lines.drop(1))
        }

        // (2) The intake-failure notice banner (a failure surface, not the session summary)
        // never echoes the display name or any injected token.
        assertSanitized(
            listOf(
                importReviewNoticeText(ImportReviewNotice.IntakeFailed(ImportIntakePipelineOutcome.ReadFailed(ImportPickReadFailure.STREAM_OPEN_FAILED))),
                importReviewNoticeText(
                    ImportReviewNotice.IntakeFailed(
                        ImportIntakePipelineOutcome.Intaken(
                            ImportFileIntakeOutcome.Rejected(
                                ImportIntakeBatchFailure.BatchExceedsLimit(actualAcceptedRecords = 10_001),
                            ),
                        ),
                    ),
                ),
                importPickReadFailureText(ImportPickReadFailure.STREAM_READ_FAILED),
            ),
        )

        // (3) Per-record lines carry the ordinal and the diagnostic code token only.
        val records =
            listOf(
                ImportIntakeRecordSummary(
                    recordOrdinal = 0,
                    disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                    diagnosticCode = "SPINE_CMB_UNKNOWN_TOKEN",
                ),
                ImportIntakeRecordSummary(
                    recordOrdinal = 1,
                    disposition = ImportIntakeRecordDisposition.INTAKE_REJECTED,
                    diagnosticCode = "SPINE_DUPLICATE_NOT_CONFIRMABLE",
                ),
            )
        assertSanitized(importIntakeRecordLines(records))
    }

    // ---- decision form face (spec section 4.5.3; ImportConfirmDecisionFields mapping) ----

    @Test
    fun formFacesMapTheSixDecisionFieldVariants() {
        val ordinary = importDecisionFormFace(row("pending_confirmation", candidateKind = "ordinary_flow"))
        assertTrue(ordinary!!.requiresCategory && ordinary.requiresFundingAccount)
        assertFalse(ordinary.requiresFromAccount || ordinary.requiresToAccount || ordinary.requiresCreditAccount || ordinary.requiresConfirmedAt)

        val transfer = importDecisionFormFace(row("pending_confirmation", candidateKind = "transfer_flow"))
        assertTrue(transfer!!.requiresFromAccount && transfer.requiresToAccount)
        assertFalse(transfer.requiresCategory || transfer.requiresCreditAccount)

        val creditDirect = importDecisionFormFace(row("pending_confirmation", candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_direct"))
        assertTrue(creditDirect!!.requiresCategory && creditDirect.requiresCreditAccount)
        assertFalse(creditDirect.requiresOriginalTransaction)

        val creditRefund = importDecisionFormFace(row("pending_confirmation", candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_refund"))
        assertTrue(creditRefund!!.requiresCategory && creditRefund.requiresCreditAccount && creditRefund.requiresOriginalTransaction)

        val repayment = importDecisionFormFace(row("pending_confirmation", candidateKind = "credit_repayment"))
        assertTrue(repayment!!.requiresAssetAccount && repayment.requiresCreditAccount)
        assertFalse(repayment.requiresCategory)

        val mixed = importDecisionFormFace(row("pending_confirmation", candidateKind = "mixed_payment", paymentProfileVariant = "mixed_payment"))
        assertTrue(mixed!!.requiresCategory && mixed.requiresAssetAccount && mixed.requiresCreditAccount)
        assertTrue(mixed.legAmountsEditable && mixed.requiresConfirmedAt)

        assertNull(importDecisionFormFace(row("incomplete", candidateKind = "transfer_flow_missing_leg")))
    }

    // ---- FIX-INCOME-FACE-1 (D-154): the decision face's face-matched category source ----

    private val incomeCategoryOptions =
        listOf(
            IncomeCategoryOption(
                categoryId = CategoryId("category-income-salary"),
                parentCategoryId = CategoryId("category-income"),
                label = "Salary",
                postingAccountId = AccountId("account-receiving"),
            ),
        )
    private val expenseCategoryOptions =
        listOf(
            ExpenseCategoryOption(
                categoryId = CategoryId("category-expense-food"),
                parentCategoryId = CategoryId("category-expense"),
                label = "Food",
                postingAccountId = AccountId("account-expense"),
            ),
        )

    @Test
    fun inDirectionOrdinaryFaceRendersIncomeCategoryOptionsAndNotExpenseOptions() {
        val options =
            importDecisionCategoryOptions("ordinary_flow", "in", incomeCategoryOptions, expenseCategoryOptions)
        assertEquals(listOf("category-income-salary"), options.map { it.categoryId.value })
        assertEquals(listOf("Salary"), options.map { it.label })
        // The expense source must never leak into an in-direction ordinary face: the pre-fix
        // surface made every in-direction candidate unconfirmable (IncomeCategoryRequired).
        assertFalse(options.any { it.categoryId == expenseCategoryOptions[0].categoryId })
    }

    @Test
    fun outDirectionOrdinaryFaceRendersExpenseCategoryOptions() {
        val options =
            importDecisionCategoryOptions("ordinary_flow", "out", incomeCategoryOptions, expenseCategoryOptions)
        assertEquals(listOf("category-expense-food"), options.map { it.categoryId.value })
        assertFalse(options.any { it.categoryId == incomeCategoryOptions[0].categoryId })
    }

    @Test
    fun nullDirectionTokenKeepsTheExpenseCategorySource() {
        // directionToken is nullable on the read row; a missing token must never flip the face
        // to the income source (the pre-fix behavior for an undirected row).
        val options =
            importDecisionCategoryOptions("ordinary_flow", null, incomeCategoryOptions, expenseCategoryOptions)
        assertEquals(listOf("category-expense-food"), options.map { it.categoryId.value })
    }

    @Test
    fun creditRefundFaceRendersExpenseOptionsEvenWithAnInDirectionToken() {
        // Review F1 regression vector: refund rows carry the hardcoded "in" direction token,
        // but the refund commit (createCreditRefundReceipt) requires the ORIGINAL expense's
        // exact secondary EXPENSE category (RefundReceipt rejects kind != EXPENSE with
        // InvalidRefundReceipt) — the face must keep the expense source or every refund
        // confirmation fails at the spine.
        val options =
            importDecisionCategoryOptions("credit_expense", "in", incomeCategoryOptions, expenseCategoryOptions)
        assertEquals(listOf("category-expense-food"), options.map { it.categoryId.value })
        assertFalse(options.any { it.categoryId == incomeCategoryOptions[0].categoryId })
    }

    @Test
    fun nonOrdinaryCategoryFacesAlwaysRenderExpenseOptionsRegardlessOfDirection() {
        // The remaining requiresCategory faces (credit_expense direct profile, mixed_payment)
        // commit an EXPENSE category in both directions — only ordinary_flow is
        // direction-dependent (D-154 face×direction matrix).
        listOf("credit_expense", "mixed_payment").forEach { kind ->
            listOf("in", "out").forEach { direction ->
                val options =
                    importDecisionCategoryOptions(kind, direction, incomeCategoryOptions, expenseCategoryOptions)
                assertEquals(listOf("category-expense-food"), options.map { it.categoryId.value }, "$kind/$direction")
            }
        }
    }

    // ---- decision form validation (P503DraftValidation pattern; E13 mixed gate) ----

    private val validation = P503ImportDecisionValidation(ParseManualExpenseAmount())
    private val mixedFace = importDecisionFormFace(row("pending_confirmation", candidateKind = "mixed_payment", paymentProfileVariant = "mixed_payment"))!!
    private val ordinaryFace = importDecisionFormFace(row("pending_confirmation", candidateKind = "ordinary_flow"))!!

    @Test
    fun mixedConfirmationTimeIsRequiredAndBlankLegAmountsAreValidNulls() {
        val blankLegs =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-1"),
                creditLiabilityAccountId = AccountId("credit-1"),
            )
        assertFalse(validation.isSubmittable(blankLegs, mixedFace, cny))
        assertTrue(validation.errors(blankLegs, mixedFace, cny).missingConfirmedAt)

        val withTime = blankLegs.copy(confirmedAtText = "2026-09-14T08:00:00Z")
        assertTrue(validation.isSubmittable(withTime, mixedFace, cny))
    }

    @Test
    fun mixedLegAmountTextsParseOrReportAFormatError() {
        val draft =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-1"),
                creditLiabilityAccountId = AccountId("credit-1"),
                assetLegAmountText = "12.34",
                creditLegAmountText = "1/3",
                confirmedAtText = "2026-09-14T08:00:00Z",
            )
        val errors = validation.errors(draft, mixedFace, cny)
        assertFalse(errors.missingConfirmedAt)
        assertNull(errors.assetLegAmountError)
        assertIs<com.unifiedledger.application.ManualExpenseAmountFormatError>(errors.creditLegAmountError)
        assertFalse(validation.isSubmittable(draft, mixedFace, cny))
    }

    @Test
    fun ordinaryFormRequiresCategoryAndFundingAccount() {
        val empty = ImportDecisionDraft()
        val errors = validation.errors(empty, ordinaryFace, cny)
        assertTrue(errors.missingCategory && errors.missingFundingAccount)
        assertFalse(validation.isSubmittable(empty, ordinaryFace, cny))

        val complete =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                fundingAccountId = AccountId("asset-1"),
            )
        assertTrue(validation.isSubmittable(complete, ordinaryFace, cny))
    }

    @Test
    fun originalTransactionFieldIsRequiredForTheRefundVariantOnly() {
        val refundFace = importDecisionFormFace(row("pending_confirmation", candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_refund"))!!
        val draft =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                creditLiabilityAccountId = AccountId("credit-1"),
            )
        assertTrue(validation.errors(draft, refundFace, cny).missingOriginalTransaction)
        assertFalse(validation.errors(draft.copy(originalTransactionId = TransactionId("tx-1")), refundFace, cny).hasErrors)
    }

    @Test
    fun recurringBillOccurrenceClaimConflictMapsToConciseChineseWithoutInternalToken() {
        val text = importBatchOutcomeReasonText("RECURRING_BILL_OCCURRENCE_CLAIM_CONFLICT")
        assertEquals("周期账单冲突或待复核，未入账", text)
        assertFalse(text.contains("RECURRING_BILL"))
    }
}
