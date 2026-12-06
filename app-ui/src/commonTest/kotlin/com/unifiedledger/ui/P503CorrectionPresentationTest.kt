package com.unifiedledger.ui

import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.RecycleBinDependencyLeg
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.application.VoidedTransactionRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P7-05 slice 1b presentation-decision vectors (D-156; spec section 4.4; V-21). app-ui deliberately
 * has no Compose UI-test harness, so the load-bearing decisions are pure functions and are asserted
 * here: the detail-page entry gate (support matrix + effective + resolved origin), the field-by-field
 * difference preview (amount with sign and currency code, category/account current names, both time
 * zone semantics), the void/restore reason admissibility and the recycle-bin row text (reason, void
 * time, dependency explanation, restore admissibility). All data is anonymous synthetic with fixed
 * instants; no platform or Compose API is exercised. V-21: this suite never prints a reason note in
 * a failure message — it asserts on composed strings only.
 */
class P503CorrectionPresentationTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val statisticsAt = Instant.parse("2026-03-15T02:00:00Z")
    private val transactionId = TransactionId("tx-1")
    private val versionId = TransactionVersionId("version-1")

    // ---- transfer preview labels (the surface renders the pure preview at render time) ----

    @Test
    fun theTransferPreviewLineLabelNamesBothValuesAndTheChangedFlag() {
        val changed = TransferEditDiffLine(TransferEditField.DESTINATION_CREDIT, "到账金额", "100.00 CNY", "80.00 CNY")
        assertEquals("到账金额，旧值 100.00 CNY，新值 80.00 CNY，已修改", transferEditDiffLineContentDescription(changed))
        val unchanged = TransferEditDiffLine(TransferEditField.FEE, "手续费", "无", "无")
        assertEquals("手续费，旧值 无，新值 无，未修改", transferEditDiffLineContentDescription(unchanged))
    }
    // ---- detail-page entry gate (DP-12; spec section 3.5) ---------------------------------

    @Test
    fun detailEntriesShowOnlyForSupportedEffectiveTransactions() {
        // EXPENSE with an effective state and a resolved origin: both entries.
        assertEquals(
            DetailCorrectionAffordances(edit = true, void = true),
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true),
        )
        // INCOME is the other first-slice matrix row.
        assertTrue(
            detailCorrectionAffordancesVisible(TransactionKind.INCOME, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).edit,
        )
        // UNMARKED is the other supported creation entry of the slice (spec section 2.2).
        assertTrue(
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.UNMARKED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
    }

    @Test
    fun detailEntriesHideForUnsupportedKindsOrVoidedOrUnresolved() {
        // The transfer row offers BOTH entries: the correction surface resolves its own origin
        // shape, and voiding is transaction-granular for a transfer too (D-228 J1), so its three
        // legs move together.
        assertEquals(
            DetailCorrectionAffordances(edit = true, void = true),
            detailCorrectionAffordancesVisible(TransactionKind.ACCOUNT_TRANSFER, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true),
        )
        // The transfer CORRECTION entry still needs a host-resolved transfer origin: no dead
        // button. The void entry does not depend on it - only on the wired use case.
        assertEquals(
            DetailCorrectionAffordances(edit = false, void = true),
            detailCorrectionAffordancesVisible(TransactionKind.ACCOUNT_TRANSFER, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = false, hasVoidTarget = true),
        )
        // Nor does the void entry for an import-created transfer (DP-5 keeps that lineage out).
        assertFalse(
            detailCorrectionAffordancesVisible(TransactionKind.ACCOUNT_TRANSFER, CreationEntry.IMPORT_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
        // Every other kind stays outside the matrix. The list is derived from the enum, so a kind
        // added later cannot slip into the entries unnoticed (D-158 section 4 lists the later-slice
        // rows individually; the derivation now covers them and their future siblings alike).
        TransactionKind.entries
            .filterNot { it == TransactionKind.EXPENSE || it == TransactionKind.INCOME || it == TransactionKind.ACCOUNT_TRANSFER }
            .forEach { kind ->
                assertFalse(
                    detailCorrectionAffordancesVisible(kind, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
                    "kind $kind must offer no entry",
                )
            }
        // A voided transaction (defensive echo of the read invariant) offers nothing.
        assertFalse(
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.MANUAL_CREATED, isEffective = false, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
        // No resolved origin / no host affordance: no dead button.
        assertEquals(
            DetailCorrectionAffordances(edit = false, void = false),
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = false, hasVoidTarget = false),
        )
        // The two entries gate independently.
        assertEquals(
            DetailCorrectionAffordances(edit = true, void = false),
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = false),
        )
    }

    @Test
    fun detailEntriesHideForImportCreatedTransactions() {
        // F1/V-13: import-created EXPENSE/INCOME is explicitly a later slice (DP-5). The detail
        // payload carries the authoritative lineage, so the gate must consume it — an
        // import-created transaction offers no entry even though its kind is supported.
        assertFalse(
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.IMPORT_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
        assertFalse(
            detailCorrectionAffordancesVisible(TransactionKind.INCOME, CreationEntry.IMPORT_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
        // The lineage half of the matrix in isolation.
        assertTrue(isP705CreationLineageSupported(CreationEntry.MANUAL_CREATED))
        assertTrue(isP705CreationLineageSupported(CreationEntry.UNMARKED))
        assertFalse(isP705CreationLineageSupported(CreationEntry.IMPORT_CREATED))
    }

    @Test
    fun aQualifiedImportOpensEditWithoutOpeningVoid() {
        // Batch 4 (D-372): the import half opens EDIT only; the VOID half stays manual-only, so one
        // switch can never open both entries. The single eligibility fact comes from the detail
        // payload (the data layer's one admission read), never from UI-restated provider fields.
        assertEquals(
            DetailCorrectionAffordances(edit = true, void = false),
            detailCorrectionAffordancesVisible(
                TransactionKind.EXPENSE,
                CreationEntry.IMPORT_CREATED,
                isEffective = true,
                hasCorrectionOrigin = true,
                hasVoidTarget = true,
                importFieldCorrectionEligible = true,
            ),
        )
        // The same row without the eligibility fact keeps both entries closed - the default every
        // pre-batch call site passes.
        assertEquals(
            DetailCorrectionAffordances(edit = false, void = false),
            detailCorrectionAffordancesVisible(
                TransactionKind.EXPENSE,
                CreationEntry.IMPORT_CREATED,
                isEffective = true,
                hasCorrectionOrigin = true,
                hasVoidTarget = true,
            ),
        )
        // The eligibility fact only adds the import half: a manual row keeps both entries.
        assertEquals(
            DetailCorrectionAffordances(edit = true, void = true),
            detailCorrectionAffordancesVisible(
                TransactionKind.EXPENSE,
                CreationEntry.MANUAL_CREATED,
                isEffective = true,
                hasCorrectionOrigin = true,
                hasVoidTarget = true,
                importFieldCorrectionEligible = true,
            ),
        )
        // A qualified import still renders no dead edit entry without a resolvable origin.
        assertEquals(
            DetailCorrectionAffordances(edit = false, void = false),
            detailCorrectionAffordancesVisible(
                TransactionKind.ACCOUNT_TRANSFER,
                CreationEntry.IMPORT_CREATED,
                isEffective = true,
                hasCorrectionOrigin = false,
                hasVoidTarget = true,
                importFieldCorrectionEligible = true,
            ),
        )
    }

    // ---- P8-06 typed returnTo 批 1: the detail's sub-surface entry gate (D-360 Q3/D-361 冻结签名) ----

    @Test
    fun theDetailSubSurfaceEntriesShowForTheHomeEntryAndHideForTheAccountFlowEntry() {
        // `null` returnTo = the HOME entry: all three sub-surface entries ride the detail (subject
        // to their own per-entry capability gates at the render site, unchanged).
        assertEquals(
            DetailSubSurfaceEntries(edit = true, void = true, annotationEdit = true),
            detailSubSurfaceEntriesVisible(null),
        )
        // The account-flow entry is a strictly read-only detour: none of the three entries.
        val accountFlowEntry =
            TransactionDetailReturnTo.AccountsFlow(
                P503AppState.AccountFlow(
                    overview =
                        P503AppState.OverviewEmpty(
                            LedgerCurrentState(LedgerId("ledger-returnto-predicate"), transactions = emptyList(), balances = emptyList()),
                            selectedTab = P503Tab.ACCOUNTS,
                        ),
                    accountId = AccountId("asset-payment-local"),
                    balanceLine = "零钱 · 资产 · CNY",
                    balanceMinorUnits = 0L,
                    balanceCurrency = CurrencyUnit("CNY", 2),
                ),
            )
        assertEquals(
            DetailSubSurfaceEntries(edit = false, void = false, annotationEdit = false),
            detailSubSurfaceEntriesVisible(accountFlowEntry),
        )
    }

    @Test
    fun theReportDrilldownEntryAlsoHidesAllThreeSubSurfaces() {
        // P8-06 batch 3 (2026-11-21 user ruling): a detail entered from the report drilldown is the
        // same strictly read-only detour — none of edit/void/annotation edit.
        val drilldownEntry =
            TransactionDetailReturnTo.ReportDrilldown(
                P503AppState.ReportDrilldown(
                    overview =
                        P503AppState.OverviewEmpty(
                            LedgerCurrentState(LedgerId("ledger-returnto-drilldown"), transactions = emptyList(), balances = emptyList()),
                            selectedTab = P503Tab.ANALYSIS,
                        ),
                    target = ReportDrilldownTarget.Period(com.unifiedledger.application.P806Window(startEpochNanos = 1L, endEpochNanos = 2L)),
                ),
            )
        assertEquals(
            DetailSubSurfaceEntries(edit = false, void = false, annotationEdit = false),
            detailSubSurfaceEntriesVisible(drilldownEntry),
        )
    }

    @Test
    fun theDetailSubSurfaceEntryGateIsOrthogonalToTheP705SupportMatrix() {
        // The two gates compose at the render site (entry gate AND capability gate); this test pins
        // the orthogonality so the triple can never silently collapse into the matrix's two fields
        // (DetailCorrectionAffordances stays edit/void only — its P503CorrectionPresentationTest
        // :60 assertion untouched).
        assertTrue(detailSubSurfaceEntriesVisible(null).edit)
        assertTrue(
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.MANUAL_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).edit,
        )
        // A HOME-entered import-created expense still offers no edit entry: the capability half
        // rejects it independently of the entry gate.
        assertFalse(
            detailCorrectionAffordancesVisible(TransactionKind.EXPENSE, CreationEntry.IMPORT_CREATED, isEffective = true, hasCorrectionOrigin = true, hasVoidTarget = true).any,
        )
    }

    // ---- difference preview (spec section 4.4) --------------------------------------------

    @Test
    fun diffPreviewRendersAmountWithSignAndCurrencyAndNamesAndBothTimes() {
        val preview =
            TransactionEditPreview(
                fields =
                    listOf(
                        TransactionEditFieldDiff(TransactionEditField.NOTE, oldText = "旧备注", newText = "新备注"),
                        TransactionEditFieldDiff(TransactionEditField.STATISTICS_AT, oldText = statisticsAt.toString(), newText = "2026-04-01T00:00:00Z"),
                        TransactionEditFieldDiff(TransactionEditField.AMOUNT, oldText = "100.00", newText = "80.00"),
                        TransactionEditFieldDiff(TransactionEditField.CATEGORY, oldText = "category-food", newText = "category-transport"),
                        TransactionEditFieldDiff(TransactionEditField.FUNDING_ACCOUNT, oldText = "asset-payment", newText = "asset-cash"),
                    ),
            )
        val lines =
            transactionEditDiffLines(
                preview = preview,
                categoryNames = mapOf(CategoryId("category-food") to "餐饮", CategoryId("category-transport") to "交通"),
                accountNames = mapOf(AccountId("asset-payment") to "零钱", AccountId("asset-cash") to "现金"),
                currency = cny,
            )
        assertEquals(listOf("备注", "统计时间", "金额", "分类", "资金账户"), lines.map { it.label })
        // Amount carries an explicit sign and the currency code.
        assertEquals("+100.00 CNY", lines[2].oldText)
        assertEquals("+80.00 CNY", lines[2].newText)
        // Category/account show their CURRENT names, never the bare id.
        assertEquals("餐饮", lines[3].oldText)
        assertEquals("交通", lines[3].newText)
        assertEquals("零钱", lines[4].oldText)
        assertEquals("现金", lines[4].newText)
        // Both time-zone semantics: the Asia/Shanghai wall clock with the annotation next to the
        // UTC ISO instant (2026-03-15T02:00:00Z = 10:00 +08:00).
        assertTrue(lines[1].oldText.startsWith("2026-03-15 10:00（UTC+8）＝ 2026-03-15T02:00:00Z"), lines[1].oldText)
        assertEquals("2026-04-01 08:00（UTC+8）＝ 2026-04-01T00:00:00Z", lines[1].newText)
        // Changed flags follow the old/new difference.
        assertTrue(lines[0].changed)
        assertTrue(lines[2].changed)
    }

    @Test
    fun diffPreviewShowsAbsentReferencesAndVerbatimUnparseableAmount() {
        val preview =
            TransactionEditPreview(
                fields =
                    listOf(
                        TransactionEditFieldDiff(TransactionEditField.NOTE, oldText = "", newText = ""),
                        TransactionEditFieldDiff(TransactionEditField.CATEGORY, oldText = "", newText = "category-unknown"),
                        TransactionEditFieldDiff(TransactionEditField.FUNDING_ACCOUNT, oldText = "", newText = ""),
                        TransactionEditFieldDiff(TransactionEditField.AMOUNT, oldText = "100.00", newText = "not-a-number"),
                    ),
            )
        val lines = transactionEditDiffLines(preview, categoryNames = emptyMap(), accountNames = emptyMap(), currency = cny)
        // An absent reference and an empty note read as 无.
        assertEquals("无", lines[0].oldText)
        assertEquals("无", lines[1].oldText)
        // A reference the catalog no longer offers keeps its stable id (never silently blanked).
        assertEquals("category-unknown", lines[1].newText)
        assertEquals("无", lines[2].newText)
        // An unparseable amount is shown verbatim — the preview never normalizes silently.
        assertEquals("not-a-number", lines[3].newText)
        // The confirmation statement is the frozen one (spec section 4.4).
        assertEquals("确认后：历史版本保留、旧版本失效。", TRANSACTION_EDIT_CONFIRM_STATEMENT)
    }

    @Test
    fun correctionAmountDisplayPreservesSignAndNegativeValues() {
        assertEquals("+100.00 CNY", correctionAmountDisplayText("100.00", cny))
        assertEquals("-12.34 CNY", correctionAmountDisplayText("-12.34", cny))
        assertEquals("无", correctionAmountDisplayText("", cny))
    }

    // ---- reason admissibility (DP-11) ------------------------------------------------------

    @Test
    fun reasonDraftAdmissibilityFollowsTheDomainRule() {
        // No code: the reason is mandatory.
        assertEquals(P705FailureCode.P705_VOID_REASON_REQUIRED, voidReasonDraftRejection(VoidReasonDraft()))
        // A typed code without a note is admissible.
        assertNull(voidReasonDraftRejection(VoidReasonDraft(code = VoidReasonCode.MIS_ENTERED)))
        // A whitespace-only note is still a missing reason (the domain's blank rule).
        assertEquals(
            P705FailureCode.P705_VOID_REASON_REQUIRED,
            voidReasonDraftRejection(VoidReasonDraft(code = VoidReasonCode.OTHER, note = "   ")),
        )
        // A bounded note is admissible.
        assertNull(voidReasonDraftRejection(VoidReasonDraft(code = VoidReasonCode.OTHER, note = "说明")))
    }

    @Test
    fun reasonDisplayTextCoversAllFrozenCodes() {
        assertEquals("录入错误", voidReasonCodeLabel(VoidReasonCode.MIS_ENTERED))
        assertEquals("重复录入", voidReasonCodeLabel(VoidReasonCode.DUPLICATE_ENTRY))
        assertEquals("不再适用", voidReasonCodeLabel(VoidReasonCode.NO_LONGER_APPLICABLE))
        assertEquals("误作废", voidReasonCodeLabel(VoidReasonCode.VOIDED_IN_ERROR))
        assertEquals("其他", voidReasonCodeLabel(VoidReasonCode.OTHER))
        assertEquals("录入错误（笔误）", voidReasonDisplayText(VoidReason(VoidReasonCode.MIS_ENTERED, "笔误")))
        assertEquals("其他", voidReasonDisplayText(VoidReason(VoidReasonCode.OTHER)))
    }

    // ---- recycle-bin row text (spec section 4.4; V-21) ------------------------------------

    @Test
    fun recycleBinRowTextShowsReasonVoidTimeAndDependencies() {
        val row = binRow(restoreRejectionCode = null)
        val text = recycleBinRowText(row)
        assertEquals("EXPENSE tx-1", text.title)
        assertEquals("录入错误（笔误）", text.reason)
        // The void time uses the same both-time-zone rendering as the preview.
        assertTrue(text.voidTime.startsWith("2026-03-16 10:00（UTC+8）＝ 2026-03-16T02:00:00Z"), text.voidTime)
        assertTrue(text.dependencies.contains("零钱（可用）"), text.dependencies)
        assertTrue(text.dependencies.contains("餐饮"), text.dependencies)
        assertTrue(text.dependencies.contains("无有效关联退款"), text.dependencies)
        assertTrue(text.dependencies.contains("手工创建"), text.dependencies)
        assertEquals("可恢复", text.restoreStatus)
        // One announced node carries every value.
        assertTrue(text.contentDescription.contains(text.reason))
        assertTrue(text.contentDescription.contains(text.voidTime))
    }

    @Test
    fun recycleBinRowTextStatesInadmissibleRestoreWithItsTypedCode() {
        val row = binRow(restoreRejectionCode = P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE)
        assertFalse(row.restoreAdmissible)
        val text = recycleBinRowText(row)
        assertTrue(text.restoreStatus.startsWith("不可恢复："), text.restoreStatus)
        assertTrue(text.restoreStatus.contains(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE.code), text.restoreStatus)
    }

    @Test
    fun restoreVerdictNeverPresentsTheVoidOnlyRefundCode() {
        // C2-2: QueryRecycleBin now reports the shared restore judgment directly, so it no longer
        // produces the void-only P705_REFUND_LINKED_VOID_NOT_SUPPORTED on this field. The
        // presentation discipline still holds if such a row ever reaches it: the void-only refund
        // code is never shown as a restore verdict, the row falls back to the admissible
        // presentation and offers the restore affordance.
        val row = binRow(restoreRejectionCode = P705FailureCode.P705_REFUND_LINKED_VOID_NOT_SUPPORTED)
        assertNull(recycleBinRestoreVerdict(row))
        assertTrue(recycleBinRestoreAdmissible(row))
        assertEquals("可恢复", recycleBinRowText(row).restoreStatus)
        // A genuine restore rejection still passes through verbatim.
        val rejected = binRow(restoreRejectionCode = P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE)
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            recycleBinRestoreVerdict(rejected),
        )
    }

    @Test
    fun recycleBinDependencyLegShowsDeactivatedReferencesExplicitly() {
        val leg =
            RecycleBinDependencyLeg(
                postingId = PostingId("posting-1"),
                accountId = AccountId("asset-payment"),
                accountName = "零钱",
                accountActive = false,
                categoryName = "餐饮",
                categoryActive = false,
            )
        val text = recycleBinDependencyLegText(leg)
        assertTrue(text.contains("零钱（已停用）"), text)
        assertTrue(text.contains("餐饮（已停用）"), text)
    }

    @Test
    fun recycleBinFailureAndEmptyCopiesStayDistinct() {
        assertNull(recycleBinFailureText(RecycleBinResult.Success(emptyList())))
        assertEquals("回收站数据不一致，无法展示。", recycleBinFailureText(RecycleBinResult.InvalidState))
        assertEquals("无法读取回收站（本地数据库不可用）。", recycleBinFailureText(RecycleBinResult.Unavailable))
        assertTrue(RECYCLE_BIN_EMPTY_TEXT.isNotEmpty())
    }

    // ---- manual re-check status line (V-19; D-173) -----------------------------------------

    @Test
    fun recheckStatusTextIsAbsentForNoneAndDistinctForTheStillUnknownOutcomes() {
        // NONE keeps the plain 「正在提交…」 line: no extra status text (Fix 3).
        assertNull(p705RecheckStatusText(P705CommitCheckOutcome.NONE))
        // ABSENT / UNAVAILABLE each tell the user the re-check ran and found nothing, so the
        // resolved-but-empty outcome is never a silent no-op.
        assertEquals("未找到该次提交记录，可再次核对", p705RecheckStatusText(P705CommitCheckOutcome.ABSENT))
        assertEquals("暂时无法核对，请稍后重试", p705RecheckStatusText(P705CommitCheckOutcome.UNAVAILABLE))
        // The two still-unknown copies stay distinct (a reader can tell "no record" from "unreadable").
        assertTrue(p705RecheckStatusText(P705CommitCheckOutcome.ABSENT) != p705RecheckStatusText(P705CommitCheckOutcome.UNAVAILABLE))
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun binRow(restoreRejectionCode: P705FailureCode?): RecycleBinRow =
        RecycleBinRow(
            voided =
                VoidedTransactionRow(
                    transactionId = transactionId,
                    currentVersionId = versionId,
                    kind = TransactionKind.EXPENSE,
                    occurredAt = statisticsAt,
                    statisticsAt = statisticsAt,
                    note = null,
                    postings =
                        listOf(
                            Posting(
                                id = PostingId("posting-1"),
                                accountId = AccountId("asset-payment"),
                                amount = Money.ofMinor(10000L, cny),
                            ),
                        ),
                    voidFactKind = TransactionVoidFactKind.VOID,
                    voidReason = VoidReason(VoidReasonCode.MIS_ENTERED, "笔误"),
                    voidedAt = Instant.parse("2026-03-16T02:00:00Z"),
                ),
            creationEntry = CreationEntry.MANUAL_CREATED,
            dependencies =
                listOf(
                    RecycleBinDependencyLeg(
                        postingId = PostingId("posting-1"),
                        accountId = AccountId("asset-payment"),
                        accountName = "零钱",
                        accountActive = true,
                        categoryName = "餐饮",
                        categoryActive = true,
                    ),
                ),
            hasEffectiveRefundLink = false,
            restoreRejectionCode = restoreRejectionCode,
        )
}
