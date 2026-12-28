package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.AnnotationRequestId
import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetIdSource
import com.unifiedledger.application.BudgetRequestId
import com.unifiedledger.application.BudgetRequestIdSource
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogEntityIdSource
import com.unifiedledger.application.CatalogEntityIds
import com.unifiedledger.application.CatalogManagementRequestIdSource
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransactionNoteUpdateIdSource
import com.unifiedledger.application.ConfirmedTransactionNoteUpdateIds
import com.unifiedledger.application.ConfirmedTransactionNoteUpdateResult
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.EntryPinResult
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteConfirmedTransactionNoteUpdate
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionNoteUpdate
import com.unifiedledger.application.ImportCandidateDecision
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDecisionSnapshot
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateComparisonFingerprint
import com.unifiedledger.application.ImportDuplicateComparisonSnapshot
import com.unifiedledger.application.ImportDuplicateIntakeIds
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportIntakeSnapshot
import com.unifiedledger.application.ImportPaymentProfile
import com.unifiedledger.application.ImportPaymentVariant
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualExpenseCommitResolution
import com.unifiedledger.application.ManualExpenseRequestIdentity
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.MixedPaymentFlowFormalFactory
import com.unifiedledger.application.OrdinaryFlowFormalFactory
import com.unifiedledger.application.P408ConfirmLinkRequest
import com.unifiedledger.application.P408EvidenceProjectionPort
import com.unifiedledger.application.P408EvidenceResponsibility
import com.unifiedledger.application.P408Matcher
import com.unifiedledger.application.P408ReconciliationResult
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryOneTapReserveResult
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateSaveResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SPINE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.TransactionAnnotationRequest
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.application.TransactionVoidFactIdSource
import com.unifiedledger.application.TransactionVoidFactIds
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.application.annotationInputFingerprint
import com.unifiedledger.application.canonicalTransactionAnnotationSnapshot
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.ExactDecimalRate
import com.unifiedledger.domain.FormalTransaction
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSet
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.Transaction
import com.unifiedledger.domain.TransactionAnnotation
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionNoteUpdateIds
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.domain.encodeOriginalAmountCanonical
import kotlinx.datetime.YearMonth
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P7-08 08.D A04/A08 restore round-trip evidence (spec sections 4.3/6.1; plan :181 P706-A01
 * "往返逐 owner/稳定 ID 等价…不只数交易行" and :302/:307; the acceptance registration belongs to the
 * main agent — nothing here records a vector PASS). This class closes the two latest conditional-
 * admission rings of the restore whitelist: **R-221-2 (v34)** and the **R-218-3 chain's newest two
 * links (v33)**. v1/v32 and older rings stay registered to their original batches and are NOT
 * claimed here.
 *
 * The supply chain is the real one (BackupSnapshotDriverTest.kt:27 precedent): a seeded library
 * (catalog command receipt + multi-revision annotation history with its current pointer + a manual
 * expense request row carrying the annotation columns + a three-revision budget chain — two limit
 * revisions plus a CLOSED one — written through the real claim-first command port) is copied out
 * with `VACUUM INTO`, read back
 * through the isolated-strict-migration path, and compared TABLE BY TABLE, VALUE BY VALUE — every
 * 08.A owner table (the 11 tables D-218 §3 froze), the four `manual_*_request` annotation columns,
 * the receipt tables, the four 07.B budget tables, the six `catalog_*` owners, `posting_set`, the
 * P7-02 `entry_pin`/`counterparty` owners, the P7-05 void/restore audit owners, the P4 import
 * intake, duplicate-disposition, confirm-path (decision snapshot + confirmation), mixed-payment
 * group and matching/reconciliation owners, the note-update receipt
 * owners, and the base formal transaction/version/posting rows.
 * The budget leg supplies the "预算配置历史"
 * owner half of P706-A11 ("最终 schema 含预算配置历史及标签/商家注释历史…所有新增 owner 往返"); it
 * registers no vector PASS. Four legs (the fourth is the failed-migration rollback):
 *
 *  - (a) v35 direct: the snapshot's authoritative version equals the current schema
 *    (`needsMigration == false`) and the read-back is value-identical;
 *  - (b) v34 → v35 (the `34.sqm` edge): the manual_*_request annotation columns are NULL on the
 *    legacy rows (the frozen "no annotation" default) and every other owner row is value-identical;
 *  - (c) v33 → v35 (the full chain through `33.sqm` + `34.sqm`): the pre-v34 rows survive
 *    value-for-value and the 11 08.A tables land EMPTY (zero backfill).
 *
 * Budget tables exist from v33 onward (`32.sqm` is the v32 → v33 edge and neither `33.sqm` nor
 * `34.sqm` touches them), so every leg carries a seeded budget chain and compares it value-for-value.
 * Asserting them EMPTY on the v33 leg would be an "empty vs empty" vacuous claim, not evidence. Two
 * chains are seeded through the real claim-first command port: a TOTAL chain whose three revisions
 * end CLOSED (so both legal `budget_settings_history` row shapes — MONITORED with a non-null limit
 * and CLOSED with NULL — are covered) and an independent CATEGORY chain on the `cat-local` expense
 * leaf (two MONITORED revisions). The CATEGORY chain needs a bootstrapped `catalog_category` FK
 * target, so every stage first runs the real product catalog bootstrap with [restoreCatalogSeed];
 * that seed carries every id the fixture already references, because bootstrap fails closed on an
 * unresolved posting/manual reference (`SqlDelightCatalogStore.unresolvedReferences`).
 *
 * Contract honesty (R-221-3 precedent): the v34/v33 fixtures are reverse-engineered from the fresh
 * schema (DROP COLUMN / DROP TABLE), so the legs prove the `columnInfo` contract and VALUE
 * equivalence, NOT byte-equality with a real historical v34/v33 file.
 */
class P708RestoreRoundtripEquivalenceTest {
    private val ledgerId = "ledger-restore-roundtrip"

    /** Shared B13 fixture: the seeded annotation side row and the replay snapshot must encode identically. */
    private val annotatedOriginalAmountInfo =
        OriginalAmountInfo(
            originalAmount = Money.ofMinor(1_000L, CurrencyUnit("USD", 2)),
            sourceReportedSettlementAmount = Money.ofMinor(7_200L, CurrencyUnit("CNY", 2)),
            channel = "channel-a",
            quotedRate = ExactDecimalRate.parse("7.2"),
            quotedRateDirection = "1 USD = 7.2 CNY",
            source = OriginalAmountSource.USER_ENTERED,
            note = "travel",
            referenceId = "ref-a",
        )

    /** The 08.A owner tables (D-218 §3), compared value-for-value on every leg that has them. */
    private val annotationOwnerTables =
        listOf(
            "catalog_item_version",
            "catalog_tag",
            "catalog_merchant",
            "catalog_item_name_history",
            "catalog_item_command_request",
            "catalog_item_command_receipt",
            "transaction_annotation_revision",
            "transaction_annotation_tag",
            "transaction_annotation_current",
            "transaction_annotation_command_request",
            "transaction_annotation_command_receipt",
        )

    private val manualRequestTables =
        listOf(
            "manual_expense_request",
            "manual_income_request",
            "manual_transfer_request",
            "manual_lending_request",
        )

    /**
     * The base ledger owners the fixture seeds at every stage ([seedCurrentLibrary]): the formal
     * transactions, their versions, their postings and their current-version pointers. The fixture
     * seeds four such chains (the annotated expense, the void/restore target, the reconciliation
     * source and the note-update target). Neither `33.sqm` nor `34.sqm` touches these tables, so
     * every leg compares them.
     */
    private val preV34SurvivorTables =
        listOf("ledger_transaction", "transaction_version", "posting", "ledger_transaction_current_version")

    /**
     * The catalog and posting-set owners the fixture writes but the earlier comparisons never
     * covered (plan :181 P706-A01: the round-trip must be equal "逐 owner/稳定 ID", not just for the
     * annotation and budget families). Each of them is a stable-id owner the restore has to carry
     * value for value.
     *
     * Where the rows come from: the six `catalog_*` tables are written by the real product paths
     * the fixture already runs — [restoreCatalogSeed] through `SqlDelightCatalogStore.bootstrap`
     * writes `catalog_account`, `catalog_category`, `catalog_name_history` and `catalog_version`,
     * and [seedCatalogCommandChain] adds one accepted rename through the same claim-first port,
     * which writes `catalog_command_request`, `catalog_command_receipt` and one more name-history
     * revision. `posting_set` rows are hand-inserted once per seeded transaction chain
     * ([seedCurrentLibrary]).
     *
     * ONE exception, and it is a reconciliation-only row: [seedReconciliationSourceRows] hand-inserts
     * the single `catalog_account` row the widened reconciliation write face needs (P8-01b: the
     * section 2.1 composite mark). It carries no name history because the product path only creates
     * one for an account the user creates; the row exists to make that leg confirmable, and no
     * assertion in this class counts catalog name history for it.
     */
    private val catalogOwnerTables =
        listOf(
            "catalog_version",
            "catalog_account",
            "catalog_category",
            "catalog_name_history",
            "catalog_command_request",
            "catalog_command_receipt",
            "posting_set",
        )

    /**
     * The 07.B budget owner tables (P706-A11's "预算配置历史" half). `32.sqm` creates them on the
     * v32 → v33 edge, so they exist on EVERY leg seeded here; the restore must carry the whole
     * chain — config row, claim-first request, immutable settings history and receipt.
     */
    private val budgetOwnerTables =
        listOf(
            "budget_config",
            "budget_command_request",
            "budget_settings_history",
            "budget_command_receipt",
        )

    /**
     * The manual-expense confirmation receipt. The fixture writes it on EVERY leg (it shares the
     * `manual_expense_request` row, whose annotation columns `34.sqm` adds), and no later edge
     * touches the table, so it is compared on every leg rather than only the fresh one.
     */
    private val confirmedExpenseReceiptTables = listOf("confirmed_expense_receipt")

    /**
     * The P7-02 entry-preference and counterparty owners. `entry_pin` is the plan's `:181` "置顶"
     * half; the counterparty pair is the `对手方` family the same "往返逐 owner/稳定 ID 等价"
     * requirement covers (the :181 row itself does not enumerate it). `28.sqm` (v28 → v29) creates
     * all three and no later edge touches them, so they exist on every leg. Both families are
     * written through their real product ports ([seedEntryPreferenceAndCounterpartyChain]), not
     * hand-built.
     */
    private val preferenceAndCounterpartyTables =
        listOf("entry_pin", "counterparty", "counterparty_name_history")

    /**
     * The P7-05 void/restore audit owners (plan :181's "作废恢复历史"). `30.sqm` (v30 -> v31) creates
     * them and no later edge touches them, so they exist on every leg. The seeded chain appends a
     * void fact and a restore fact through the real use cases, so the history is two rows rather
     * than one current flag.
     */
    private val voidRestoreTables =
        listOf("transaction_void_request", "transaction_void_fact", "transaction_void_receipt")

    /**
     * The P4-08 matching/reconciliation owners (plan :181's "匹配/对账"). `22.sqm` creates the
     * link/reconciliation tables and `25.sqm` the evidence projection (which also rebuilds the link
     * and request-snapshot tables); neither `33.sqm` nor `34.sqm` touches any of them, so they are
     * compared on every leg. One confirmed link writes the evidence link, the posting reconciliation,
     * both histories, the request claim/snapshot and the receipt, plus the READY evidence projection
     * it materializes. This is the `confirmLink` write set; the family's
     * `reconciliation_correction_snapshot` belongs to the correction path, which this fixture does
     * not run.
     */
    private val reconciliationTables =
        listOf(
            "evidence_projection",
            "evidence_link",
            "evidence_link_history",
            "posting_reconciliation",
            "posting_reconciliation_history",
            "reconciliation_request",
            "reconciliation_request_snapshot",
            "reconciliation_receipt",
        )

    /**
     * The note-update receipt owners (plan :181's "回执" half). `2.sqm` creates both (v2 -> v3) and
     * `5.sqm` rebuilds them; neither `33.sqm` nor `34.sqm` touches them, so they are compared on
     * every leg. One accepted
     * note replacement writes one row in each. The sibling manual-create receipts (income, transfer,
     * lending) are NOT here: their ports write the annotation columns `34.sqm` adds, so they cannot
     * run below v35 in this fixture.
     */
    private val noteUpdateReceiptTables =
        listOf("transaction_note_update_request", "confirmed_transaction_note_update_receipt")

    /**
     * The P4 import intake owners (plan :181's "来源/候选"). Neither `33.sqm` nor `34.sqm` touches
     * them, so they are compared on every leg. The v1 ordinary intake ([seedImportIntakeChain])
     * writes all but `import_candidate_payment_profile`, which only a v3 record writes
     * ([seedPaymentProfileIntakeChain]); every entry is non-empty on every leg either way. The
     * confirm-side owners have their own family list ([importConfirmTables]):
     * [seedConfirmPathChains] confirms the candidates of the v1 and v3 intakes through the real
     * confirm port, so both rows exist on every leg too.
     */
    private val importIntakeTables =
        listOf(
            "import_request",
            "import_source_record",
            "import_evidence",
            "import_candidate",
            "import_candidate_requires_confirmation",
            "import_candidate_payment_profile",
            "import_candidate_status_history",
            "import_receipt",
        )

    /**
     * The confirm-path owners of the "来源/候选" family: the per-request decision snapshot and the
     * per-candidate confirmation row. Both are created by the base `Ledger.sq`
     * (`import_candidate_decision_snapshot` at Ledger.sq:8125, `import_confirmation` at
     * Ledger.sq:8181), and their only later edges are DROP-and-rebuild copies that predate v33:
     * `20.sqm` and `21.sqm` rebuild the snapshot with the from/to columns (20.sqm:88,
     * 21.sqm:147), `21.sqm` copies the confirmation unchanged (21.sqm:200), and `24.sqm`
     * rebuilds the snapshot with the
     * credit/mixed columns (24.sqm:151). A v33 source therefore already carries both tables in
     * their current shape, so like the intake owners they are compared on EVERY leg rather than
     * only the fresh one.
     *
     * Rows come from [seedConfirmPathChains], which runs the real product confirm port
     * ([SqlDelightImportSpineStore.commitOnce]) once per already-intaken candidate.
     */
    private val importConfirmTables =
        listOf("import_confirmation", "import_candidate_decision_snapshot")

    /**
     * The mixed-payment group owners the confirm path's v3 mixed leg writes: one group head and
     * its two funding legs (the frozen one-asset + one-liability shape the `mixed_payment_group`
     * guard trigger enforces). `24.sqm` creates both tables additively on the v24 -> v25 edge
     * (24.sqm:28 and 24.sqm:38), so a v33 source already carries them, and neither `33.sqm` nor
     * `34.sqm` touches them, so like [importConfirmTables] they are compared on EVERY leg. Rows
     * come from the real mixed confirm in [seedConfirmPathChains]
     * (SqlDelightImportSpineStore.kt:703/:712/:721) — no group or leg row is hand-inserted.
     */
    private val mixedPaymentGroupTables = listOf("mixed_payment_group", "mixed_payment_group_leg")

    /**
     * The P4 duplicate-disposition owners (plan :181's "重复处置"). A second intake whose business
     * tuple matches the first produces one duplicate candidate, and a review command appends the
     * decision; none of these tables is touched by `33.sqm`/`34.sqm`, so they are compared on every
     * leg.
     */
    private val duplicateReviewTables =
        listOf(
            "import_duplicate_candidate",
            "import_duplicate_status_history",
            "import_duplicate_review_request",
            "import_duplicate_review_snapshot",
            "import_duplicate_review_receipt",
        )

    /** B12 quick-entry template owners (43.sqm): one template and its durable one-tap intent. */
    private val quickEntryTemplateTables = listOf("quick_entry_template", "quick_entry_one_tap_intent")

    /** B13 original-currency annotation owner tables (44.sqm). */
    private val originalAmountOwnerTables =
        listOf("transaction_annotation_original_amount", "manual_create_request_original_amount")

    /**
     * B-14 recurring bill owner tables: plan/revision/occurrence rows plus the claim, match
     * candidate, active link, reminder, open draft, auto-post attempt and v48 supersession marker
     * (47.sqm) children. Seeded at the current schema only and compared value-for-value across the
     * VACUUM INTO snapshot roundtrip.
     */
    private val recurringBillOwnerTables =
        listOf(
            "recurring_bill_plan",
            "recurring_bill_plan_revision",
            "recurring_bill_occurrence",
            "recurring_bill_occurrence_claim",
            "recurring_bill_match_candidate",
            "recurring_bill_occurrence_link",
            "recurring_bill_reminder",
            "recurring_bill_draft",
            "recurring_bill_auto_post_attempt",
            "recurring_bill_occurrence_supersession",
        )

    // The two B16 ledger-scoped suggestion state owners (46.sqm).
    private val suggestionStateOwnerTables =
        listOf("suggestion_dismissal", "suggestion_dedupe_state")

    /**
     * Every owner table the fixture writes, compared with `SELECT *` on the leg whose source and
     * snapshot are both at the current schema (v35). One list keeps the legs from drifting apart.
     */
    private val currentSchemaOwnerTables =
        preV34SurvivorTables + annotationOwnerTables + manualRequestTables + budgetOwnerTables +
            catalogOwnerTables + confirmedExpenseReceiptTables + preferenceAndCounterpartyTables + voidRestoreTables +
            importIntakeTables + importConfirmTables + mixedPaymentGroupTables + duplicateReviewTables +
            reconciliationTables + noteUpdateReceiptTables + quickEntryTemplateTables + originalAmountOwnerTables +
            recurringBillOwnerTables + suggestionStateOwnerTables

    /**
     * The v34 and rollback owner set: everything in [currentSchemaOwnerTables] except the
     * `manual_*_request` tables. On those legs the source lacks the two annotation columns `34.sqm`
     * adds, so a `SELECT *` would compare different column counts; the legs compare
     * [manualRequestTables] separately on [commonManualExpenseColumns]. The 11 annotation tables DO
     * exist in a v34 source (`33.sqm` created them), so they stay in.
     */
    private val migratedOwnerTables =
        preV34SurvivorTables + annotationOwnerTables + budgetOwnerTables + catalogOwnerTables +
            confirmedExpenseReceiptTables + preferenceAndCounterpartyTables + voidRestoreTables + importIntakeTables +
            importConfirmTables + mixedPaymentGroupTables + duplicateReviewTables + reconciliationTables +
            noteUpdateReceiptTables

    /**
     * The v33 owner set. A Stage.V33 source has the 11 `08.A` annotation tables DROPPED
     * ([seedCurrentLibrary]), so they cannot be read from it at all; the leg instead proves they
     * land empty on the migrated copy and compares the remaining owners value-for-value.
     */
    private val preAnnotationEdgeOwnerTables =
        preV34SurvivorTables + budgetOwnerTables + catalogOwnerTables + confirmedExpenseReceiptTables +
            preferenceAndCounterpartyTables + voidRestoreTables + importIntakeTables + importConfirmTables +
            mixedPaymentGroupTables + duplicateReviewTables + reconciliationTables + noteUpdateReceiptTables

    /** The stable budget identity the seeded chain binds: two limit revisions then a CLOSED one. */
    private val budgetId = BudgetId("budget-roundtrip")

    /** The independent CATEGORY-scope chain: two MONITORED revisions on the `cat-local` leaf. */
    private val categoryBudgetId = BudgetId("budget-roundtrip-category")

    /** The stable expense leaf both the manual-expense row and the CATEGORY budget name. */
    private val categoryLocal = CategoryId("cat-local")

    /**
     * The manual_*_request columns shared by v34 and v35 shapes: the value comparison across the
     * `34.sqm` edge projects onto these (the edge ADDS the two annotation columns, so a `SELECT *`
     * would compare different column counts — the annotation columns are asserted NULL separately).
     */
    private val commonManualExpenseColumns =
        "ledger_id, request_id, amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, confirmation_marker"

    @Test
    fun aV35SnapshotReadsBackValueIdenticalWithoutMigration() {
        val dir = tempDir()
        val source = File(dir, "source.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V35)
            val snapshot = File(dir, "snapshot-v35")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            // Leg (a): the snapshot is already at the current schema — nothing to migrate.
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}").use { snapshotDriver ->
                assertEquals(LedgerDatabase.Schema.version, readAuthoritativeUserVersionOn(snapshotDriver))
                assertValueIdentical(
                    source.path,
                    snapshot.path,
                    currentSchemaOwnerTables,
                )
                suggestionStateOwnerTables.forEach { table ->
                    assertTrue(
                        countOn(snapshotDriver, "SELECT count(*) FROM $table") > 0L,
                        "$table must be seeded so the current-schema roundtrip is non-vacuous",
                    )
                }
                // The 08.D read path returns the whole history off the restored snapshot.
                val database = LedgerDatabase(snapshotDriver)
                val history =
                    SqlDelightTransactionAnnotationStore
                        .forPlatformConfiguredDatabase(database)
                        .loadHistory(LedgerId(ledgerId), TransactionId("tx-annotated"))
                assertEquals(listOf(1L, 2L), history!!.map { it.annotationRevision })
                assertEquals(listOf("tag-a"), history[0].tagIds.map { it.value })
                assertEquals("merchant-1", history[0].merchantId?.value)
                assertEquals(0, history[1].tagIds.size)
                // P706-A11's "预算配置历史" half: the restored snapshot must return the IMMUTABLE
                // revision chain, not merely the current config row. Revision 1's superseded limit
                // and the CLOSED revision's NULL limit surviving next to the current revision is
                // what proves the history crossed the roundtrip. Both legal row shapes of
                // budget_settings_history are covered (spec section 3.3: MONITORED carries a
                // non-null limit, CLOSED carries NULL — close appends, it never deletes).
                assertBothBudgetHistoriesReadBack(snapshotDriver)
                assertCatalogOwnersReadBackNonVacuously(snapshotDriver)
                assertConfirmPathOwnersReadBack(snapshotDriver)
                assertRecurringBillOwnersReadBack(snapshotDriver)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aV34SnapshotMigratesStrictlyAndReadsBackValueIdenticalWithNullAnnotationColumns() {
        val dir = tempDir()
        val source = File(dir, "source-v34.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V34)
            val snapshot = File(dir, "snapshot-v34")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", foreignKeyProperties()).use { isolated ->
                dropV37RefundOwner(isolated)
                dropD348EvidenceProbeIndex(isolated)
                dropD372ImportSession(isolated)
                val migrated = assertIs<StrictMigrationResult.Migrated>(migrateIsolatedSnapshotStrictlyOn(isolated, 34, setOf(1L, 31L, 32L, 33L, 34L, 35L)))
                assertEquals(34L, migrated.fromVersion)
                assertEquals(LedgerDatabase.Schema.version, migrated.targetVersion)
                // Every owner row survives value-for-value; the manual_expense_request legacy
                // row's annotation columns are NULL == the frozen "no annotation" default
                // (D-221 R2) and the three unseeded manual tables stay empty. `34.sqm` does not
                // touch the budget tables, so the seeded chain crosses this edge value-for-value.
                assertValueIdentical(
                    source.path,
                    snapshot.path,
                    migratedOwnerTables,
                ) { table ->
                    if (table == "import_source_record") v41ImportSourceColumns else null
                }
                assertBothBudgetHistoriesReadBack(isolated)
                assertCatalogOwnersReadBackNonVacuously(isolated)
                assertConfirmPathOwnersReadBack(isolated)
                recurringBillOwnerTables.forEach { table ->
                    assertEquals(
                        0L,
                        countOn(isolated, "SELECT count(*) FROM $table"),
                        "the additive edges create $table empty on a v34 -> v48 migration",
                    )
                }
                assertValueIdentical(
                    source.path,
                    snapshot.path,
                    manualRequestTables,
                ) { table -> if (table == "manual_expense_request") commonManualExpenseColumns else null }
                manualRequestTables.forEach { table ->
                    val expectedRows = if (table == "manual_expense_request") 1L else 0L
                    assertEquals(expectedRows, countOn(isolated, "SELECT count(*) FROM $table"), table)
                }
                assertEquals(
                    1L,
                    countOn(isolated, "SELECT count(*) FROM manual_expense_request WHERE annotation_tag_ids IS NULL AND annotation_merchant_id IS NULL"),
                    "the legacy row must read as the frozen no-annotation default",
                )
                originalAmountOwnerTables.forEach { table ->
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v34 -> v45 migration")
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aV33SnapshotMigratesThroughTheFullChainWithZeroBackfillAndSurvivingRows() {
        val dir = tempDir()
        val source = File(dir, "source-v33.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V33)
            val snapshot = File(dir, "snapshot-v33")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", foreignKeyProperties()).use { isolated ->
                dropV37RefundOwner(isolated)
                dropD348EvidenceProbeIndex(isolated)
                dropD372ImportSession(isolated)
                assertIs<StrictMigrationResult.Migrated>(migrateIsolatedSnapshotStrictlyOn(isolated, 33, setOf(1L, 31L, 32L, 33L)))
                // The 11 08.A tables land as the fresh schema (columnInfo contract) and EMPTY —
                // a purely additive chain never invents annotation rows (zero backfill).
                val fresh = Files.createTempFile("p708-roundtrip-fresh-", ".db")
                try {
                    JdbcSqliteDriver("jdbc:sqlite:${fresh.absolutePathString()}", foreignKeyProperties()).use { freshDriver ->
                        LedgerDatabase.Schema.create(freshDriver)
                        annotationOwnerTables.forEach { table ->
                            assertEquals(columnInfo(freshDriver, table), columnInfo(isolated, table), "$table fresh-vs-migrated columnInfo drift")
                            assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), table)
                        }
                        // The budget tables are NOT part of the zero-backfill claim: `32.sqm`
                        // created them on the v32 -> v33 edge and neither later edge touches
                        // them, so a v33 file ALREADY carries the seeded chain. Asserting them
                        // empty here would be an "empty vs empty" vacuous claim; the VALUES are
                        // compared below. Note the shape check below is a DRIFT GUARD only: the
                        // fixture builds these tables from the fresh schema (no edge re-creates
                        // them), unlike the 11 annotation tables that `33.sqm` really creates.
                        budgetOwnerTables.forEach { table ->
                            assertEquals(columnInfo(freshDriver, table), columnInfo(isolated, table), "$table fresh-vs-migrated columnInfo drift")
                        }
                    }
                } finally {
                    Files.deleteIfExists(fresh)
                }
                // The pre-v34 owner rows survive value-for-value through the whole chain (the
                // manual claim row projected onto its v33 columns — the edge added the two
                // annotation columns). The budget chain was already present at v33 and must
                // cross the untouched edges unchanged. The 11 annotation tables are deliberately
                // NOT in this list: a v33 source does not have them (see
                // [preAnnotationEdgeOwnerTables]).
                assertValueIdentical(source.path, snapshot.path, preAnnotationEdgeOwnerTables) { table ->
                    if (table == "import_source_record") v41ImportSourceColumns else null
                }
                // The migrated copy also READS BACK both immutable chains through the real store.
                assertBothBudgetHistoriesReadBack(isolated)
                assertCatalogOwnersReadBackNonVacuously(isolated)
                assertConfirmPathOwnersReadBack(isolated)
                // Non-vacuity guard for the budget leg: every seeded revision really is on the
                // migrated copy, so the comparison above compares data rather than two empty
                // results. Two chains: the TOTAL chain's three revisions (two limits plus the
                // close) and the CATEGORY chain's two MONITORED revisions. `commitOnce` writes
                // exactly one receipt and one request row per ACCEPTED command, so both tables
                // hold 5 too, and exactly two stable identities exist.
                assertEquals(
                    5L,
                    countOn(isolated, "SELECT count(*) FROM budget_settings_history"),
                    "both seeded budget chains must survive the chain",
                )
                assertEquals(
                    1L,
                    countOn(isolated, "SELECT count(*) FROM budget_settings_history WHERE status = 'CLOSED' AND limit_minor IS NULL"),
                    "the CLOSED NULL-limit row shape must survive the chain",
                )
                assertEquals(
                    5L,
                    countOn(isolated, "SELECT count(*) FROM budget_command_receipt"),
                    "the budget receipts must survive the chain",
                )
                assertEquals(
                    5L,
                    countOn(isolated, "SELECT count(*) FROM budget_command_request"),
                    "the claim-first request rows must survive the chain",
                )
                assertEquals(
                    2L,
                    countOn(isolated, "SELECT count(*) FROM budget_config"),
                    "each chain keeps exactly one stable budget identity",
                )
                // The CATEGORY-scope chain exists with its stable category attribution; without the
                // catalog bootstrap and the seeded category the FK could not even be written.
                assertEquals(
                    2L,
                    countOn(isolated, "SELECT count(*) FROM budget_settings_history WHERE scope_kind = 'CATEGORY'"),
                    "the CATEGORY chain's two revisions must survive",
                )
                assertEquals(
                    2L,
                    countOn(isolated, "SELECT count(*) FROM budget_settings_history WHERE scope_category_id = 'cat-local'"),
                    "the CATEGORY chain must stay bound to the stable category id",
                )
                assertEquals(
                    1L,
                    countOn(isolated, "SELECT count(*) FROM budget_config WHERE scope_kind = 'CATEGORY' AND scope_category_id = 'cat-local'"),
                    "the CATEGORY config row must keep its FK target",
                )
                assertValueIdentical(source.path, snapshot.path, listOf("manual_expense_request")) { commonManualExpenseColumns }
                originalAmountOwnerTables.forEach { table ->
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v33 -> v45 migration")
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * The owner tables the v41 leg seeds and compares: the v1 baseline chain [VERSION_ONE_STATEMENTS]
     * leaves on `ledger-a` (the rows the whole migration chain carries), one manual-expense chain
     * with its claim row and receipt, the four `catalog_*` owners the real bootstrap writes
     * (version, account, category, name history), the P4 import-intake owners, and — the reason this
     * leg exists — the `import_session` header with its `import_session_item` row, the only table
     * `41.sqm` touches.
     */
    private val v41OwnerTables =
        listOf(
            "ledger_transaction",
            "transaction_version",
            "posting_set",
            "posting",
            "ledger_transaction_current_version",
            "manual_expense_request",
            "confirmed_expense_receipt",
            "catalog_version",
            "catalog_account",
            "catalog_category",
            "catalog_name_history",
            "import_request",
            "import_source_record",
            "import_evidence",
            "import_candidate",
            "import_candidate_status_history",
            "import_receipt",
            "import_session",
            "import_session_item",
        )

    /**
     * The caller-supplied source versions the strict restore path admits for this leg: v1 (the
     * baseline) plus every ring from v31 up. `migrateIsolatedSnapshotStrictlyOn` refuses a version
     * outside the set BEFORE it migrates, so passing 41 with this exact set proves both halves of
     * the gate that the restore whitelist carries.
     */
    private val v41SupportedSourceVersions = setOf(1L, 31L, 32L, 33L, 34L, 35L, 36L, 37L, 38L, 39L, 40L, 41L, 42L, 43L, 44L, 45L, 46L, 47L)

    /**
     * The v41 projection of `import_source_record`: every column a genuine v41 file carries.
     * `42.sqm` appends five nullable readable columns, so a `SELECT *` comparison against the
     * un-migrated source would compare 19 values with 24. The added columns are asserted to be
     * NULL separately after the edge.
     */
    private val v41ImportSourceColumns =
        "ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, " +
            "contract_version, completeness, amount_minor, currency_code, currency_precision, occurred_at, " +
            "direction_token, status_token, funding_state, funding_rule_id, funding_rule_version, candidate_generated_at"

    /** The pick the v41 leg seeds: the session's own `input_ref`, shared with its source record. */
    private val v41SessionInputRef = "roundtrip-input"

    /**
     * P7-08 08.D A04, the v41 leg — the newest conditional-admission ring of the restore whitelist.
     *
     * The legs above stop at v33/v34, and this class registers only those two rings. The schema has
     * since reached v48 through the additive `41.sqm`–`47.sqm` edges, so the v41 ring needs the same evidence:
     * a library that carries real rows must cross the edge with every owner intact and every row
     * value-identical. Unlike those legs — which reverse-engineer an older file from the fresh
     * schema — this one builds a GENUINE v41 file: the v1 baseline DDL and its rows
     * ([VERSION_ONE_STATEMENTS]) migrated with `Schema.migrate(driver, 1, 41)` and stamped 41.
     *
     * Seeding into a v41 file is sound because `41.sqm` is pure additive: two BEFORE INSERT
     * triggers on `import_session_item` and nothing else — no table, column, index or row is
     * created, altered or dropped — so every statement the current product writers emit runs
     * unchanged on a v41 file. The seeded owners are the same named writes the other legs use: the
     * v1 baseline expense chain, one manual expense chain with its claim row and receipt, the four
     * `catalog_*` owners from the real bootstrap, one real import intake through
     * [seedImportIntakeChain], and one import session with one intaken item whose explicit
     * `selected_override` is recorded through the v41 selection port — exactly the row shape
     * `41.sqm`'s two guards read.
     *
     * The supply chain is the real restore chain: `VACUUM INTO` the seeded file, run the same
     * strict isolated migration the preflight runs (41 -> 48 through the `41.sqm`–`47.sqm` edges),
     * then assert the migrated outcome,
     * the three post-migration validations of 06.C section 6.4 (foreign keys, integrity, domain),
     * the user-checkable owner counts of 06.D section 5.5 field 6 and one row count per seeded
     * owner table — all against the SAME driver, sampled before and after the edge — and finally
     * compare every seeded row value against the un-migrated source file.
     */
    @Test
    fun aV41LibraryMigratesStrictlyAndKeepsEveryOwnerRow() {
        val dir = tempDir()
        val source = File(dir, "source-v41.db")
        val snapshot = File(dir, "snapshot-v41")
        try {
            seedV41Library("jdbc:sqlite:${source.path}")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", migrationSqliteProperties()).use { isolated ->
                // The copy is a GENUINE v41 file: stamped 41, carrying the `40.sqm` UPDATE guard
                // pair only, because `41.sqm`'s INSERT pair is the edge under test.
                assertEquals(41L, readAuthoritativeUserVersionOn(isolated), "the snapshot must be a genuine v41 file")
                assertEquals(2L, sessionItemGuardCountOn(isolated), "a v41 file carries the UPDATE guard pair only")
                assertEquals(0L, sessionItemInsertGuardCountOn(isolated), "the v42 INSERT pair must not exist yet")
                // The facts the post-migration assertions compare against, sampled on the SAME
                // driver before the edge: the three user-checkable owner counts (06.D section 5.5
                // field 6) and one row count per seeded owner table.
                val ownerCountsBefore = readOwnerCountsOn(isolated)
                assertEquals(19, v41OwnerTables.size, "the ownership sweep must cover every seeded owner table")
                val tableCountsBefore = v41OwnerTables.associateWith { table -> countOn(isolated, "SELECT count(*) FROM $table") }
                v41OwnerTables.forEach { table ->
                    assertTrue(tableCountsBefore.getValue(table) > 0L, "$table must carry seeded rows before the edge")
                }
                // The strict path migrates the v41 file onto the current schema and stamps it.
                assertEquals(
                    StrictMigrationResult.Migrated(41L, 48L),
                    migrateIsolatedSnapshotStrictlyOn(isolated, 41L, v41SupportedSourceVersions),
                    "the strict path must migrate the v41 snapshot onto the v48 schema through all additive edges",
                )
                assertEquals(48L, readAuthoritativeUserVersionOn(isolated), "the strict helper stamps the target version")
                // The edge's whole write surface is now present and nothing else moved: the guard
                // count is 2 -> 4 (the UPDATE pair stays, the INSERT pair lands).
                assertEquals(2L, sessionItemInsertGuardCountOn(isolated), "the v42 INSERT guard pair must land")
                assertEquals(4L, sessionItemGuardCountOn(isolated), "the edge adds exactly the INSERT pair")
                // The 06.C section 6.4 validations, in the order the restore preflight runs them.
                assertTrue(foreignKeyCheckOn(isolated).ok, "every seeded foreign key must still hold after the edge")
                assertEquals(
                    listOf("ok"),
                    readIntegrityCheckRowsOn(isolated),
                    "a healthy file reports PRAGMA integrity_check's single ok row, i.e. no findings",
                )
                val domain = validateDomainOn(isolated)
                assertTrue(domain.ok, "the domain validation must pass on the migrated copy")
                assertEquals(8, domain.formalTableCount, "the formal table surface must be complete")
                assertEquals(
                    2,
                    domain.ledgerIdentityCount,
                    "the v1 baseline ledger plus the seeded ledger, not a short-circuited probe",
                )
                assertEquals(0, domain.postingImbalanceCount, "every seeded posting set must still balance")
                // The owner counts a user verifies from their own knowledge are unchanged, and the
                // equality compares real counts (3 accounts, 2 categories, 2 transactions seeded).
                val ownerCountsAfter = readOwnerCountsOn(isolated)
                assertEquals(
                    ownerCountsBefore.accountsCount,
                    ownerCountsAfter.accountsCount,
                    "the account count must survive the edge",
                )
                assertEquals(
                    ownerCountsBefore.categoriesCount,
                    ownerCountsAfter.categoriesCount,
                    "the category count must survive the edge",
                )
                assertEquals(
                    ownerCountsBefore.transactionsCount,
                    ownerCountsAfter.transactionsCount,
                    "the transaction count must survive the edge",
                )
                assertEquals(3L, ownerCountsAfter.accountsCount, "the bootstrap's three accounts must cross the edge")
                assertEquals(2L, ownerCountsAfter.categoriesCount, "the bootstrap's two categories must cross the edge")
                assertEquals(2L, ownerCountsAfter.transactionsCount, "the baseline and manual chains must cross the edge")
                // No owner table gained or lost a row: the edge is DDL-only.
                v41OwnerTables.forEach { table ->
                    assertEquals(
                        tableCountsBefore.getValue(table),
                        countOn(isolated, "SELECT count(*) FROM $table"),
                        "$table row count moved across the v41 -> v48 migration chain",
                    )
                }
                // The session row itself: the intake default is still 1 and the explicit v41
                // override is still 0, so the guard's own input facts survived value for value.
                assertEquals(
                    listOf("1", "0"),
                    singleRowOn(
                        isolated,
                        2,
                        "SELECT selected, selected_override FROM import_session_item " +
                            "WHERE ledger_id = '$ledgerId' AND input_ref = '$v41SessionInputRef' AND record_ordinal = 0",
                    ),
                    "the stored selection and its explicit override must both survive the edge",
                )
                assertEquals(
                    1L,
                    countOn(
                        isolated,
                        "SELECT count(*) FROM import_session WHERE ledger_id = '$ledgerId' " +
                            "AND input_ref = '$v41SessionInputRef' AND format_id = 'wechat' AND session_origin = 'live_intake'",
                    ),
                    "the session header must survive with its live-intake provenance",
                )
                // `42.sqm` adds five nullable readable columns; the pre-existing source row keeps
                // them all NULL (the null carrier), never a fabricated text.
                assertEquals(
                    1L,
                    countOn(
                        isolated,
                        "SELECT count(*) FROM import_source_record WHERE ledger_id = '$ledgerId' " +
                            "AND counterparty_text IS NULL AND item_text IS NULL AND payment_method_text IS NULL " +
                            "AND remark_text IS NULL AND account_link_key IS NULL",
                    ),
                    "the additive readable columns stay NULL on a v41 row",
                )
                quickEntryTemplateTables.forEach { table ->
                    assertEquals(
                        0L,
                        countOn(isolated, "SELECT count(*) FROM $table"),
                        "$table must land empty on the v41 -> v45 chain",
                    )
                }
                originalAmountOwnerTables.forEach { table ->
                    assertEquals(
                        1L,
                        countOn(isolated, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'"),
                        "$table must be created by the 44 -> 45 edge",
                    )
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v41 -> v45 migration")
                }
            }
            // Value-for-value, not merely counts: every seeded row of every seeded owner reads back
            // identical from the un-migrated source file and the migrated snapshot.
            assertValueIdentical(source.path, snapshot.path, v41OwnerTables) { table ->
                if (table == "import_source_record") v41ImportSourceColumns else null
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * The genuine v43 ring: built through the real 1 -> 43 migration chain. v43 predates the B12
     * 43.sqm edge, so neither quick-entry table exists in the source. The strict 43 -> 44 edge
     * must create both tables empty and leave every seeded v43 owner row value-identical.
     */
    @Test
    fun aV43LibraryMigratesStrictlyAndAddsEmptyQuickEntryTables() {
        val dir = tempDir()
        val source = File(dir, "source-v43.db")
        val snapshot = File(dir, "snapshot-v43")
        try {
            seedV43Library("jdbc:sqlite:${source.path}")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                assertEquals(43L, readAuthoritativeUserVersionOn(sourceDriver), "the source must be a genuine v43 file")
                assertEquals(
                    0L,
                    countOn(
                        sourceDriver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "a genuine v43 file predates both B12 quick-entry tables",
                )
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", migrationSqliteProperties()).use { isolated ->
                assertEquals(43L, readAuthoritativeUserVersionOn(isolated))
                val before = v41OwnerTables.associateWith { countOn(isolated, "SELECT count(*) FROM $it") }
                assertEquals(
                    0L,
                    countOn(
                        isolated,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "the snapshot starts on the v43 schema",
                )
                assertEquals(
                    StrictMigrationResult.Migrated(43L, 48L),
                    migrateIsolatedSnapshotStrictlyOn(isolated, 43L, v41SupportedSourceVersions),
                    "the strict path must migrate a genuine v43 snapshot onto the v48 schema",
                )
                assertEquals(48L, readAuthoritativeUserVersionOn(isolated))
                assertTrue(foreignKeyCheckOn(isolated).ok, "every seeded v43 foreign key must still hold after the edge")
                assertEquals(listOf("ok"), readIntegrityCheckRowsOn(isolated), "the migrated v43 copy must pass integrity_check")
                quickEntryTemplateTables.forEach { table ->
                    assertEquals(
                        1L,
                        countOn(isolated, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'"),
                        "$table must be created by the 43 -> 44 edge",
                    )
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v43 -> v44 migration")
                }
                originalAmountOwnerTables.forEach { table ->
                    assertEquals(
                        1L,
                        countOn(isolated, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'"),
                        "$table must be created by the 44 -> 45 edge",
                    )
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v43 -> v45 migration")
                }
                v41OwnerTables.forEach { table ->
                    assertEquals(
                        before.getValue(table),
                        countOn(isolated, "SELECT count(*) FROM $table"),
                        "$table row count moved across the v43 -> v44 edge",
                    )
                }
            }
            assertValueIdentical(source.path, snapshot.path, v41OwnerTables) { table ->
                if (table == "import_source_record") v41ImportSourceColumns else null
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * The genuine v44 ring: seed a v43 file, run its real 43 -> 44 edge, then add the B12
     * template/intent chain and delete the template. A snapshot restored as v44 must recover
     * the deleted template's original request id and the whole frozen payload unchanged.
     */
    @Test
    fun aV44LibrarySnapshotRestoresDeletedTemplateRequestIdAndFrozenPayload() {
        val dir = tempDir()
        val source = File(dir, "source-v44.db")
        val snapshot = File(dir, "snapshot-v44")
        try {
            seedV44QuickEntryLibrary("jdbc:sqlite:${source.path}")
            val ledger = LedgerId(ledgerId)
            val request = RequestId("request-roundtrip")
            var sourceIntent: QuickEntryOneTapIntent? = null
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                assertEquals(44L, readAuthoritativeUserVersionOn(sourceDriver), "the source must be a genuine v44 file")
                assertEquals(
                    0L,
                    countOn(
                        sourceDriver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('transaction_annotation_original_amount', 'manual_create_request_original_amount')",
                    ),
                    "a genuine v44 file predates both B13 original-amount tables",
                )
                val sourceAdapter = SqlDelightQuickEntryTemplateAdapter(LedgerDatabase(sourceDriver))
                assertNull(sourceAdapter.findTemplate(ledger, "template-roundtrip"), "the template was deleted before the snapshot")
                val original = assertNotNull(sourceAdapter.findOneTapIntentByRequest(ledger, request))
                sourceIntent = original
                assertEquals("request-roundtrip", original.requestId.value)
                assertEquals("intent-roundtrip", original.intentId)
                assertEquals(QuickEntryKind.EXPENSE, original.entryKind)
                assertEquals(AccountId("asset-payment-local"), original.accountId)
                assertEquals(CategoryId("cat-local"), original.categoryId)
                assertEquals(3_580L, original.amountMinor)
                assertEquals("CNY", original.currencyCode)
                assertEquals("早餐", original.note)
                assertEquals(Instant.parse("2026-03-07T03:00:00Z"), original.occurredAt)
                assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, original.state)
                assertNull(original.resultingTransactionId)
                assertEquals(1, sourceAdapter.listUnresolvedOneTapIntents(ledger).size)
                assertEquals(0L, countOn(sourceDriver, "SELECT count(*) FROM quick_entry_template"))
                assertEquals(1L, countOn(sourceDriver, "SELECT count(*) FROM quick_entry_one_tap_intent"))
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", migrationSqliteProperties()).use { isolated ->
                assertEquals(44L, readAuthoritativeUserVersionOn(isolated))
                assertEquals(
                    StrictMigrationResult.Migrated(44L, LedgerDatabase.Schema.version),
                    migrateIsolatedSnapshotStrictlyOn(isolated, 44L, v41SupportedSourceVersions),
                    "the strict path must migrate a genuine v44 snapshot onto the v48 schema",
                )
                assertEquals(48L, readAuthoritativeUserVersionOn(isolated))
                originalAmountOwnerTables.forEach { table ->
                    assertEquals(
                        1L,
                        countOn(isolated, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'"),
                        "$table must be created by the 44 -> 45 edge",
                    )
                    assertEquals(0L, countOn(isolated, "SELECT count(*) FROM $table"), "$table must land empty on a v44 -> v45 migration")
                }
                val adapter = SqlDelightQuickEntryTemplateAdapter(LedgerDatabase(isolated))
                val recovered = assertNotNull(adapter.findOneTapIntentByRequest(ledger, request))
                assertEquals(assertNotNull(sourceIntent), recovered)
                assertEquals("request-roundtrip", recovered.requestId.value)
                assertEquals("intent-roundtrip", recovered.intentId)
                assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, recovered.state)
                assertNull(recovered.resultingTransactionId)
                assertEquals(listOf("intent-roundtrip"), adapter.listUnresolvedOneTapIntents(ledger).map { it.intentId })
                assertEquals(recovered, adapter.findUnresolvedOneTapIntentForTemplate(ledger, "template-roundtrip"))
                assertNull(adapter.findTemplate(ledger, "template-roundtrip"))
                assertEquals(0L, countOn(isolated, "SELECT count(*) FROM quick_entry_template"))
                assertEquals(1L, countOn(isolated, "SELECT count(*) FROM quick_entry_one_tap_intent"))
            }
            assertValueIdentical(source.path, snapshot.path, listOf("quick_entry_one_tap_intent"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aV44ToV45OriginalAmountMetadataRoundtripsValueIdentical() {
        val dir = tempDir()
        val v44 = File(dir, "source-v44-original.db")
        val migrated = File(dir, "migrated-v45.db")
        val snapshot = File(dir, "snapshot-v45.db")
        try {
            seedV44QuickEntryLibrary("jdbc:sqlite:${v44.path}")
            JdbcSqliteDriver("jdbc:sqlite:${v44.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, migrated.path)
            }
            val ledger = LedgerId(ledgerId)
            val transactionId = TransactionId("tx-annotated")
            val value =
                OriginalAmountInfo(
                    originalAmount = Money.ofMinor(1_000L, CurrencyUnit("USD", 2)),
                    sourceReportedSettlementAmount = Money.ofMinor(7_200L, CurrencyUnit("CNY", 2)),
                    channel = "channel-roundtrip",
                    quotedRate = ExactDecimalRate.parse("7.2"),
                    quotedRateDirection = "1 USD = 7.2 CNY",
                    source = OriginalAmountSource.USER_ENTERED,
                    note = "原币备注",
                    referenceId = "ref-roundtrip",
                )
            JdbcSqliteDriver("jdbc:sqlite:${migrated.path}", migrationSqliteProperties()).use { driver ->
                assertEquals(
                    StrictMigrationResult.Migrated(44L, 48L),
                    migrateIsolatedSnapshotStrictlyOn(driver, 44L, v41SupportedSourceVersions),
                    "the strict path must migrate a genuine v44 snapshot onto the v48 schema",
                )
                assertEquals(48L, readAuthoritativeUserVersionOn(driver))
                val database = LedgerDatabase(driver)
                val store = SqlDelightTransactionAnnotationStore(database, driver)
                val requestSnapshot = canonicalTransactionAnnotationSnapshot(transactionId, emptyList(), null, value)
                val request =
                    TransactionAnnotationRequest(
                        ledgerId = ledger,
                        requestId = AnnotationRequestId("annot-b13-roundtrip"),
                        transactionId = transactionId,
                        tagIds = emptyList(),
                        merchantId = null,
                        expectedAnnotationRevision = 0L,
                        expectedCurrentVersionId = TransactionVersionId("tx-annotated-version-1"),
                        requestSnapshot = requestSnapshot,
                        inputFingerprint = annotationInputFingerprint(requestSnapshot),
                        createdAt = Instant.parse("2026-04-01T03:00:00Z"),
                        originalAmountInfo = value,
                    )
                val committed =
                    store.commitOnce(request) {
                        DomainResult.Success(TransactionAnnotation(emptyList(), null, value))
                    }
                assertIs<TransactionAnnotationResult.Accepted>(committed)
                // Exercise the REAL manual-create commit path instead of manually seeding the
                // replay side row: a non-null original amount must be persisted by the product
                // writer into both the annotation owner table and the manual-create oracle.
                val manualIdentity = ManualExpenseRequestIdentity(ledger, RequestId("req-original-roundtrip"))
                val manualSnapshot =
                    ManualExpenseRequestSnapshot(
                        ledgerId = ledger,
                        amount = Money.ofMinor(4_200L, CurrencyUnit("CNY", 2)),
                        categoryId = categoryLocal,
                        paymentAccountId = AccountId("asset-payment-local"),
                        occurredAt = Instant.parse("2026-03-06T02:00:00Z"),
                        note = "dinner",
                        originalAmountInfo = value,
                    )
                assertIs<ConfirmedManualExpenseResult.Created>(
                    SqlDelightConfirmedManualExpenseCommitPort(database, driver).commitOnce(
                        manualIdentity,
                        manualSnapshot,
                        Instant.parse("2026-03-06T03:00:00Z"),
                    ) { DomainResult.Success(unknownManualExpenseCommit()) },
                )
                assertEquals(
                    1L,
                    countOn(
                        driver,
                        "SELECT count(*) FROM manual_create_request_original_amount WHERE ledger_id = '$ledgerId' " +
                            "AND request_kind = 'EXPENSE' AND request_id = 'req-original-roundtrip' " +
                            "AND original_amount_canonical = '${checkNotNull(encodeOriginalAmountCanonical(value))}'",
                    ),
                    "the real manual-create port must write the replay side row with the canonical original amount",
                )
                assertEquals(value, store.load(ledger, transactionId)?.originalAmountInfo)
                assertEquals(value, store.load(ledger, TransactionId("tx-unknown"))?.originalAmountInfo)
                assertEquals(listOf(value), store.loadHistory(ledger, transactionId).orEmpty().mapNotNull { it.originalAmountInfo })
                assertEquals(
                    listOf(value),
                    store.loadHistory(ledger, TransactionId("tx-unknown")).orEmpty().mapNotNull { it.originalAmountInfo },
                )
            }
            JdbcSqliteDriver("jdbc:sqlite:${migrated.path}").use { migratedDriver ->
                runSnapshotIntoOn(migratedDriver, snapshot.path)
            }
            assertValueIdentical(migrated.path, snapshot.path, originalAmountOwnerTables)
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}").use { snapshotDriver ->
                assertEquals(LedgerDatabase.Schema.version, readAuthoritativeUserVersionOn(snapshotDriver))
                val store = SqlDelightTransactionAnnotationStore.forPlatformConfiguredDatabase(LedgerDatabase(snapshotDriver))
                val loaded = assertNotNull(store.load(ledger, transactionId))
                val info = assertNotNull(loaded.originalAmountInfo)
                assertEquals(1_000L, info.originalAmount.minorUnits)
                assertEquals("USD", info.originalAmount.currency.code)
                assertEquals(7_200L, info.sourceReportedSettlementAmount?.minorUnits)
                assertEquals("channel-roundtrip", info.channel)
                assertEquals(ExactDecimalRate.parse("7.2"), info.quotedRate)
                assertEquals("1 USD = 7.2 CNY", info.quotedRateDirection)
                assertEquals("ref-roundtrip", info.referenceId)
                assertEquals(listOf(info), store.loadHistory(ledger, transactionId).orEmpty().mapNotNull { it.originalAmountInfo })
                val recoveredManual = assertNotNull(store.load(ledger, TransactionId("tx-unknown")))
                assertEquals(info, recoveredManual.originalAmountInfo)
                assertEquals(
                    listOf(info),
                    store.loadHistory(ledger, TransactionId("tx-unknown")).orEmpty().mapNotNull { it.originalAmountInfo },
                )
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aFailedMigrationLeavesTheSnapshotUntouched() {
        val dir = tempDir()
        val source = File(dir, "source-v34-rollback.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V34)
            val snapshot = File(dir, "snapshot-v34-rollback")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            // Occupy the late sentinel so the migration aborts inside its outer transaction.
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", foreignKeyProperties()).use { isolated ->
                dropV37RefundOwner(isolated)
                dropD348EvidenceProbeIndex(isolated)
                isolated.execute(null, "CREATE TABLE manual_annotation_v35_late_sentinel (ok INTEGER NOT NULL CHECK (ok = 1))", 0)
                assertIs<StrictMigrationResult.Failed>(migrateIsolatedSnapshotStrictlyOn(isolated, 34, setOf(34L)))
                assertEquals(34L, readAuthoritativeUserVersionOn(isolated))
            }
            // The failed migration left the snapshot's DATA untouched: the owner tables still
            // read value-for-value against the source library (the isolation guard's round-trip
            // side: a failed restore must never damage the source snapshot). The byte-level claim
            // is NOT asserted: the sentinel tamper above is a deliberate write to this copy.
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}").use { reopened ->
                assertEquals(34L, readAuthoritativeUserVersionOn(reopened))
                assertValueIdentical(
                    source.path,
                    snapshot.path,
                    migratedOwnerTables,
                )
                assertCatalogOwnersReadBackNonVacuously(reopened)
                assertConfirmPathOwnersReadBack(reopened)
                assertValueIdentical(source.path, snapshot.path, manualRequestTables) { table ->
                    if (table == "manual_expense_request") commonManualExpenseColumns else null
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * P706-A08 restore-then-replay idempotency (plan :188 "恢复库已有提交回执，重放同请求" — a restored
     * library already carries the committed receipts, so replaying the same request returns the
     * original result and adds zero formal economic effect; D-239 item 4 registered this vector as
     * missing evidence, and D-249 item 2 is the JVM-dimension adjudication precedent for the
     * restore/round-trip family). Both real commit ports replay against ONE restored graph: the
     * manual-expense port replays the seeded `req-annotated` request, and the import spine replays
     * both seeded confirm requests ([seedConfirmPathChains], whose write surface spans the
     * confirm-path owners and the mixed-payment group owners of D-248).
     *
     * Three replay propositions are deliberately NOT conflated here. Same-active-database replay
     * is `ConfirmedManualExpenseIdempotencyTest`'s subject (ledger-application) and is not
     * re-proven. The manual-expense port's restore leg (real commit → `VACUUM INTO` → replay on a
     * new file identity) is already delivered by SqlDelightConfirmedManualExpenseCommitPortTest on
     * a minimal expense-only fixture; what this test adds is the same replay on the FULL
     * owner-surface fixture of this class — where the restored graph carries every other owner
     * family alongside the receipt — plus the import-confirm leg, which that class never
     * exercises. The replay itself is the receipt path, not re-creation: both ports resolve the
     * existing request because the claim INSERT does not take effect, then compare the stored
     * request state against the replayed snapshot (SqlDelightConfirmedManualExpenseCommitPort's
     * `resolveExisting`; SqlDelightImportSpineStore's `resolveConfirm`).
     */
    @Test
    fun aReplayOfTheRealCommitPortsAfterRestoreReturnsTheOriginalResultsWithZeroNewEffects() {
        val dir = tempDir()
        val source = File(dir, "source-replay.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V35)
            val snapshot = File(dir, "snapshot-replay")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", foreignKeyProperties()).use { restored ->
                val database = LedgerDatabase(restored)
                // Non-vacuity baseline, read off the restored graph BEFORE any replay: the six
                // replay-facing tables must already hold their seeded rows, and the five formal
                // tables their seeded totals, so the post-replay comparison below compares real
                // data rather than two empty graphs.
                val formalCountTables =
                    listOf(
                        "ledger_transaction",
                        "transaction_version",
                        "posting_set",
                        "posting",
                        "ledger_transaction_current_version",
                    )
                val replayFacingCountTables =
                    listOf(
                        "manual_expense_request",
                        "confirmed_expense_receipt",
                        "import_confirmation",
                        "import_candidate_decision_snapshot",
                        "mixed_payment_group",
                        "mixed_payment_group_leg",
                    )

                fun restoredCount(table: String): Long = countOn(restored, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'")

                val seededCountTables = formalCountTables + replayFacingCountTables
                val beforeReplay = seededCountTables.associateWith { table -> restoredCount(table) }
                assertEquals(
                    mapOf(
                        "ledger_transaction" to 6L,
                        "transaction_version" to 7L,
                        "posting_set" to 6L,
                        "posting" to 12L,
                        "ledger_transaction_current_version" to 6L,
                        "manual_expense_request" to 1L,
                        "confirmed_expense_receipt" to 1L,
                        "import_confirmation" to 2L,
                        "import_candidate_decision_snapshot" to 2L,
                        "mixed_payment_group" to 1L,
                        "mixed_payment_group_leg" to 2L,
                    ),
                    beforeReplay,
                    "the restored graph must carry exactly the seeded rows the replays answer from",
                )

                // Leg 1 — the manual-expense port replays the seeded request identity. The replay
                // snapshot mirrors the hand-inserted `req-annotated` row value for value, including
                // its seeded tag/merchant annotation in the canonical D-221 encoding and its seeded
                // original-amount side row in the canonical B13 encoding the replay matcher compares;
                // the creation callback below is the counter an equivalent
                // replay must never invoke.
                var creationCallbackCount = 0
                val replayedManualExpense =
                    SqlDelightConfirmedManualExpenseCommitPort(database, restored).commitOnce(
                        ManualExpenseRequestIdentity(LedgerId(ledgerId), RequestId("req-annotated")),
                        ManualExpenseRequestSnapshot(
                            ledgerId = LedgerId(ledgerId),
                            amount = Money.ofMinor(3_580, CurrencyUnit("CNY", 2)),
                            categoryId = categoryLocal,
                            paymentAccountId = AccountId("asset-payment-local"),
                            occurredAt = Instant.parse("2026-03-05T02:00:00Z"),
                            note = "lunch",
                            tagIds = setOf(TagId("tag-a")),
                            merchantId = MerchantId("merchant-1"),
                            originalAmountInfo = annotatedOriginalAmountInfo,
                        ),
                        // The write-path annotation instant never participates in replay (D-221 R-4).
                        Instant.parse("2026-03-05T03:00:00Z"),
                    ) {
                        creationCallbackCount += 1
                        DomainResult.Success(replayedManualExpenseCommit())
                    }
                assertEquals(0, creationCallbackCount, "an equivalent replay must not re-run the creation callback")
                assertEquals(
                    ConfirmedManualExpenseResult.NoChange(
                        ConfirmedExpenseReceipt(
                            confirmationId = ConfirmationId("confirmation-tx-annotated"),
                            transactionId = TransactionId("tx-annotated"),
                        ),
                    ),
                    replayedManualExpense,
                    "the manual-expense replay must answer from the seeded receipt",
                )
                assertEquals(
                    listOf("tag-a", "merchant-1"),
                    singleRowOn(
                        restored,
                        2,
                        "SELECT annotation_tag_ids, annotation_merchant_id FROM manual_expense_request " +
                            "WHERE ledger_id = '$ledgerId' AND request_id = 'req-annotated'",
                    ),
                    "the replayed claim must not rewrite the canonical annotation columns",
                )

                // Leg 2 — the import spine replays both seeded confirm requests on the restored
                // graph. The replay snapshots mirror the seeded confirms value for value; the id
                // allocation and formal-transaction callbacks are unreachable on the receipt path,
                // so a replay that ever reaches them fails the test here instead of writing.
                val catalog =
                    requireNotNull(SqlDelightCatalogStore(database, restored).loadCurrent(LedgerId(ledgerId))) {
                        "the restored catalog must load before the confirm replays run"
                    }
                val spine = SqlDelightImportSpineStore(database, restored)
                val ordinaryReplay =
                    spine.commitOnce(
                        identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-confirm-roundtrip")),
                        snapshot =
                            ImportCandidateDecisionSnapshot(
                                candidateId = ImportCandidateId("import-candidate-roundtrip"),
                                decision = ImportCandidateDecision.CONFIRM,
                                expectedContentHash =
                                    ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, importRoundtripFacts),
                                explicitConfirmedAt = "2026-03-07T03:00:00+08:00",
                                confirmDecisionFields =
                                    ImportConfirmDecisionFields.OrdinaryFlow(
                                        categoryId = categoryLocal,
                                        fundingAccountId = AccountId("asset-payment-local"),
                                    ),
                            ),
                        allocateIds = { error("a replayed confirm must not allocate ids") },
                        catalog = catalog,
                        createFormalTransaction = { _, _ -> error("a replayed confirm must not create a formal transaction") },
                    )
                assertIs<ImportCandidateDecisionResult.NoChange>(ordinaryReplay)
                assertEquals(SPINE_NO_CHANGE_REASON_CODE, ordinaryReplay.reasonCode, "the replay reason code is frozen")
                assertEquals(
                    "import-confirmation-roundtrip",
                    ordinaryReplay.receipt.confirmationId?.value,
                    "the ordinary replay must answer from its original confirmation",
                )
                val mixedReplay =
                    spine.commitOnce(
                        identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-confirm-mixed-payment")),
                        snapshot =
                            ImportCandidateDecisionSnapshot(
                                candidateId = ImportCandidateId("import-candidate-mixed-payment"),
                                decision = ImportCandidateDecision.CONFIRM,
                                expectedContentHash =
                                    ImportContentFingerprint()
                                        .digest(ImportRecordKind.MIXED_PAYMENT_SOURCE, importMixedPaymentFacts, importMixedPaymentProfile),
                                explicitConfirmedAt = "2026-03-11T03:00:00+08:00",
                                confirmDecisionFields =
                                    ImportConfirmDecisionFields.MixedPaymentFlow(
                                        categoryId = categoryLocal,
                                        assetAccountId = AccountId("asset-payment-local"),
                                        creditLiabilityAccountId = AccountId("liability-credit-roundtrip"),
                                        assetLegMinor = 3_000L,
                                        creditLegMinor = 2_600L,
                                    ),
                            ),
                        allocateIds = { error("a replayed confirm must not allocate ids") },
                        catalog = catalog,
                        createFormalTransaction = { _, _ -> error("a replayed confirm must not create a formal transaction") },
                    )
                assertIs<ImportCandidateDecisionResult.NoChange>(mixedReplay)
                assertEquals(SPINE_NO_CHANGE_REASON_CODE, mixedReplay.reasonCode, "the replay reason code is frozen")
                assertEquals(
                    "import-confirmation-mixed-payment",
                    mixedReplay.receipt.confirmationId?.value,
                    "the mixed-payment replay must answer from its original confirmation",
                )

                // Zero new economic effect from all three replays: every counted table still holds
                // exactly its pre-replay (seeded) row count — no new transaction, version, posting
                // set, posting, current-version pointer, request, receipt, confirmation, decision
                // snapshot, mixed-payment group head or funding leg.
                seededCountTables.forEach { table ->
                    assertEquals(beforeReplay.getValue(table), restoredCount(table), "$table must gain no row from a replayed request")
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * P706-A07's second half (plan :187 "…原 Unknown 可确定解析"; D-239 item 4 registered the gap:
     * the proposition was proven only on the REOPEN path by
     * [P708UnknownReopenAnnotationReplayTest], never on the restore path; the acceptance
     * registration belongs to the main agent — nothing here records a vector PASS). The reopen-path
     * resolution stays that class's subject and is NOT re-proven here. This test constructs the same
     * Unknown state — a commit that has landed through the real claim-first port while the caller
     * "crashes" before observing the outcome — on the seeded v35 source library, carries it through
     * the real `VACUUM INTO` snapshot/restore into a new graph, and resolves it THERE:
     *
     *  - the typed resolver ([ResolveManualExpenseCommitStatus]) answers `MatchingReceipt` with the
     *    ORIGINAL receipt, and a snapshot differing only in its annotation fields stays a typed
     *    `SnapshotConflict` — the association participates in the resolution identity after a
     *    restore exactly as after a reopen, because the read adapter decodes the
     *    `manual_expense_request` annotation columns into the compared snapshot;
     *  - a same-request replay through the real port returns `NoChange` with the original receipt
     *    and never re-runs the creation callback;
     *  - zero new economic effect: every owner table the resolution could touch keeps exactly its
     *    restored row count;
     *  - annotation consistency along the reopen precedent: the single revision the commit's
     *    same-transaction annotation append wrote survives with `observed_transaction_version_id`
     *    equal to the created version id, its tag association and current pointer intact.
     *
     * The manual-expense port is the representative kind (its resolver offers the typed resolution
     * shape, and the four manual ports share the claim-first annotation append seam). The v35 direct
     * leg ONLY: the manual commit ports write the `manual_*_request` annotation columns and the
     * annotation aggregate unconditionally — even for an empty association — so a commit cannot run
     * against a v34/v33 source in this fixture (`34.sqm` adds the columns, `33.sqm` creates the
     * aggregate tables); the migration legs stay covered by the four value-equivalence tests above.
     */
    @Test
    fun theUnknownManualExpenseCommitResolvesToTheOriginalReceiptOnTheRestoredGraph() {
        val dir = tempDir()
        val source = File(dir, "source-unknown.db")
        try {
            seedCurrentLibrary("jdbc:sqlite:${source.path}", Stage.V35)
            // The Unknown state: the commit lands, the caller never observes the outcome.
            val identity = ManualExpenseRequestIdentity(LedgerId(ledgerId), RequestId("req-unknown-restored"))
            val restoredOriginalAmount =
                OriginalAmountInfo(
                    originalAmount = Money.ofMinor(1_000L, CurrencyUnit("USD", 2)),
                    sourceReportedSettlementAmount = Money.ofMinor(7_200L, CurrencyUnit("CNY", 2)),
                    channel = "channel-a",
                    quotedRate = ExactDecimalRate.parse("7.2"),
                    quotedRateDirection = "1 USD = 7.2 CNY",
                    source = OriginalAmountSource.USER_ENTERED,
                    note = "travel",
                    referenceId = "ref-a",
                )
            val unknownSnapshot =
                ManualExpenseRequestSnapshot(
                    ledgerId = LedgerId(ledgerId),
                    amount = Money.ofMinor(4_200, CurrencyUnit("CNY", 2)),
                    categoryId = categoryLocal,
                    paymentAccountId = AccountId("asset-payment-local"),
                    occurredAt = Instant.parse("2026-03-06T02:00:00Z"),
                    note = "dinner",
                    tagIds = setOf(TagId("tag-a")),
                    merchantId = MerchantId("merchant-1"),
                    originalAmountInfo = restoredOriginalAmount,
                )
            val createdReceipt: ConfirmedExpenseReceipt
            JdbcSqliteDriver("jdbc:sqlite:${source.path}", foreignKeyProperties()).use { sourceDriver ->
                val created =
                    assertIs<ConfirmedManualExpenseResult.Created>(
                        SqlDelightConfirmedManualExpenseCommitPort(LedgerDatabase(sourceDriver), sourceDriver).commitOnce(
                            identity,
                            unknownSnapshot,
                            // The write-path annotation instant never participates in replay (D-221 R-4).
                            Instant.parse("2026-03-06T03:00:00Z"),
                        ) { DomainResult.Success(unknownManualExpenseCommit()) },
                    )
                createdReceipt = created.receipt
            }
            val snapshot = File(dir, "snapshot-unknown")
            JdbcSqliteDriver("jdbc:sqlite:${source.path}").use { sourceDriver ->
                runSnapshotIntoOn(sourceDriver, snapshot.path)
            }
            JdbcSqliteDriver("jdbc:sqlite:${snapshot.path}", foreignKeyProperties()).use { restored ->
                assertEquals(LedgerDatabase.Schema.version, readAuthoritativeUserVersionOn(restored))
                val database = LedgerDatabase(restored)

                fun restoredCount(table: String): Long = countOn(restored, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'")

                // Non-vacuity baseline, read off the restored graph BEFORE any resolution: the
                // Unknown commit's rows must already BE on the restored graph (its formal chain,
                // claim row, receipt and annotation aggregate), so the post-resolution comparison
                // below compares real data rather than two empty graphs.
                val resolutionFacingCountTables =
                    listOf(
                        "ledger_transaction",
                        "transaction_version",
                        "posting_set",
                        "posting",
                        "ledger_transaction_current_version",
                        "manual_expense_request",
                        "confirmed_expense_receipt",
                        "transaction_annotation_revision",
                        "transaction_annotation_tag",
                        "transaction_annotation_current",
                        "transaction_annotation_command_request",
                        "transaction_annotation_command_receipt",
                        "transaction_annotation_original_amount",
                        "manual_create_request_original_amount",
                    )
                val beforeResolution = resolutionFacingCountTables.associateWith { table -> restoredCount(table) }
                assertEquals(
                    mapOf(
                        "ledger_transaction" to 7L,
                        "transaction_version" to 8L,
                        "posting_set" to 7L,
                        "posting" to 14L,
                        "ledger_transaction_current_version" to 7L,
                        "manual_expense_request" to 2L,
                        "confirmed_expense_receipt" to 2L,
                        "transaction_annotation_revision" to 3L,
                        "transaction_annotation_tag" to 2L,
                        "transaction_annotation_current" to 2L,
                        "transaction_annotation_command_request" to 1L,
                        "transaction_annotation_command_receipt" to 1L,
                        "transaction_annotation_original_amount" to 3L,
                        "manual_create_request_original_amount" to 2L,
                    ),
                    beforeResolution,
                    "the restored graph must already carry the committed-but-unobserved Unknown request",
                )

                // Deterministic resolution: the persisted record matches the attempted snapshot
                // field for field, so the resolver answers with the ORIGINAL receipt.
                val resolver = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database))
                val matched =
                    assertIs<ManualExpenseCommitResolution.MatchingReceipt>(
                        resolver.resolve(LedgerId(ledgerId), identity.requestId, unknownSnapshot),
                    )
                assertEquals(createdReceipt, matched.receipt, "the restored resolution must answer with the original receipt")
                // A snapshot differing ONLY in the annotation fields is a conflict, never a match:
                // the annotation columns participate in the unknown-resolution identity after the
                // restore exactly as after a reopen.
                assertIs<ManualExpenseCommitResolution.SnapshotConflict>(
                    resolver.resolve(LedgerId(ledgerId), identity.requestId, unknownSnapshot.copy(tagIds = emptySet())),
                )
                assertIs<ManualExpenseCommitResolution.SnapshotConflict>(
                    resolver.resolve(LedgerId(ledgerId), identity.requestId, unknownSnapshot.copy(merchantId = null)),
                )
                assertIs<ManualExpenseCommitResolution.SnapshotConflict>(
                    resolver.resolve(
                        LedgerId(ledgerId),
                        identity.requestId,
                        unknownSnapshot.copy(originalAmountInfo = restoredOriginalAmount.copy(note = "different")),
                    ),
                )

                // The only legal action for the recovered caller: replay the SAME request — the
                // original receipt with zero new writes.
                var creationCallbackCount = 0
                val replayed =
                    assertIs<ConfirmedManualExpenseResult.NoChange>(
                        SqlDelightConfirmedManualExpenseCommitPort(database, restored).commitOnce(
                            identity,
                            unknownSnapshot,
                            Instant.parse("2026-03-06T03:00:00Z"),
                        ) {
                            creationCallbackCount += 1
                            error("a replayed Unknown request must not re-run the creation callback")
                        },
                    )
                assertEquals(0, creationCallbackCount, "an equivalent replay must not re-run the creation callback")
                assertEquals(createdReceipt, replayed.receipt, "the replay must answer from the restored receipt")

                // Zero new economic effect from the whole post-restore resolution: every counted
                // table still holds exactly its pre-resolution (restored) row count — no new
                // transaction, version, posting set, posting, current-version pointer, request,
                // receipt or annotation row.
                resolutionFacingCountTables.forEach { table ->
                    assertEquals(
                        beforeResolution.getValue(table),
                        restoredCount(table),
                        "$table must gain no row from the post-restore Unknown resolution",
                    )
                }

                // Annotation consistency along the reopen precedent: the single revision the same
                // transaction created survives the restore with its observation pinned to the
                // created version id, its tag association and its current pointer intact.
                assertEquals(
                    1L,
                    countOn(
                        restored,
                        "SELECT count(*) FROM transaction_annotation_revision WHERE ledger_id = '$ledgerId' " +
                            "AND observed_transaction_version_id = 'tx-unknown-version-1' AND merchant_id = 'merchant-1'",
                    ),
                    "the restored annotation revision must observe exactly the version the same commit created",
                )
                assertEquals(
                    1L,
                    countOn(
                        restored,
                        "SELECT count(*) FROM transaction_annotation_tag WHERE ledger_id = '$ledgerId' " +
                            "AND transaction_id = 'tx-unknown' AND tag_id = 'tag-a'",
                    ),
                    "the restored tag association must stay bound to the committed revision",
                )
                assertEquals(
                    1L,
                    countOn(
                        restored,
                        "SELECT count(*) FROM transaction_annotation_current WHERE ledger_id = '$ledgerId' " +
                            "AND transaction_id = 'tx-unknown' AND annotation_revision = 1",
                    ),
                    "the restored current pointer must name the commit's single annotation revision",
                )
                val restoredStore = SqlDelightTransactionAnnotationStore.forPlatformConfiguredDatabase(database)
                val restoredAnnotation = assertNotNull(restoredStore.load(LedgerId(ledgerId), TransactionId("tx-unknown")))
                assertEquals(
                    restoredOriginalAmount,
                    restoredAnnotation.originalAmountInfo,
                    "the real manual-create path must persist the original amount through snapshot and restore",
                )
                assertEquals(
                    1L,
                    countOn(
                        restored,
                        "SELECT count(*) FROM manual_create_request_original_amount WHERE ledger_id = '$ledgerId' " +
                            "AND request_kind = 'EXPENSE' AND request_id = 'req-unknown-restored' " +
                            "AND original_amount_canonical = '${checkNotNull(encodeOriginalAmountCanonical(restoredOriginalAmount))}'",
                    ),
                    "the real manual-create replay side row must carry the canonical original amount after restore",
                )
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------ seeding

    private enum class Stage {
        /** Fresh current schema. */
        V35,

        /** Current schema minus the four manual_*_request annotation columns. */
        V34,

        /** v34 minus the 11 08.A owner tables. */
        V33,
    }

    /**
     * Seeds one anonymous library at [stage]: a manual expense chain + its claim row and receipt
     * (with the annotation columns at v35 only), the tag catalog with its command receipt plus a
     * two-revision annotation history with its current pointer (at v34/v35 only), and — at EVERY
     * stage — the product catalog bootstrap, the catalog command and P7-02 preference/counterparty
     * chains, the P7-05 void/restore audit chain ([seedVoidRestoreChain]), one import intake
     * plus its duplicate review ([seedImportIntakeChain]/[seedDuplicateReviewChain]), one confirmed
     * reconciliation link ([seedReconciliationChain]), one note replacement ([seedNoteUpdateChain]),
     * one confirm per already-intaken candidate ([seedConfirmPathChains])
     * and two budget chains (a
     * TOTAL chain of two limits and a CLOSED revision, and a CATEGORY chain of two limits) through
     * the real claim-first command port (see [seedBudgetChain]); `32.sqm` created the budget tables
     * on the v32 -> v33 edge.
     */
    private fun seedCurrentLibrary(
        url: String,
        stage: Stage,
    ) {
        JdbcSqliteDriver(url, foreignKeyProperties()).use { driver ->
            LedgerDatabase.Schema.create(driver)
            if (stage != Stage.V35) {
                driver.execute(null, "PRAGMA foreign_keys = OFF", 0)
                if (stage == Stage.V33) {
                    annotationOwnerTables.forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
                }
                quickEntryTemplateTables.forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
                originalAmountOwnerTables.forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
                manualRequestTables.forEach { table ->
                    driver.execute(null, "ALTER TABLE $table DROP COLUMN annotation_tag_ids", 0)
                    driver.execute(null, "ALTER TABLE $table DROP COLUMN annotation_merchant_id", 0)
                }
                driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            }
            driver.execute(null, "PRAGMA user_version = ${stageVersion(stage)}", 0)

            val database = LedgerDatabase(driver)
            // One manual expense chain.
            database.ledgerQueries.insertTransaction("tx-annotated", ledgerId, "EXPENSE")
            database.ledgerQueries.insertPostingSet("tx-annotated-posting-set-1", ledgerId)
            database.ledgerQueries.insertTransactionVersion(
                "tx-annotated-version-1",
                "tx-annotated",
                ledgerId,
                1L,
                "tx-annotated-posting-set-1",
                "2026-03-05T02:00:00Z",
                "2026-03-05T02:00:00Z",
                "2026-03-05T02:00:00Z",
                "lunch",
            )
            database.ledgerQueries.insertPosting("tx-annotated-posting-0", "tx-annotated-posting-set-1", ledgerId, 0L, "expense-account-local", 3_580L, "CNY", 2L)
            database.ledgerQueries.insertPosting("tx-annotated-posting-1", "tx-annotated-posting-set-1", ledgerId, 1L, "asset-payment-local", -3_580L, "CNY", 2L)
            database.ledgerQueries.insertTransactionCurrentVersion("tx-annotated", ledgerId, "tx-annotated-version-1")

            // The manual expense claim row: the annotation columns exist only at v35.
            if (stage == Stage.V35) {
                driver.execute(
                    null,
                    "INSERT INTO manual_expense_request(ledger_id, request_id, amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, confirmation_marker, annotation_tag_ids, annotation_merchant_id) " +
                        "VALUES ('$ledgerId', 'req-annotated', 3580, 'CNY', 2, 'cat-local', 'asset-payment-local', '2026-03-05T02:00:00Z', 'lunch', 'explicit_manual_save', 'tag-a', 'merchant-1')",
                    0,
                )
            } else {
                driver.execute(
                    null,
                    "INSERT INTO manual_expense_request(ledger_id, request_id, amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, confirmation_marker) " +
                        "VALUES ('$ledgerId', 'req-annotated', 3580, 'CNY', 2, 'cat-local', 'asset-payment-local', '2026-03-05T02:00:00Z', 'lunch', 'explicit_manual_save')",
                    0,
                )
            }
            database.ledgerQueries.insertConfirmedExpenseReceipt(ledgerId, "req-annotated", "confirmation-tx-annotated", "tx-annotated")

            if (stage != Stage.V33) {
                // Tag catalog + its command receipt (the 08.A owner receipt surface).
                database.ledgerQueries.insertCatalogItemVersion(ledgerId, 0L)
                database.ledgerQueries.advanceCatalogItemVersion(ledgerId)
                database.ledgerQueries.insertCatalogTag(ledger_id = ledgerId, tag_id = "tag-a", active = 1L, tombstoned = 0L, revision = 1L)
                database.ledgerQueries.insertCatalogMerchant(ledger_id = ledgerId, merchant_id = "merchant-1", active = 1L, tombstoned = 0L, revision = 1L)
                database.ledgerQueries.insertCatalogItemNameHistory(ledger_id = ledgerId, owner_kind = "tag", owner_id = "tag-a", version_number = 1L, name = "标签甲", status = "CURRENT")
                database.ledgerQueries.insertCatalogItemNameHistory(ledger_id = ledgerId, owner_kind = "merchant", owner_id = "merchant-1", version_number = 1L, name = "商家一", status = "CURRENT")
                // The receipt's FK targets the command REQUEST row: seed the claim first (the
                // claim-first protocol row the real chain writes).
                database.ledgerQueries.claimCatalogItemCommandRequest(
                    ledger_id = ledgerId,
                    request_id = "catalog-request-tag-a",
                    command = "create_item",
                    owner_kind = "tag",
                    owner_id = "tag-a",
                    request_snapshot = "{}",
                    input_fingerprint = "fp",
                    outcome = "ACCEPTED",
                    expected_revision = 0L,
                )
                database.ledgerQueries.insertCatalogItemCommandReceipt(
                    ledger_id = ledgerId,
                    request_id = "catalog-request-tag-a",
                    outcome = "ACCEPTED",
                    owner_kind = "tag",
                    owner_id = "tag-a",
                    new_revision = 1L,
                )

                // Multi-revision annotation history + current pointer (revision 1 kept, revision 2
                // cleared — the immutable history the restore must carry whole).
                database.ledgerQueries.insertTransactionAnnotationRevision(
                    ledger_id = ledgerId,
                    transaction_id = "tx-annotated",
                    annotation_revision = 1L,
                    observed_transaction_version_id = "tx-annotated-version-1",
                    merchant_id = "merchant-1",
                    request_id = "annot-request-1",
                    created_at = "2026-03-05T03:00:00Z",
                )
                database.ledgerQueries.insertTransactionAnnotationTag(ledgerId, "tx-annotated", 1L, "tag-a")
                database.ledgerQueries.insertTransactionAnnotationRevision(
                    ledger_id = ledgerId,
                    transaction_id = "tx-annotated",
                    annotation_revision = 2L,
                    observed_transaction_version_id = "tx-annotated-version-1",
                    merchant_id = null,
                    request_id = "annot-request-2",
                    created_at = "2026-03-06T03:00:00Z",
                )
                database.ledgerQueries.insertTransactionAnnotationCurrent(ledgerId, "tx-annotated", 2L)
                // The receipt's FK targets the annotation command REQUEST row (claim-first).
                database.ledgerQueries.claimTransactionAnnotationCommandRequest(
                    ledger_id = ledgerId,
                    request_id = "annot-request-2",
                    transaction_id = "tx-annotated",
                    request_snapshot = "{}",
                    input_fingerprint = "fp",
                    expected_annotation_revision = 1L,
                    expected_current_version_id = "tx-annotated-version-1",
                    outcome = "ACCEPTED",
                )
                database.ledgerQueries.insertTransactionAnnotationCommandReceipt(ledgerId, "annot-request-2", "ACCEPTED", "tx-annotated", 2L)
                if (stage == Stage.V35) {
                    database.ledgerQueries.insertTransactionAnnotationOriginalAmount(
                        ledger_id = ledgerId,
                        transaction_id = "tx-annotated",
                        annotation_revision = 1L,
                        original_amount_minor = annotatedOriginalAmountInfo.originalAmount.minorUnits,
                        original_currency_code = annotatedOriginalAmountInfo.originalAmount.currency.code,
                        original_currency_precision =
                            annotatedOriginalAmountInfo.originalAmount.currency.precision
                                .toLong(),
                        source_reported_settlement_minor = annotatedOriginalAmountInfo.sourceReportedSettlementAmount?.minorUnits,
                        source_reported_settlement_currency_code =
                            annotatedOriginalAmountInfo.sourceReportedSettlementAmount?.currency?.code,
                        source_reported_settlement_currency_precision =
                            annotatedOriginalAmountInfo.sourceReportedSettlementAmount
                                ?.currency
                                ?.precision
                                ?.toLong(),
                        channel = annotatedOriginalAmountInfo.channel,
                        quoted_rate_numerator = annotatedOriginalAmountInfo.quotedRate?.numerator,
                        quoted_rate_denominator = annotatedOriginalAmountInfo.quotedRate?.denominator,
                        quoted_rate_direction = annotatedOriginalAmountInfo.quotedRateDirection,
                        original_amount_source = annotatedOriginalAmountInfo.source.name,
                        note = annotatedOriginalAmountInfo.note,
                        reference_id = annotatedOriginalAmountInfo.referenceId,
                    )
                    database.ledgerQueries.insertTransactionAnnotationOriginalAmount(
                        ledger_id = ledgerId,
                        transaction_id = "tx-annotated",
                        annotation_revision = 2L,
                        original_amount_minor = 2_000L,
                        original_currency_code = "USD",
                        original_currency_precision = 2L,
                        source_reported_settlement_minor = null,
                        source_reported_settlement_currency_code = null,
                        source_reported_settlement_currency_precision = null,
                        channel = null,
                        quoted_rate_numerator = null,
                        quoted_rate_denominator = null,
                        quoted_rate_direction = null,
                        original_amount_source = "OTHER",
                        note = null,
                        reference_id = null,
                    )
                    database.ledgerQueries.insertManualCreateRequestOriginalAmount(
                        ledger_id = ledgerId,
                        request_kind = "EXPENSE",
                        request_id = "req-annotated",
                        original_amount_canonical = checkNotNull(encodeOriginalAmountCanonical(annotatedOriginalAmountInfo)),
                    )
                }
            }

            // Every leg carries a real budget chain: `32.sqm` is the v32 -> v33 edge, so a file
            // stamped 33 (Stage.V33) already contains the four budget tables, and neither `33.sqm`
            // nor `34.sqm` touches them. Writing the chain here (rather than only at V35) is what
            // makes the v33/v34 comparisons evidence of survival instead of empty-vs-empty.
            // The catalog comes FIRST because the CATEGORY chain's `budget_config` row carries a
            // real FK to `catalog_category`, and bootstrap itself fails closed on any existing
            // posting/manual reference the seed cannot resolve.
            val catalogBootstrap =
                if (stage == Stage.V35) {
                    SqlDelightCatalogStore(database, driver).bootstrap(LedgerId(ledgerId), restoreCatalogSeed())
                } else {
                    bootstrapLegacyCatalogWithQuickEntryReferenceStubs(database, driver)
                }
            assertIs<CatalogBootstrapResult.Seeded>(catalogBootstrap)
            seedCatalogCommandChain(database, driver)
            seedEntryPreferenceAndCounterpartyChain(database, driver)
            seedVoidRestoreChain(database, driver)
            seedImportIntakeChain(database, driver)
            seedDuplicateReviewChain(database, driver)
            seedReconciliationChain(database, driver)
            seedNoteUpdateChain(database, driver)
            seedPaymentProfileIntakeChain(database, driver)
            seedConfirmPathChains(database, driver)
            seedBudgetChain(database, driver)
            if (stage == Stage.V35) {
                seedQuickEntryTemplateChain(ledgerId, database)
                seedRecurringBillChain(driver)
            }
            // B16: two ledger-scoped suggestion-state owners (46.sqm), with both dismissal shapes
            // and a dedupe row, seeded directly on every current-schema fixture.
            driver.execute(
                null,
                "INSERT INTO suggestion_dismissal(ledger_id, dedupe_key, dismissed, snoozed_until_epoch_ms) " +
                    "VALUES ('$ledgerId', 'suggestion-key-dismissed', 1, NULL)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO suggestion_dismissal(ledger_id, dedupe_key, dismissed, snoozed_until_epoch_ms) " +
                    "VALUES ('$ledgerId', 'suggestion-key-snoozed', 0, 1900000000000)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO suggestion_dedupe_state(ledger_id, dedupe_key, emitted_at_epoch_ms) " +
                    "VALUES ('$ledgerId', 'suggestion-key-emitted', 1800000000000)",
                0,
            )
        }
    }

    /**
     * Seeds every recurring bill owner table with at least one valid row rooted in the catalog and
     * the seeded `tx-annotated` expense. Used only for the current-schema (Stage.V35) leg so the
     * snapshot roundtrip proves all ten tables and their parent/child relationships survive
     * value-for-value; the older stages never carried these tables until `45.sqm` creates them.
     */
    private fun seedRecurringBillChain(driver: JdbcSqliteDriver) {
        val planId = RecurringBillPlanId("plan-roundtrip")
        val linkedKey =
            RecurringBillOccurrenceKey(
                ledgerId = LedgerId(ledgerId),
                planId = planId,
                scheduledDate = RecurringBillDate(2026, 3, 5),
            ).value
        val draftKey =
            RecurringBillOccurrenceKey(
                ledgerId = LedgerId(ledgerId),
                planId = planId,
                scheduledDate = RecurringBillDate(2026, 4, 5),
            ).value
        val supersededKey =
            RecurringBillOccurrenceKey(
                ledgerId = LedgerId(ledgerId),
                planId = planId,
                scheduledDate = RecurringBillDate(2026, 5, 5),
            ).value
        listOf(
            "INSERT INTO recurring_bill_plan(ledger_id, plan_id, name, current_revision, created_at, updated_at) " +
                "VALUES ('$ledgerId', '${planId.value}', 'roundtrip plan', 1, '2026-03-05T00:00:00Z', '2026-03-05T00:00:00Z')",
            "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, amount_kind, " +
                "fixed_amount_minor, currency_code, currency_precision, handling_mode, auto_post_authorized, paused, " +
                "effective_from, effective_until, payment_account_id, category_id, note, created_at) VALUES " +
                "('$ledgerId', '${planId.value}', 1, 'MONTHLY', '2026-03-05', 'FIXED', 3580, 'CNY', 2, " +
                "'REMIND_ONLY', 0, 0, '2026-03-05', NULL, 'asset-payment-local', 'cat-local', 'monthly bill', " +
                "'2026-03-05T00:00:00Z')",
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, " +
                "stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) VALUES " +
                "('$ledgerId', '${planId.value}', '$linkedKey', '2026-03-05', 1, 'LINKED_CONFIRMED', 0, 0, " +
                "'2026-03-05T00:00:00Z', '2026-03-05T02:00:00Z')",
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, " +
                "stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) VALUES " +
                "('$ledgerId', '${planId.value}', '$draftKey', '2026-04-05', 1, 'DRAFT_READY', 0, 0, " +
                "'2026-04-05T00:00:00Z', '2026-04-05T01:00:00Z')",
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, " +
                "stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) VALUES " +
                "('$ledgerId', '${planId.value}', '$supersededKey', '2026-05-05', 1, 'UPCOMING', 0, 0, " +
                "'2026-05-05T00:00:00Z', '2026-05-06T00:00:00Z')",
            "INSERT INTO recurring_bill_occurrence_supersession(ledger_id, plan_id, occurrence_key, superseded_at) " +
                "VALUES ('$ledgerId', '${planId.value}', '$supersededKey', '2026-05-06T00:00:00Z')",
            "INSERT INTO recurring_bill_occurrence_claim(ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, " +
                "request_id, claim_state, resulting_transaction_id, claimed_at, updated_at) VALUES " +
                "('$ledgerId', '${planId.value}', '$linkedKey', 'claim-roundtrip', 'MANUAL', 'req-annotated', " +
                "'COMMITTED', 'tx-annotated', '2026-03-05T02:00:00Z', '2026-03-05T02:00:00Z')",
            "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, transaction_id, " +
                "import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) VALUES " +
                "('$ledgerId', 'candidate-accepted-roundtrip', '${planId.value}', '$linkedKey', 'tx-annotated', NULL, " +
                "'EXACT_REFERENCE', 'ACCEPTED', 'tx-annotated', '2026-03-05T01:00:00Z', '2026-03-05T01:30:00Z')",
            "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, transaction_id, " +
                "import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) VALUES " +
                "('$ledgerId', 'candidate-pending-roundtrip', '${planId.value}', '$draftKey', NULL, NULL, " +
                "'AMOUNT_ONLY', 'PENDING', NULL, '2026-04-05T00:30:00Z', NULL)",
            "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, transaction_id, " +
                "link_state, link_source, match_candidate_id, linked_at, revoked_at) VALUES " +
                "('$ledgerId', 'link-roundtrip', '${planId.value}', '$linkedKey', 'tx-annotated', 'ACTIVE', " +
                "'MANUAL_CONFIRM', 'candidate-accepted-roundtrip', '2026-03-05T02:00:00Z', NULL)",
            "INSERT INTO recurring_bill_reminder(ledger_id, reminder_id, plan_id, occurrence_key, reminded_at, " +
                "acknowledged_at, created_at) VALUES " +
                "('$ledgerId', 'reminder-roundtrip', '${planId.value}', '$linkedKey', '2026-03-05T01:00:00Z', " +
                "'2026-03-05T01:30:00Z', '2026-03-05T01:00:00Z')",
            "INSERT INTO recurring_bill_draft(ledger_id, draft_id, plan_id, occurrence_key, request_id, amount_minor, " +
                "currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, draft_state, " +
                "created_at, updated_at) VALUES " +
                "('$ledgerId', 'draft-roundtrip', '${planId.value}', '$draftKey', 'recurring-bill-draft-roundtrip', " +
                "3580, 'CNY', 2, 'cat-local', 'asset-payment-local', '2026-04-04T16:00:00Z', 'monthly bill', 'OPEN', " +
                "'2026-04-05T00:00:00Z', '2026-04-05T01:00:00Z')",
            "INSERT INTO recurring_bill_auto_post_attempt(ledger_id, attempt_id, plan_id, occurrence_key, request_id, " +
                "plan_revision, state, transaction_id, created_at, updated_at) VALUES " +
                "('$ledgerId', 'attempt-roundtrip', '${planId.value}', '$linkedKey', 'recurring-bill-auto-roundtrip', " +
                "1, 'COMMITTED', 'tx-annotated', '2026-03-05T00:00:00Z', '2026-03-05T02:00:00Z')",
        ).forEach { sql -> driver.execute(null, sql, 0) }
    }

    private fun assertRecurringBillOwnersReadBack(driver: SqlDriver) {
        recurringBillOwnerTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table") > 0L,
                "$table must carry a seeded recurring row across the snapshot",
            )
        }
        assertEquals(1L, countOn(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_id = 'link-roundtrip' AND link_state = 'ACTIVE' AND transaction_id = 'tx-annotated'"))
        assertEquals(1L, countOn(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'claim-roundtrip' AND claim_state = 'COMMITTED' AND resulting_transaction_id = 'tx-annotated'"))
        assertEquals(1L, countOn(driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt WHERE attempt_id = 'attempt-roundtrip' AND state = 'COMMITTED' AND transaction_id = 'tx-annotated'"))
        assertEquals(
            1L,
            countOn(
                driver,
                "SELECT count(*) FROM recurring_bill_occurrence_supersession WHERE occurrence_key = '" +
                    RecurringBillOccurrenceKey(
                        LedgerId(ledgerId),
                        RecurringBillPlanId("plan-roundtrip"),
                        RecurringBillDate(2026, 5, 5),
                    ).value +
                    "' " +
                    "AND superseded_at = '2026-05-06T00:00:00Z'",
            ),
        )
    }

    /**
     * Seeds a GENUINE v41 library: the v1 baseline DDL and its rows ([VERSION_ONE_STATEMENTS]) are
     * migrated up the whole chain with `Schema.migrate(driver, 1, 41)` and the file is stamped 41,
     * then the owners are written through the current product writers. A v41 file differs from the
     * v48 schema only by the additive edges (`41.sqm`'s INSERT triggers, `42.sqm`'s five
     * nullable readable columns, `43.sqm`'s two quick-entry template tables, the `44.sqm`/`45.sqm`
     * original-amount and recurring-bill tables, and `46.sqm`'s two suggestion-state tables), so
     * every statement those writers
     * emit runs unchanged here.
     *
     * Owners: the v1 baseline expense chain the migration chain itself carries (`ledger-a`), one
     * manual expense chain with its claim row and receipt, the four `catalog_*` owners from the real
     * bootstrap, one real import intake ([seedV41ImportIntakeChain], using v41's 19-column
     * `import_source_record`) and one import session whose single intaken item carries an explicit
     * `selected_override` recorded through the v41 selection port — the row shape `41.sqm`'s
     * guards read.
     */
    private fun seedV41Library(url: String) {
        DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
        }
        JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
            LedgerDatabase.Schema.migrate(driver, 1, 41)
            // The migration chain leaves the stamp alone, so the fixture sets it: a genuine v41
            // file answers 41 to the authoritative `PRAGMA user_version` read.
            driver.execute(null, "PRAGMA user_version = 41", 0)
            val database = LedgerDatabase(driver)
            // One manual expense chain: the same named writes the product writers use.
            database.ledgerQueries.insertTransaction("tx-annotated", ledgerId, "EXPENSE")
            database.ledgerQueries.insertPostingSet("tx-annotated-posting-set-1", ledgerId)
            database.ledgerQueries.insertTransactionVersion(
                "tx-annotated-version-1",
                "tx-annotated",
                ledgerId,
                1L,
                "tx-annotated-posting-set-1",
                "2026-03-05T02:00:00Z",
                "2026-03-05T02:00:00Z",
                "2026-03-05T02:00:00Z",
                "lunch",
            )
            database.ledgerQueries.insertPosting("tx-annotated-posting-0", "tx-annotated-posting-set-1", ledgerId, 0L, "expense-account-local", 3_580L, "CNY", 2L)
            database.ledgerQueries.insertPosting("tx-annotated-posting-1", "tx-annotated-posting-set-1", ledgerId, 1L, "asset-payment-local", -3_580L, "CNY", 2L)
            database.ledgerQueries.insertTransactionCurrentVersion("tx-annotated", ledgerId, "tx-annotated-version-1")
            // The claim row keeps the frozen no-annotation default (NULL) that `34.sqm` added.
            driver.execute(
                null,
                "INSERT INTO manual_expense_request(ledger_id, request_id, amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, confirmation_marker) " +
                    "VALUES ('$ledgerId', 'req-annotated', 3580, 'CNY', 2, 'cat-local', 'asset-payment-local', '2026-03-05T02:00:00Z', 'lunch', 'explicit_manual_save')",
                0,
            )
            database.ledgerQueries.insertConfirmedExpenseReceipt(ledgerId, "req-annotated", "confirmation-tx-annotated", "tx-annotated")

            // The real catalog bootstrap: it fails closed on an unresolved posting/manual reference,
            // and [restoreCatalogSeed] carries every id the chains above name.
            assertIs<CatalogBootstrapResult.Seeded>(
                bootstrapLegacyCatalogWithQuickEntryReferenceStubs(database, driver),
            )
            // One real import intake: claim, source (v41 19-col), evidence, candidate, status history, receipt.
            seedV41ImportIntakeChain(database, driver)
            // One import session with one intaken item under that pick, then the explicit selection
            // through the v41 UPDATE face — the ONLY face a v41 file has, since `41.sqm` adds the
            // INSERT face this leg migrates to.
            SqlDelightImportSessionItemStore(database).recordSessionItems(
                LedgerId(ledgerId),
                v41SessionInputRef,
                "wechat",
                1,
                "2026-03-12T02:00:00Z",
                listOf(
                    ImportSessionItemWrite(
                        recordOrdinal = 0,
                        disposition = ImportSessionItemDisposition.INTAKEN,
                        selected = true,
                        intakeRequestId = "import-request-roundtrip",
                        sourceId = "import-source-roundtrip",
                    ),
                ),
            )
            assertEquals(
                ImportSessionSelectionWriteResult.Recorded(false),
                SqlDelightImportSessionSelectionStore(database).recordSelection(LedgerId(ledgerId), v41SessionInputRef, 0, false),
                "the v41 selection face must record the explicit override",
            )
        }
    }

    /** Builds a GENUINE v43 file: seed the v41 file and run the real 42/43 edges and stamp 43. */
    private fun seedV43Library(url: String) {
        seedV41Library(url)
        JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
            LedgerDatabase.Schema.migrate(driver, 41, 43)
            driver.execute(null, "PRAGMA user_version = 43", 0)
        }
    }

    /**
     * Builds a GENUINE v44 quick-entry file from the v43 fixture: run the real 43 -> 44 edge,
     * seed one template plus its unresolved one-tap intent, then delete the template.
     */
    private fun seedV44QuickEntryLibrary(url: String) {
        seedV43Library(url)
        JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
            LedgerDatabase.Schema.migrate(driver, 43, 44)
            driver.execute(null, "PRAGMA user_version = 44", 0)
            val database = LedgerDatabase(driver)
            seedQuickEntryTemplateChain(ledgerId, database)
            assertTrue(SqlDelightQuickEntryTemplateAdapter(database).deleteTemplate(LedgerId(ledgerId), "template-roundtrip"))
        }
    }

    /**
     * Pre-v44 fixtures are physically below the v44 edge and have no quick-entry tables yet, but
     * the current catalog reference probe unions them. The two TEMP stubs must share the
     * bootstrap transaction's connection: a bare `driver.execute` on a file-backed
     * JdbcSqliteDriver gets a different connection, so the TEMP tables would be invisible to
     * [SqlDelightCatalogStore.bootstrap]. Run the DDL, the bootstrap (nested
     * transactionWithResult is allowed: TransacterImpl.transactionWithResult defaults to
     * noEnclosing = false), and the drops inside one database.transactionWithResult block.
     * They never enter sqlite_master or a snapshot, and v44+ fixtures never call this.
     */
    private fun bootstrapLegacyCatalogWithQuickEntryReferenceStubs(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ): CatalogBootstrapResult =
        database.transactionWithResult {
            driver.execute(null, "CREATE TEMP TABLE quick_entry_template (ledger_id TEXT NOT NULL, category_id TEXT)", 0)
            driver.execute(null, "CREATE TEMP TABLE quick_entry_one_tap_intent (ledger_id TEXT NOT NULL, category_id TEXT)", 0)
            try {
                SqlDelightCatalogStore(database, driver).bootstrap(LedgerId(ledgerId), restoreCatalogSeed())
            } finally {
                driver.execute(null, "DROP TABLE temp.quick_entry_one_tap_intent", 0)
                driver.execute(null, "DROP TABLE temp.quick_entry_template", 0)
            }
        }

    /**
     * The inbound facts of the v1 ordinary intake ([seedImportIntakeChain]) and of its duplicate
     * twin ([seedDuplicateReviewChain]). The direction token is the canonical "out" the ordinary
     * confirm factory dispatches on (the import parsers emit "out"/"in"), so the candidate stays
     * confirmable when [seedConfirmPathChains] runs.
     */
    private val importRoundtripFacts =
        ImportSourceFacts(
            amountMinor = 4_200L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-07T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            fundingRuleId = "roundtrip-rule",
            fundingRuleVersion = 1,
        )

    /**
     * The inbound facts of the v3 mixed-payment intake ([seedPaymentProfileIntakeChain]), whose
     * candidate [seedConfirmPathChains] confirms with a two-leg funding split.
     */
    private val importMixedPaymentFacts =
        ImportSourceFacts(
            amountMinor = 5_600L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-11T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            fundingRuleId = "roundtrip-rule",
            fundingRuleVersion = 1,
        )

    /** The frozen v3 payment profile of [importMixedPaymentFacts]: one mixed payment, two legs. */
    private val importMixedPaymentProfile =
        ImportPaymentProfile(
            variant = ImportPaymentVariant.MIXED_PAYMENT,
            assetLegKindToken = "asset_leg",
            creditLegKindToken = "credit_leg",
        )

    /**
     * Seeds the same seven import-spine owner rows as [seedImportIntakeChain] onto a genuine v41
     * database whose `import_source_record` does not yet carry the five v43 readable columns.
     */
    private fun seedV41ImportIntakeChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val facts = importRoundtripFacts
        val digest = ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, facts)
        val requestId = "import-request-roundtrip"
        val sourceId = "import-source-roundtrip"
        val evidenceId = "import-evidence-roundtrip"
        val candidateId = "import-candidate-roundtrip"
        val statusId = "import-status-roundtrip"
        database.ledgerQueries.claimImportRequest(ledgerId, requestId, "intake")
        driver.execute(
            null,
            "INSERT INTO import_source_record(" +
                "ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, " +
                "content_hash, contract_version, completeness, amount_minor, currency_code, " +
                "currency_precision, occurred_at, direction_token, status_token, funding_state, " +
                "funding_rule_id, funding_rule_version, candidate_generated_at" +
                ") VALUES (" +
                "'$ledgerId', '$sourceId', '$requestId', 'roundtrip-input', 0, 'ordinary_flow_source', " +
                "'$digest', 1, 'valid_complete', ${facts.amountMinor}, '${facts.currencyCode}', " +
                "${facts.currencyPrecision}, '${facts.occurredAt}', '${facts.directionToken}', " +
                "'${facts.statusToken}', '${facts.fundingState.name}', '${facts.fundingRuleId}', " +
                "${facts.fundingRuleVersion}, 'roundtrip-intake-v1')",
            0,
        )
        database.ledgerQueries.insertImportEvidence(
            ledger_id = ledgerId,
            evidence_id = evidenceId,
            source_id = sourceId,
            evidence_kind = "source_observation",
            observed_at = facts.occurredAt,
        )
        database.ledgerQueries.insertImportCandidate(
            ledger_id = ledgerId,
            candidate_id = candidateId,
            source_id = sourceId,
            candidate_kind = "ordinary_flow",
            confidence = "1.00",
            rule = "ordinary_flow_source",
            rule_version = 1L,
        )
        database.ledgerQueries.insertImportCandidateRequirement(
            ledger_id = ledgerId,
            candidate_id = candidateId,
            requirement_index = 0L,
            requirement = "formal_transaction_creation",
        )
        database.ledgerQueries.insertImportStatusHistory(
            ledger_id = ledgerId,
            candidate_id = candidateId,
            sequence = 1L,
            status_id = statusId,
            status = "pending_confirmation",
            request_id = requestId,
            operation_class = "creation",
        )
        database.ledgerQueries.insertImportReceipt(
            ledger_id = ledgerId,
            request_id = requestId,
            outcome = "accepted",
            source_id = sourceId,
            evidence_id = evidenceId,
            candidate_id = candidateId,
            confirmation_id = null,
            transaction_id = null,
        )
    }

    /**
     * Runs ONE import intake through the real product port ([SqlDelightImportSpineStore.commitIntake]).
     *
     * This is the plan's `:181` "来源/候选" half. A single accepted intake writes seven import-spine
     * owner tables in one transaction: the request claim, the source record, its evidence, the
     * candidate, the candidate's confirmation requirement, the first status-history row and the
     * receipt. All of those are stable-id owners a file restore must carry.
     *
     * A v1 ordinary-flow snapshot carries no payment profile, so this seed writes no
     * `import_candidate_payment_profile` row; [seedPaymentProfileIntakeChain] supplies that table
     * from a v3 record. The candidate stays pending until [seedConfirmPathChains] confirms it,
     * which writes the decision snapshot and the confirmation row.
     *
     * The inbound facts are an anonymous synthetic ordinary flow with no duplicate match, so
     * `allocateIds` is asked for zero duplicate ids. `commitIntake` is idempotent on the request
     * identity, so seeding it once per leg is deterministic.
     */
    private fun seedImportIntakeChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val store = SqlDelightImportSpineStore(database, driver)
        val identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-roundtrip"))
        val facts = importRoundtripFacts
        val snapshot =
            ImportIntakeSnapshot(
                identity = identity,
                inputRef = "roundtrip-input",
                recordOrdinal = 0,
                recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                facts = facts,
                completeness = ImportCompleteness.VALID_COMPLETE,
                contentHash = ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, facts),
                candidateGeneratedAt = "roundtrip-intake-v1",
            )
        assertIs<ImportIntakeResult.Accepted>(
            store.commitIntake(identity, snapshot) {
                ImportIntakeIds(
                    sourceId = ImportSourceId("import-source-roundtrip"),
                    evidenceId = ImportEvidenceId("import-evidence-roundtrip"),
                    candidateId = ImportCandidateId("import-candidate-roundtrip"),
                    statusHistoryId = ImportStatusHistoryId("import-status-roundtrip"),
                )
            },
        )
    }

    /**
     * Runs a SECOND intake whose business tuple matches the first one, then reviews the duplicate
     * candidate it produces. This is the plan's `:181` "重复处置" half.
     *
     * The second intake carries the same record kind, amount, currency, occurred-at, direction and
     * status as [seedImportIntakeChain], so `selectDuplicateMatches` finds the first source and the
     * store demands exactly one duplicate id. The review then appends a decision through
     * [SqlDelightImportSpineStore.commitReviewOnce], which writes the review request claim, the
     * snapshot, the transition status-history row and the receipt.
     *
     * `CONFIRMED_DISTINCT` is chosen because the store never gates it; only `CONFIRMED_DUPLICATE`
     * carries a rule constraint (it is refused for a NULL-target `CLOSED_OR_FAILED_NO_FUNDS`
     * candidate). The
     * comparison fingerprint is recomputed here with the same public projection the store uses, so
     * the review is not a stale-fingerprint rejection.
     */
    private fun seedDuplicateReviewChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val store = SqlDelightImportSpineStore(database, driver)
        val identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-duplicate"))
        // The same business tuple as [importRoundtripFacts], so the duplicate demand is one.
        val facts = importRoundtripFacts
        val subjectSourceId = ImportSourceId("import-source-duplicate")
        val duplicateCandidateId = ImportDuplicateCandidateId("import-duplicate-candidate-roundtrip")
        assertIs<ImportIntakeResult.Accepted>(
            store.commitIntake(
                identity,
                ImportIntakeSnapshot(
                    identity = identity,
                    inputRef = "roundtrip-input-duplicate",
                    recordOrdinal = 0,
                    recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    facts = facts,
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    contentHash = ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, facts),
                    candidateGeneratedAt = "roundtrip-intake-v1",
                ),
            ) { requiredDuplicateIds ->
                assertEquals(1, requiredDuplicateIds, "the second intake must match the first source")
                ImportIntakeIds(
                    sourceId = subjectSourceId,
                    evidenceId = ImportEvidenceId("import-evidence-duplicate"),
                    candidateId = ImportCandidateId("import-candidate-duplicate"),
                    statusHistoryId = ImportStatusHistoryId("import-status-duplicate"),
                    duplicateIds =
                        listOf(
                            ImportDuplicateIntakeIds(
                                candidateId = duplicateCandidateId,
                                statusHistoryId = ImportStatusHistoryId("import-duplicate-status-roundtrip"),
                            ),
                        ),
                )
            },
        )
        val expectedFingerprint =
            ImportDuplicateComparisonFingerprint()
                .digest(
                    ImportDuplicateComparisonSnapshot(
                        subjectSourceId = subjectSourceId,
                        possibleExistingSourceId = ImportSourceId("import-source-roundtrip"),
                        recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                        contractVersion = ImportRecordKind.ORDINARY_FLOW_SOURCE.contractVersion,
                        amountMinor = facts.amountMinor,
                        currencyCode = facts.currencyCode,
                        currencyPrecision = facts.currencyPrecision,
                        occurredAt = facts.occurredAt,
                        directionToken = facts.directionToken,
                        statusToken = facts.statusToken,
                    ),
                )
        assertIs<ImportDuplicateReviewResult.Accepted>(
            store.commitReviewOnce(
                ImportDuplicateReviewRequest(
                    identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-review-roundtrip")),
                    candidateId = duplicateCandidateId,
                    expectedComparisonFingerprint = expectedFingerprint,
                    decision = ImportDuplicateStatus.CONFIRMED_DISTINCT,
                    reasonToken = "reviewed_by_hand",
                    reviewedAt = "2026-03-08T02:00:00Z",
                    reviewerReference = "roundtrip-reviewer",
                    generatedAt = "2026-03-08T02:00:00Z",
                    reviewId = ImportDuplicateReviewId("import-duplicate-review-roundtrip"),
                    historyId = ImportStatusHistoryId("import-duplicate-review-history-roundtrip"),
                ),
            ),
        )
    }

    /**
     * Confirms ONE reconciliation link through the real product port
     * ([SqlDelightP408ReconciliationStore.confirmLink]).
     *
     * This is the plan's `:181` "匹配/对账" half. The command writes the evidence link and its
     * history, the posting reconciliation and its history, the request claim, the request snapshot
     * and the receipt, plus the READY evidence projection it materializes. All of those are
     * stable-id owners a file restore must carry.
     *
     * The command reads an import evidence row and its source facts, and matches them against a
     * formal posting, so the fixture seeds one synthetic transfer pair first
     * ([seedReconciliationSourceRows]). The request is a v2 payload, which is the shape the
     * approved contract requires (a v1 claim is retired).
     */
    private fun seedReconciliationChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        seedReconciliationSourceRows(driver)
        val request =
            P408ConfirmLinkRequest(
                ledgerId = ledgerId,
                requestId = "reconciliation-request-roundtrip",
                evidenceId = "reconciliation-evidence-roundtrip",
                candidateId = "reconciliation-candidate-roundtrip",
                postingId = "reconciliation-posting-roundtrip",
                transactionId = "tx-reconciliation-roundtrip",
                amountMinor = 1_000L,
                currencyCode = "CNY",
                currencyPrecision = 2,
                direction = "out",
                accountId = "reconciliation-account-roundtrip",
                responsibility = P408EvidenceResponsibility.REAL_ACCOUNT_POSTING,
                basisVersion = 2,
                matchBasis = setOf("amount", "currency", "direction", "occurred_at_window", "account"),
                windowDays = P408Matcher.DEFAULT_WINDOW_DAYS,
                naturalDayDistance = 0,
                sourceOccurredAt = "2026-08-10T12:00:00+08:00",
                confirmedAt = "2026-08-10T13:00:00+08:00",
                linkId = "reconciliation-link-roundtrip",
                reconciliationId = "reconciliation-row-roundtrip",
                createdAt = "2026-08-10T13:00:00+08:00",
                projectionId = "proj-reconciliation-evidence-roundtrip",
                projectionRuleId = P408EvidenceProjectionPort.RULE_ID,
                projectionRuleVersion = 1,
                normalizedAmountMinor = 1_000L,
                rawAmountMinor = 1_000L,
                rawCurrencyPrecision = 2,
            )
        assertIs<P408ReconciliationResult.Accepted>(
            SqlDelightP408ReconciliationStore(database, driver).confirmLink(request),
        )
    }

    /**
     * The minimal import + formal rows the reconciliation command reads: one import request with
     * its source record and evidence, and one formal transfer transaction whose posting is the
     * candidate the link confirms. Every value is anonymous and synthetic.
     */
    private fun seedReconciliationSourceRows(driver: JdbcSqliteDriver) {
        val statements =
            listOf(
                "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledgerId','reconciliation-import-roundtrip','intake')",
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness, amount_minor, currency_code, currency_precision, occurred_at, direction_token, status_token, funding_state, funding_rule_id, funding_rule_version, candidate_generated_at) " +
                    "VALUES ('$ledgerId','reconciliation-source-roundtrip','reconciliation-import-roundtrip','roundtrip-ref',0,'ordinary_flow_source','hash-roundtrip',1,'valid_complete',1000,'CNY',2,'2026-08-10T12:00:00+08:00','out','settled','SETTLED','roundtrip-rule',1,'2026-08-10T12:00:00+08:00')",
                "INSERT INTO import_evidence(ledger_id, evidence_id, source_id, evidence_kind, observed_at) VALUES ('$ledgerId','reconciliation-evidence-roundtrip','reconciliation-source-roundtrip','source_observation','2026-08-10T12:00:01+08:00')",
                "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind) VALUES ('tx-reconciliation-roundtrip','$ledgerId','ACCOUNT_TRANSFER')",
                "INSERT INTO posting_set(posting_set_id, ledger_id) VALUES ('reconciliation-posting-set-roundtrip','$ledgerId')",
                "INSERT INTO transaction_version(version_id, transaction_id, ledger_id, version_number, posting_set_id, occurred_at, statistics_at, effective_at, note) " +
                    "VALUES ('reconciliation-version-roundtrip','tx-reconciliation-roundtrip','$ledgerId',1,'reconciliation-posting-set-roundtrip','2026-08-10T12:00:00+08:00','2026-08-10T12:00:00+08:00','2026-08-10T12:00:00+08:00',NULL)",
                "INSERT INTO ledger_transaction_current_version(transaction_id, ledger_id, current_version_id) VALUES ('tx-reconciliation-roundtrip','$ledgerId','reconciliation-version-roundtrip')",
                "INSERT INTO posting(posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, currency_code, currency_precision) " +
                    "VALUES ('reconciliation-posting-roundtrip','reconciliation-posting-set-roundtrip','$ledgerId',0,'reconciliation-account-roundtrip',-1000,'CNY',2)",
                // P8-01b: the reconciliation write face requires the section 2.1 composite mark, so the
                // account this leg posts to needs a catalog row.
                "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                    "VALUES ('$ledgerId','reconciliation-account-roundtrip','roundtrip account','ASSET','CNY',2,1,1,NULL,0,1)",
            )
        statements.forEach { driver.execute(null, it, 0) }
    }

    /**
     * Replaces the note of a dedicated transaction through the real product use case
     * ([ExecuteConfirmedTransactionNoteUpdate] over [SqlDelightConfirmedTransactionNoteUpdateCommitPort]).
     *
     * This closes the plan's `:181` "回执" half for the note-update receipt: the command claims
     * `transaction_note_update_request`, copies the current version with the new note, moves the
     * current-version pointer and writes `confirmed_transaction_note_update_receipt`.
     *
     * The target is its own transaction, not a seeded one, so the version copy cannot perturb the
     * annotation chain's current-version pointer. The port writes no annotation table, so it runs on
     * every stage including v33 (unlike the income/transfer/lending manual-create ports, which write
     * the two annotation columns `34.sqm` adds and therefore cannot run below v35).
     */
    private fun seedNoteUpdateChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        database.ledgerQueries.insertTransaction("tx-note-update", ledgerId, "EXPENSE")
        database.ledgerQueries.insertPostingSet("tx-note-update-posting-set-1", ledgerId)
        database.ledgerQueries.insertTransactionVersion(
            "tx-note-update-version-1",
            "tx-note-update",
            ledgerId,
            1L,
            "tx-note-update-posting-set-1",
            "2026-03-10T02:00:00Z",
            "2026-03-10T02:00:00Z",
            "2026-03-10T02:00:00Z",
            "original note",
        )
        database.ledgerQueries.insertPosting("tx-note-update-posting-0", "tx-note-update-posting-set-1", ledgerId, 0L, "expense-account-local", 800L, "CNY", 2L)
        database.ledgerQueries.insertPosting("tx-note-update-posting-1", "tx-note-update-posting-set-1", ledgerId, 1L, "asset-payment-local", -800L, "CNY", 2L)
        database.ledgerQueries.insertTransactionCurrentVersion("tx-note-update", ledgerId, "tx-note-update-version-1")

        val command =
            ExecuteConfirmedTransactionNoteUpdate(
                SqlDelightConfirmedTransactionNoteUpdateCommitPort(database, driver),
                ConfirmedTransactionNoteUpdateIdSource {
                    ConfirmedTransactionNoteUpdateIds(
                        confirmationId = ConfirmationId("tx-note-update-confirmation"),
                        replacement = TransactionNoteUpdateIds(TransactionVersionId("tx-note-update-version-2")),
                        expectedCurrentVersionId = TransactionVersionId("tx-note-update-version-1"),
                    )
                },
            )
        assertIs<ConfirmedTransactionNoteUpdateResult.Created>(
            command.execute(
                ExplicitlyConfirmedTransactionNoteUpdate(
                    ledgerId = LedgerId(ledgerId),
                    requestId = RequestId("note-update-request-roundtrip"),
                    transactionId = TransactionId("tx-note-update"),
                    note = "replaced note",
                    confirmation = ExplicitManualSave,
                ),
            ),
        )
    }

    /**
     * Runs ONE v3 mixed-payment intake through the real product port
     * ([SqlDelightImportSpineStore.commitIntake]).
     *
     * This closes the plan's `:181` "来源/候选" family for the v3 payment profile: a v3 record
     * writes `import_candidate_payment_profile` in the same transaction as the source, evidence and
     * candidate ("exactly one profile row per v3 candidate"). The profile is a mixed payment, so it
     * carries both leg-kind tokens — the shape the frozen variant rule requires for that variant.
     *
     * The record kind is `MIXED_PAYMENT_SOURCE`, whose contract version is 3. The business tuple is
     * distinct from the other seeded intakes, so the duplicate demand is zero.
     */
    private fun seedPaymentProfileIntakeChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val store = SqlDelightImportSpineStore(database, driver)
        val identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-mixed-payment"))
        val facts = importMixedPaymentFacts
        assertIs<ImportIntakeResult.Accepted>(
            store.commitIntake(
                identity,
                ImportIntakeSnapshot(
                    identity = identity,
                    inputRef = "roundtrip-input-mixed-payment",
                    recordOrdinal = 0,
                    recordKind = ImportRecordKind.MIXED_PAYMENT_SOURCE,
                    facts = facts,
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    contentHash = ImportContentFingerprint().digest(ImportRecordKind.MIXED_PAYMENT_SOURCE, facts),
                    candidateGeneratedAt = "roundtrip-intake-v1",
                    paymentProfile = importMixedPaymentProfile,
                ),
            ) { requiredDuplicateIds ->
                assertEquals(0, requiredDuplicateIds, "the v3 tuple must not match an earlier intake")
                ImportIntakeIds(
                    sourceId = ImportSourceId("import-source-mixed-payment"),
                    evidenceId = ImportEvidenceId("import-evidence-mixed-payment"),
                    candidateId = ImportCandidateId("import-candidate-mixed-payment"),
                    statusHistoryId = ImportStatusHistoryId("import-status-mixed-payment"),
                )
            },
        )
    }

    /**
     * Confirms the v1 ordinary candidate ([seedImportIntakeChain]) and the v3 mixed-payment
     * candidate ([seedPaymentProfileIntakeChain]) through the real product confirm port
     * ([SqlDelightImportSpineStore.commitOnce], the claim-first entry at
     * SqlDelightImportSpineStore.kt:435 whose formal callback runs at :642). Each confirm carries
     * an [ImportCandidateDecisionSnapshot] with the CONFIRM decision, the catalog loaded off the
     * seeded `catalog_*` tables via [SqlDelightCatalogStore.loadCurrent], and a real
     * `createFormalTransaction` callback delegating to the product shape factories
     * ([OrdinaryFlowFormalFactory] for the v1 leg, [MixedPaymentFlowFormalFactory] for the v3
     * leg, mirroring the ImportSpineAlipayEndToEndTest.kt confirm assembly). No confirm, decision
     * snapshot or receipt row is ever hand-inserted.
     *
     * Write-set accounting (every named statement the confirm port can execute on this path, with
     * its only touch surface — none of them reaches the 11 annotation tables of `33.sqm` or the
     * two `manual_*_request` annotation columns of `34.sqm`, which is why this seed can run on
     * every leg, unlike the manual income/transfer/lending create ports):
     *
     *  - `claimImportRequest` (Ledger.sq:8689) — `import_request` only;
     *  - the evidence projection materialization (SqlDelightImportSpineStore.kt:982 into
     *    SqlDelightEvidenceProjectionStore.kt:360, whose insert at :190 calls
     *    `insertEvidenceProjection`, Ledger.sq:8956) — `evidence_projection` only;
     *  - `persistFormal` (SqlDelightImportSpineStore.kt:1301): `insertPostingSet`
     *    (Ledger.sq:2352), `insertTransaction` (Ledger.sq:2304), `insertTransactionVersion`
     *    (Ledger.sq:2355), `insertTransactionCurrentVersion` (Ledger.sq:2345), `insertPosting`
     *    (Ledger.sq:2398) — `posting_set`, `ledger_transaction`, `transaction_version`,
     *    `ledger_transaction_current_version`, `posting` only;
     *  - the mixed leg only: `insertMixedPaymentGroupLeg` (Ledger.sq:8759) and
     *    `insertMixedPaymentGroup` (Ledger.sq:8755) — `mixed_payment_group_leg` and
     *    `mixed_payment_group` only (both created additively by `24.sqm`);
     *  - `insertImportDecisionSnapshot` (Ledger.sq:8771) — `import_candidate_decision_snapshot`;
     *  - `insertImportStatusHistory` (Ledger.sq:8767) — `import_candidate_status_history`;
     *  - `insertImportConfirmation` (Ledger.sq:8775) — `import_confirmation`;
     *  - `insertImportReceipt` (Ledger.sq:8779) — `import_receipt`.
     *
     * Everything else in `commitOnce` is a read or a typed rollback. The two factories are pure
     * domain assembly over the in-memory `LedgerCatalog` — no database access — and the catalog
     * binding validation runs on the same in-memory objects. The v1 facts' direction token is the
     * canonical "out" the ordinary factory dispatches on, and the mixed split 3000 + 2600 equals
     * the 5600 source total, so both confirms are accepted domain shapes, not forced writes.
     */
    private fun seedConfirmPathChains(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val store = SqlDelightImportSpineStore(database, driver)
        val catalog =
            requireNotNull(SqlDelightCatalogStore(database, driver).loadCurrent(LedgerId(ledgerId))) {
                "the seeded catalog must load before the confirm path runs"
            }
        assertIs<ImportCandidateDecisionResult.Accepted>(
            store.commitOnce(
                identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-confirm-roundtrip")),
                snapshot =
                    ImportCandidateDecisionSnapshot(
                        candidateId = ImportCandidateId("import-candidate-roundtrip"),
                        decision = ImportCandidateDecision.CONFIRM,
                        expectedContentHash =
                            ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, importRoundtripFacts),
                        explicitConfirmedAt = "2026-03-07T03:00:00+08:00",
                        confirmDecisionFields =
                            ImportConfirmDecisionFields.OrdinaryFlow(
                                categoryId = categoryLocal,
                                fundingAccountId = AccountId("asset-payment-local"),
                            ),
                    ),
                allocateIds = {
                    ImportCommitIds(
                        confirmationId = ImportConfirmationId("import-confirmation-roundtrip"),
                        statusHistoryId = ImportStatusHistoryId("import-status-confirm-roundtrip"),
                        formalIds =
                            ImportFormalIds(
                                transactionId = TransactionId("tx-import-roundtrip"),
                                versionId = TransactionVersionId("tx-import-roundtrip-version-1"),
                                postingSetId = PostingSetId("tx-import-roundtrip-posting-set-1"),
                                postingIds =
                                    listOf(
                                        PostingId("tx-import-roundtrip-posting-expense"),
                                        PostingId("tx-import-roundtrip-posting-asset"),
                                    ),
                            ),
                    )
                },
                catalog = catalog,
                createFormalTransaction = { input, ids -> OrdinaryFlowFormalFactory(catalog).create(input, ids) },
            ),
        )
        assertIs<ImportCandidateDecisionResult.Accepted>(
            store.commitOnce(
                identity = ImportRequestIdentity(LedgerId(ledgerId), ImportRequestId("import-request-confirm-mixed-payment")),
                snapshot =
                    ImportCandidateDecisionSnapshot(
                        candidateId = ImportCandidateId("import-candidate-mixed-payment"),
                        decision = ImportCandidateDecision.CONFIRM,
                        expectedContentHash =
                            ImportContentFingerprint()
                                .digest(ImportRecordKind.MIXED_PAYMENT_SOURCE, importMixedPaymentFacts, importMixedPaymentProfile),
                        explicitConfirmedAt = "2026-03-11T03:00:00+08:00",
                        confirmDecisionFields =
                            ImportConfirmDecisionFields.MixedPaymentFlow(
                                categoryId = categoryLocal,
                                assetAccountId = AccountId("asset-payment-local"),
                                creditLiabilityAccountId = AccountId("liability-credit-roundtrip"),
                                assetLegMinor = 3_000L,
                                creditLegMinor = 2_600L,
                            ),
                    ),
                allocateIds = {
                    ImportCommitIds(
                        confirmationId = ImportConfirmationId("import-confirmation-mixed-payment"),
                        statusHistoryId = ImportStatusHistoryId("import-status-confirm-mixed-payment"),
                        formalIds =
                            ImportFormalIds(
                                transactionId = TransactionId("tx-import-mixed-payment"),
                                versionId = TransactionVersionId("tx-import-mixed-payment-version-1"),
                                postingSetId = PostingSetId("tx-import-mixed-payment-posting-set-1"),
                                postingIds =
                                    listOf(
                                        PostingId("tx-import-mixed-payment-posting-expense"),
                                        PostingId("tx-import-mixed-payment-posting-asset-leg"),
                                        PostingId("tx-import-mixed-payment-posting-credit-leg"),
                                    ),
                            ),
                    )
                },
                catalog = catalog,
                createFormalTransaction = { input, ids -> MixedPaymentFlowFormalFactory(catalog).create(input, ids) },
            ),
        )
    }

    /**
     * Writes a full void → restore cycle for one ordinary expense through the real product use
     * cases ([ExecuteVoidTransaction] then [ExecuteRestoreTransaction] over
     * [SqlDelightTransactionVoidCommitPort]).
     *
     * This is the plan's `:181` "作废恢复历史" half: the AUDIT chain, not merely the current
     * voided/effective flag. The cycle appends two facts (a void and a restore), so
     * `transaction_void_fact` holds two rows and the request/receipt tables hold one row per
     * command — the immutable history a restore of the database file has to carry.
     *
     * The target is a dedicated transaction, not the annotation one: voiding is an audit fact about
     * a specific transaction version, and keeping it separate stops this leg from coupling to the
     * annotation assertions. Its postings name the same catalog owners the restore revalidation
     * checks (`cat-local`'s posting account and the owned real asset account), so the restore is
     * admitted rather than rejected as an inadmissible reference.
     */
    private fun seedVoidRestoreChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        database.ledgerQueries.insertTransaction("tx-void-target", ledgerId, "EXPENSE")
        database.ledgerQueries.insertPostingSet("tx-void-target-posting-set-1", ledgerId)
        database.ledgerQueries.insertTransactionVersion(
            "tx-void-target-version-1",
            "tx-void-target",
            ledgerId,
            1L,
            "tx-void-target-posting-set-1",
            "2026-03-06T02:00:00Z",
            "2026-03-06T02:00:00Z",
            "2026-03-06T02:00:00Z",
            "refundable purchase",
        )
        database.ledgerQueries.insertPosting("tx-void-target-posting-0", "tx-void-target-posting-set-1", ledgerId, 0L, "expense-account-local", 1_200L, "CNY", 2L)
        database.ledgerQueries.insertPosting("tx-void-target-posting-1", "tx-void-target-posting-set-1", ledgerId, 1L, "asset-payment-local", -1_200L, "CNY", 2L)
        database.ledgerQueries.insertTransactionCurrentVersion("tx-void-target", ledgerId, "tx-void-target-version-1")

        val voidPort = SqlDelightTransactionVoidCommitPort(database, driver)
        // Minted per command; the two ids must differ because the receipt table is UNIQUE on both
        // confirmation_id and fact_id. Both commands below are accepted, so no sequence number is
        // burned on a rejection.
        var sequence = 0
        val idSource =
            TransactionVoidFactIdSource {
                sequence += 1
                TransactionVoidFactIds(
                    confirmationId = ConfirmationId("tx-void-target-confirmation-$sequence"),
                    factId = "tx-void-target-fact-$sequence",
                )
            }
        val admissionReader = SqlDelightCatalogStore(database, driver)
        assertIs<VoidTransactionResult.Created>(
            ExecuteVoidTransaction(voidPort, idSource, LedgerClock { Instant.parse("2026-03-06T03:00:00Z") })
                .execute(
                    VoidTransactionRequest(
                        ledgerId = LedgerId(ledgerId),
                        requestId = RequestId("void-request-1"),
                        transactionId = TransactionId("tx-void-target"),
                        reason = VoidReason(VoidReasonCode.MIS_ENTERED, "wrong amount"),
                        confirmation = ExplicitManualSave,
                    ),
                ),
        )
        assertIs<VoidTransactionResult.Created>(
            ExecuteRestoreTransaction(
                voidPort,
                idSource,
                LedgerClock { Instant.parse("2026-03-06T04:00:00Z") },
                admissionReader,
            ).execute(
                VoidTransactionRequest(
                    ledgerId = LedgerId(ledgerId),
                    requestId = RequestId("void-request-2"),
                    transactionId = TransactionId("tx-void-target"),
                    reason = VoidReason(VoidReasonCode.VOIDED_IN_ERROR, "voided by mistake"),
                    confirmation = ExplicitManualSave,
                ),
            ),
        )
    }

    /**
     * Writes the P7-02 entry-preference and counterparty owners through their real product ports:
     *
     *  - [SqlDelightEntryPreferenceStore.togglePin] pins the seeded `asset-payment-local` account,
     *    which writes one `entry_pin` row. Only the `account` target kind is seeded; `category` is a
     *    legal kind per the table CHECK but this fixture does not exercise it.
     *  - [SqlDelightCounterpartyStore.create] writes one `counterparty` row and its version-1
     *    `counterparty_name_history` row, plus the hidden receivable `catalog_account` the port
     *    derives.
     *
     * All three tables come from `28.sqm` (v28 -> v29) and no later edge touches them, so they are
     * present on every stage; [seedCurrentLibrary] runs this on every leg, which is what makes the
     * comparison data rather than empty-vs-empty.
     */
    private fun seedEntryPreferenceAndCounterpartyChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        assertIs<EntryPinResult.Toggled>(
            SqlDelightEntryPreferenceStore(database).togglePin(
                target = EntryPinTarget.AccountTarget(LedgerId(ledgerId), AccountId("asset-payment-local")),
                pinnedAt = Instant.parse("2026-03-05T04:00:00Z"),
            ),
        )
        assertIs<CounterpartyCommandResult.Created>(
            SqlDelightCounterpartyStore(database, driver).create(
                ledgerId = LedgerId(ledgerId),
                counterpartyId = CounterpartyId("counterparty-roundtrip"),
                name = "Roundtrip Counterparty",
                receivableAccountId = AccountId("receivable-roundtrip"),
                currency = CurrencyUnit("CNY", 2),
            ),
        )
    }

    /**
     * Writes ONE real catalog management command through the product claim-first port
     * ([ExecuteCatalogCommand] over [SqlDelightCatalogStore]), so `catalog_command_request` and
     * `catalog_command_receipt` hold product-path rows instead of nothing.
     *
     * Bootstrap writes the catalog rows and `catalog_version`, but it never claims a command: after
     * the seed inserts it only runs the fail-closed `unresolvedReferences` scan and
     * `insertCatalogVersion`. No other part of this fixture
     * issued a catalog command either, so without this seed the two command tables would compare
     * empty-vs-empty — the vacuous "survival" claim the v33 budget leg below explicitly rejects.
     *
     * The command renames the seeded `asset-payment-local` account: a rename supersedes the current
     * name and appends a new `catalog_name_history` revision, so the seeded rows also exercise the
     * version/history owners rather than only the two command tables. A rename never mints entity
     * ids, so the constructor's entity-id source is required but never called here.
     */
    private fun seedCatalogCommandChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val store = SqlDelightCatalogStore(database, driver)
        val command =
            ExecuteCatalogCommand(
                commitPort = store,
                requestIdSource = catalogRenameRequestId(),
                entityIdSource = unusedCatalogEntityIds(),
                categoryReferenceProbe = store,
            )
        // The bootstrap left the catalog at version 1; the rename is the first command to claim one.
        assertIs<CatalogCommandResult.Accepted>(
            command.renameAccount(
                ledgerId = LedgerId(ledgerId),
                accountId = AccountId("asset-payment-local"),
                newName = "本地支付改名",
                expectedCatalogVersion = 1L,
            ),
        )
    }

    private fun catalogRenameRequestId(): CatalogManagementRequestIdSource = CatalogManagementRequestIdSource { CatalogRequestId("catalog-request-account-rename") }

    /**
     * [ExecuteCatalogCommand] requires an entity-id source, but only the create paths call it; the
     * seeded rename mints nothing, so these ids are never persisted.
     */
    private fun unusedCatalogEntityIds(): CatalogEntityIdSource =
        CatalogEntityIdSource {
            CatalogEntityIds(
                manageableAccountId = AccountId("asset-managed-unused"),
                postingAccountId = AccountId("expense-account-unused"),
                parentCategoryId = CategoryId("expense-group-unused"),
                childCategoryId = CategoryId("expense-child-unused"),
            )
        }

    /**
     * The catalog the round-trip fixture needs. Bootstrap fails closed on any posting account or
     * manual-request category it does not know (`unresolvedReferences` scans `posting.account_id`
     * and `manual_expense_request.category_id`), so the three ids the seeded ledger rows already
     * name must exist: the `cat-local` EXPENSE leaf, its hidden `expense-account-local` posting
     * account, and the `asset-payment-local` funding account. The fourth account,
     * `liability-credit-roundtrip`, is the owned real LIABILITY funding leg the mixed-payment
     * confirm in [seedConfirmPathChains] requires (the mixed shape needs exactly one ASSET and one
     * LIABILITY leg, and no other seed mints a liability account). `cat-local` is a level-2 leaf
     * because the product catalog validation refuses a level-1 category that carries a posting
     * account. Everything here is an anonymous synthetic value.
     */
    private fun restoreCatalogSeed(): CatalogSeed =
        CatalogSeed(
            accounts =
                listOf(
                    CatalogSeedAccount(
                        accountId = AccountId("expense-account-local"),
                        name = "本地支出",
                        kind = AccountKind.EXPENSE,
                        currency = CurrencyUnit("CNY", 2),
                        ownedByUser = false,
                        realAccount = false,
                        hidden = true,
                    ),
                    CatalogSeedAccount(
                        accountId = AccountId("asset-payment-local"),
                        name = "本地支付",
                        kind = AccountKind.ASSET,
                        currency = CurrencyUnit("CNY", 2),
                        ownedByUser = true,
                        realAccount = true,
                        hidden = false,
                    ),
                    CatalogSeedAccount(
                        accountId = AccountId("liability-credit-roundtrip"),
                        name = "信用支出",
                        kind = AccountKind.LIABILITY,
                        currency = CurrencyUnit("CNY", 2),
                        ownedByUser = true,
                        realAccount = true,
                        hidden = false,
                    ),
                ),
            categories =
                listOf(
                    CatalogSeedCategory(
                        categoryId = CategoryId("cat-group-local"),
                        name = "本地支出",
                        kind = CategoryKind.EXPENSE,
                        parentId = null,
                        postingAccountId = null,
                    ),
                    CatalogSeedCategory(
                        categoryId = categoryLocal,
                        name = "本地餐饮",
                        kind = CategoryKind.EXPENSE,
                        parentId = CategoryId("cat-group-local"),
                        postingAccountId = AccountId("expense-account-local"),
                    ),
                ),
        )

    private fun seedQuickEntryTemplateChain(
        ledgerId: String,
        database: LedgerDatabase,
    ) {
        val adapter = SqlDelightQuickEntryTemplateAdapter(database)
        val ledger = LedgerId(ledgerId)
        val stamp = Instant.parse("2026-03-07T02:00:00Z")
        val template =
            assertIs<QuickEntryTemplateSaveResult.Saved>(
                adapter.createTemplate(
                    ledgerId = ledger,
                    draft =
                        QuickEntryTemplateDraft(
                            name = "早餐模板",
                            entryKind = QuickEntryKind.EXPENSE,
                            accountId = AccountId("asset-payment-local"),
                            categoryId = CategoryId("cat-local"),
                            amountMinor = 3_580L,
                            currencyCode = "CNY",
                            note = "早餐",
                            executionMode = QuickEntryExecutionMode.ONE_TAP,
                            oneTapAuthorized = true,
                        ),
                    templateId = "template-roundtrip",
                    now = stamp,
                ),
            ).template
        assertIs<QuickEntryOneTapReserveResult.Reserved>(
            adapter.reserveOneTapIntent(
                QuickEntryOneTapIntent(
                    ledgerId = ledger,
                    intentId = "intent-roundtrip",
                    templateId = "template-roundtrip",
                    requestId = RequestId("request-roundtrip"),
                    entryKind = QuickEntryKind.EXPENSE,
                    accountId = AccountId("asset-payment-local"),
                    categoryId = CategoryId("cat-local"),
                    amountMinor = 3_580L,
                    currencyCode = "CNY",
                    note = "早餐",
                    occurredAt = Instant.parse("2026-03-07T03:00:00Z"),
                    state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    resultingTransactionId = null,
                    createdAt = Instant.parse("2026-03-07T03:00:00Z"),
                    updatedAt = Instant.parse("2026-03-07T03:00:00Z"),
                ),
                template.revision,
            ),
        )
    }

    /**
     * Writes two budget chains through the REAL claim-first command chain ([SaveBudgetConfiguration]
     * over [SqlDelightBudgetStore]), so the request rows, the immutable settings history and the
     * receipts are all produced by the production guards rather than hand-inserted: a hand-written
     * row could not prove the roundtrip carries a legal chain.
     *
     *  - TOTAL `budget-roundtrip`: three revisions — two MONITORED limits then a CLOSED revision, so
     *    BOTH legal row shapes of `budget_settings_history` cross the snapshot.
     *  - CATEGORY `budget-roundtrip-category` on `cat-local`: two MONITORED revisions, an
     *    independent stable identity whose `budget_config` row carries the real `catalog_category`
     *    FK and whose scope must survive the round-trip value-for-value.
     *
     * Every command uses its own request id: the claim identity is `(ledgerId, requestId)`, so a
     * shared id would make the later command an identity conflict, not the next revision.
     */
    private fun seedBudgetChain(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
    ) {
        val catalogReader = SqlDelightCatalogStore(database, driver)

        fun command(
            requestId: String,
            mintedBudgetId: BudgetId,
        ): SaveBudgetConfiguration =
            SaveBudgetConfiguration(
                commitPort = SqlDelightBudgetStore(database, driver),
                requestIdSource = BudgetRequestIdSource { BudgetRequestId(requestId) },
                budgetIdSource = BudgetIdSource { mintedBudgetId },
                catalogReader = catalogReader,
                clock = LedgerClock { Instant.parse("2026-03-05T02:00:00Z") },
            )

        val march = YearMonth(2026, 3)
        assertIs<BudgetCommandResult.Accepted>(
            command("budget-request-1", budgetId)
                .setLimit(LedgerId(ledgerId), march, BudgetScope.Total, 100_000L, expectedRevision = 0L),
        )
        assertIs<BudgetCommandResult.Accepted>(
            command("budget-request-2", budgetId)
                .setLimit(LedgerId(ledgerId), march, BudgetScope.Total, 150_000L, expectedRevision = 1L),
        )
        // Close appends a CLOSED NULL-limit revision and keeps the whole history (spec section 3.3);
        // without it the restore evidence would only ever see the MONITORED row shape.
        assertIs<BudgetCommandResult.Accepted>(
            command("budget-request-3", budgetId)
                .close(LedgerId(ledgerId), march, BudgetScope.Total, expectedRevision = 2L),
        )
        // The independent CATEGORY chain (two MONITORED revisions, no CLOSED row).
        assertIs<BudgetCommandResult.Accepted>(
            command("budget-request-category-1", categoryBudgetId)
                .setLimit(LedgerId(ledgerId), march, BudgetScope.Category(categoryLocal), 80_000L, expectedRevision = 0L),
        )
        assertIs<BudgetCommandResult.Accepted>(
            command("budget-request-category-2", categoryBudgetId)
                .setLimit(LedgerId(ledgerId), march, BudgetScope.Category(categoryLocal), 90_000L, expectedRevision = 1L),
        )
    }

    /**
     * A v34/v33 snapshot must not carry the v37 refund owner: `36.sqm` creates that table and this
     * fixture is produced from the CURRENT schema. The drop cannot live in [seedCurrentLibrary],
     * because the v37 catalog reference probes (`catalogReferencedManualCategoryIds`,
     * `catalogReferencedManualRefundAccountIds`) read the table while the seed runs; it is applied
     * to the snapshot instead, right before the migration that recreates the table.
     */
    private fun dropV37RefundOwner(driver: JdbcSqliteDriver) {
        driver.execute(null, "DROP TABLE manual_refund_receipt", 0)
    }

    /**
     * A v34/v33 snapshot must not carry the D-348 evidence-probe index either: `37.sqm` creates it
     * and this fixture is produced from the CURRENT schema, so the migration would abort on the
     * already-present index. Applied to the snapshot for the same reason as the refund owner above.
     */
    private fun dropD348EvidenceProbeIndex(driver: JdbcSqliteDriver) {
        driver.execute(null, "DROP INDEX IF EXISTS import_evidence_by_source", 0)
    }

    /**
     * A pre-v39 snapshot must not carry the D-372 session/route/command owners either: `38.sqm`
     * creates them and adds the decision-snapshot route column, while this fixture is produced from
     * the CURRENT schema. Children are dropped before their parents so the session and command
     * foreign keys never cascade the drop; the column drop restores the v38 decision-snapshot shape
     * (and removes nothing else, since the table has no dependent objects). The same helper removes
     * the v41 decision draft (`40.sqm`), which the CURRENT schema also carries. Applied to the
     * snapshot for the same reason as the two helpers above.
     */
    private fun dropD372ImportSession(driver: JdbcSqliteDriver) {
        // Dropped first: the v40 guard reads the route table this fixture removes, and SQLite
        // re-validates every trigger that references an altered table.
        driver.execute(null, "DROP TRIGGER import_status_history_transition_guard", 0)
        listOf(
            "import_command_item_result",
            "import_command_receipt",
            "import_command_item",
            "import_command_request",
            "import_mapping",
            "import_source_business_reference",
            "import_candidate_route_revision",
            "import_session_item",
            "import_session",
        ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
        driver.execute(null, "ALTER TABLE import_candidate_decision_snapshot DROP COLUMN route_sequence", 0)
        // ... and the D-372 batch 5 v41 decision draft (`40.sqm`): the current schema carries the
        // table, so the edge would otherwise abort on an already-present object. It has no own
        // dependants, so the table drop is the whole requirement.
        driver.execute(null, "DROP TABLE IF EXISTS import_candidate_decision_draft", 0)
        // ... and the D-376 batch 1 v43 readable-fields edge (`42.sqm`): the snapshot is built
        // from the CURRENT schema, so the two mapping tables and the five appended columns must
        // go or the edge aborts on already-present objects/duplicate columns.
        driver.execute(null, "DROP TABLE IF EXISTS import_merchant_category_memory", 0)
        driver.execute(null, "DROP TABLE IF EXISTS import_payment_account_mapping", 0)
        // ... and the B16 v46->v47 suggestion owners (`46.sqm`): drop them from pre-v48 snapshots
        // so the migration creates them empty instead of aborting on already-present tables.
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dismissal", 0)
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dedupe_state", 0)
        listOf("account_link_key", "remark_text", "payment_method_text", "item_text", "counterparty_text").forEach { column ->
            driver.execute(null, "ALTER TABLE import_source_record DROP COLUMN $column", 0)
        }
        // ... and the B12 quick-entry template owners (43.sqm): both tables come from the
        // CURRENT schema fixture, so they must go before the pre-v44 migration recreates them.
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_one_tap_intent", 0)
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_template", 0)
        // ... and the B13 original-amount owners (44.sqm): both tables come from the CURRENT
        // schema fixture, so they must go before the pre-v45 migration recreates them.
        driver.execute(null, "DROP TABLE IF EXISTS transaction_annotation_original_amount", 0)
        driver.execute(null, "DROP TABLE IF EXISTS manual_create_request_original_amount", 0)
        // ... and the B14 recurring-bill owners (45.sqm): the fixture is built from the CURRENT
        // schema, so every child table must go before the v46 edge recreates it.
        listOf(
            "recurring_bill_occurrence_supersession",
            "recurring_bill_occurrence_link",
            "recurring_bill_auto_post_attempt",
            "recurring_bill_draft",
            "recurring_bill_reminder",
            "recurring_bill_match_candidate",
            "recurring_bill_occurrence_claim",
            "recurring_bill_occurrence",
            "recurring_bill_plan_revision",
            "recurring_bill_plan",
        ).forEach { table -> driver.execute(null, "DROP TABLE IF EXISTS $table", 0) }
    }

    private fun stageVersion(stage: Stage): Long =
        when (stage) {
            Stage.V35 -> LedgerDatabase.Schema.version.toLong()
            Stage.V34 -> 34L
            Stage.V33 -> 33L
        }

    // ------------------------------------------------------------------ equivalence probes

    /**
     * Reads BOTH seeded budget chains off a restored/migrated snapshot through the real store and
     * asserts the full immutable revision history FIELD BY FIELD. Revision 1's superseded limit,
     * the CLOSED revision's NULL limit and the independent CATEGORY chain are exactly the values a
     * "current config row only" read would lose.
     */
    private fun assertBothBudgetHistoriesReadBack(driver: SqlDriver) {
        val store = SqlDelightBudgetStore.forPlatformConfiguredDatabase(LedgerDatabase(driver))
        val settings = store.settingsHistory(LedgerId(ledgerId), budgetId)
        assertEquals(listOf(1L, 2L, 3L), settings.map { it.revisionNumber })
        assertEquals(listOf(false, false, true), settings.map { it.closed })
        assertEquals(listOf(100_000L, 150_000L, null), settings.map { it.limitMinorUnits })
        assertEquals(
            listOf("budget-request-1", "budget-request-2", "budget-request-3"),
            settings.map { it.requestId.value },
        )
        assertEquals(
            listOf("2026-03-05T02:00:00Z", "2026-03-05T02:00:00Z", "2026-03-05T02:00:00Z"),
            settings.map { it.createdAt },
        )
        val categorySettings = store.settingsHistory(LedgerId(ledgerId), categoryBudgetId)
        assertEquals(listOf(1L, 2L), categorySettings.map { it.revisionNumber })
        assertEquals(listOf(false, false), categorySettings.map { it.closed })
        assertEquals(listOf(80_000L, 90_000L), categorySettings.map { it.limitMinorUnits })
        assertEquals(
            listOf("budget-request-category-1", "budget-request-category-2"),
            categorySettings.map { it.requestId.value },
        )
        assertEquals(
            listOf("2026-03-05T02:00:00Z", "2026-03-05T02:00:00Z"),
            categorySettings.map { it.createdAt },
        )
    }

    /**
     * Non-vacuity guard for the restored copy's seeded owner rows: every [catalogOwnerTables],
     * [preferenceAndCounterpartyTables], [voidRestoreTables], [importIntakeTables],
     * [duplicateReviewTables], [reconciliationTables] and [noteUpdateReceiptTables] entry plus
     * `confirmed_expense_receipt` must hold at least one row, so `assertValueIdentical` compares data rather than two empty results. Without this, a
     * table the fixture never writes (for example the command tables, which bootstrap alone does not
     * populate) would "survive" the round-trip vacuously — the same trap
     * [aV33SnapshotMigratesThroughTheFullChainWithZeroBackfillAndSurvivingRows] rejects for the
     * budget tables.
     *
     * The expected `catalog_name_history` total is 7: five bootstrap seed revisions (three
     * accounts, two categories), one appended by the catalog rename, and one for the hidden
     * receivable account the counterparty port derives.
     */
    private fun assertCatalogOwnersReadBackNonVacuously(driver: SqlDriver) {
        catalogOwnerTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM catalog_command_request"),
            "the seeded catalog command claims exactly one request row",
        )
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM catalog_command_receipt"),
            "the seeded catalog command writes exactly one receipt",
        )
        // Five bootstrap seed revisions (three accounts, two categories), one appended by the
        // catalog rename, and one for the hidden receivable account the counterparty port derives.
        assertEquals(
            7L,
            countOn(driver, "SELECT count(*) FROM catalog_name_history"),
            "every seeded catalog and counterparty owner must keep its name-history revision",
        )
        // The receipt is compared on every leg too, so guard it against empty-vs-empty as well.
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM confirmed_expense_receipt"),
            "the manual expense confirmation receipt must survive every leg",
        )
        // Bootstrap stamps version 1; the accepted rename advances it by one.
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM catalog_version WHERE version = 2"),
            "the accepted catalog command must advance the catalog version to 2",
        )
        // The P7-02 preference/counterparty owners are compared on every leg, so guard them too.
        preferenceAndCounterpartyTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM counterparty_name_history"),
            "the counterparty create writes exactly one version-1 name-history row",
        )
        // The void/restore audit owners are compared on every leg too; the seeded cycle appends
        // one void fact then one restore fact, so the history itself must survive, not just the
        // current effective flag.
        voidRestoreTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        // The import intake owners are compared on every leg too. Between the two seeded intakes
        // (v1 ordinary plus v3 mixed payment) each entry holds at least one row, so a non-empty
        // check proves the intake lineage crossed rather than only the source row.
        importIntakeTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM import_candidate_payment_profile WHERE ledger_id = '$ledgerId'"),
            "the v3 intake writes exactly one payment profile for its candidate",
        )
        // The duplicate-disposition owners are compared on every leg too. The seeded duplicate must
        // keep BOTH its intake status row and the review's transition row, which is what proves the
        // disposition history crossed rather than only the candidate row.
        duplicateReviewTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM import_duplicate_status_history WHERE ledger_id = '$ledgerId'"),
            "the duplicate keeps its intake status row and the review's transition row",
        )
        // The matching/reconciliation owners are compared on every leg too. The confirmed link
        // must keep both histories, which is what proves the audit chain crossed.
        reconciliationTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM posting_reconciliation_history WHERE ledger_id = '$ledgerId'"),
            "the confirmed link writes the PENDING and CHECKED reconciliation history rows",
        )
        // The note-update receipt owners are compared on every leg too.
        noteUpdateReceiptTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        // The replacement copies the current version with version_number + 1, so the target keeps
        // BOTH its original version and the copy; only the current-version pointer moves.
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM transaction_version WHERE ledger_id = '$ledgerId' AND transaction_id = 'tx-note-update'"),
            "the note replacement must keep the original version and append the copy",
        )
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM transaction_void_fact WHERE ledger_id = '$ledgerId'"),
            "the void and the restore must both survive as separate audit facts",
        )
        assertEquals(
            listOf("void", "restore"),
            transactionVoidFactKinds(driver),
            "the void/restore history must keep its fact order",
        )
    }

    /**
     * Non-vacuity and value guard for the confirm-path owners ([importConfirmTables]) on one leg:
     * each table holds exactly the two seeded rows, and both rows read back FIELD BY FIELD the
     * inputs [seedConfirmPathChains] confirmed with — decision, candidate, expected content hash,
     * every decision-field column (NULL where the frozen CHECK shape demands NULL), both mixed leg
     * amounts, the confirmation timestamps, and the confirmation row's full identity chain
     * (confirmation id, request, candidate, status row, formal transaction, operation class).
     * Every query filters on `ledger_id` like the other owner guards.
     *
     * The mixed-payment group owners ([mixedPaymentGroupTables]) the same mixed confirm writes are
     * guarded here too: one head row and its two funding legs, read back FIELD BY FIELD against
     * the seeded split (asset 3000 + liability 2600 = the 5600 source total) and the frozen
     * provenance timestamp.
     */
    private fun assertConfirmPathOwnersReadBack(driver: SqlDriver) {
        importConfirmTables.forEach { table ->
            assertTrue(
                countOn(driver, "SELECT count(*) FROM $table WHERE ledger_id = '$ledgerId'") > 0L,
                "$table must hold seeded rows, otherwise its round-trip comparison is vacuous",
            )
        }
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM import_confirmation WHERE ledger_id = '$ledgerId'"),
            "each confirmed candidate keeps exactly one confirmation row",
        )
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM import_candidate_decision_snapshot WHERE ledger_id = '$ledgerId'"),
            "each confirm request keeps exactly one decision snapshot row",
        )
        val ordinaryHash =
            ImportContentFingerprint().digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, importRoundtripFacts)
        val mixedHash =
            ImportContentFingerprint()
                .digest(ImportRecordKind.MIXED_PAYMENT_SOURCE, importMixedPaymentFacts, importMixedPaymentProfile)
        assertEquals(
            listOf(
                "import-confirmation-roundtrip",
                "import-request-confirm-roundtrip",
                "import-candidate-roundtrip",
                "import-status-confirm-roundtrip",
                "tx-import-roundtrip",
                "creation",
                "2026-03-07T03:00:00+08:00",
            ),
            singleRowOn(
                driver,
                7,
                "SELECT confirmation_id, request_id, candidate_id, status_id, transaction_id, operation_class, confirmed_at " +
                    "FROM import_confirmation WHERE ledger_id = '$ledgerId' AND confirmation_id = 'import-confirmation-roundtrip'",
            ),
            "the ordinary confirmation row must read back exactly the seeded confirm inputs",
        )
        assertEquals(
            listOf(
                "import-confirmation-mixed-payment",
                "import-request-confirm-mixed-payment",
                "import-candidate-mixed-payment",
                "import-status-confirm-mixed-payment",
                "tx-import-mixed-payment",
                "creation",
                "2026-03-11T03:00:00+08:00",
            ),
            singleRowOn(
                driver,
                7,
                "SELECT confirmation_id, request_id, candidate_id, status_id, transaction_id, operation_class, confirmed_at " +
                    "FROM import_confirmation WHERE ledger_id = '$ledgerId' AND confirmation_id = 'import-confirmation-mixed-payment'",
            ),
            "the mixed-payment confirmation row must read back exactly the seeded confirm inputs",
        )
        assertEquals(
            listOf(
                "confirm",
                "import-candidate-roundtrip",
                ordinaryHash,
                "cat-local",
                "asset-payment-local",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "2026-03-07T03:00:00+08:00",
            ),
            singleRowOn(
                driver,
                13,
                "SELECT decision, candidate_id, expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, " +
                    "credit_liability_account_id, asset_account_id, original_transaction_id, asset_leg_minor, credit_leg_minor, explicit_confirmed_at " +
                    "FROM import_candidate_decision_snapshot WHERE ledger_id = '$ledgerId' AND request_id = 'import-request-confirm-roundtrip'",
            ),
            "the ordinary decision snapshot must keep the frozen OrdinaryFlow column shape field by field",
        )
        assertEquals(
            listOf(
                "confirm",
                "import-candidate-mixed-payment",
                mixedHash,
                "cat-local",
                null,
                null,
                null,
                "liability-credit-roundtrip",
                "asset-payment-local",
                null,
                "3000",
                "2600",
                "2026-03-11T03:00:00+08:00",
            ),
            singleRowOn(
                driver,
                13,
                "SELECT decision, candidate_id, expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, " +
                    "credit_liability_account_id, asset_account_id, original_transaction_id, asset_leg_minor, credit_leg_minor, explicit_confirmed_at " +
                    "FROM import_candidate_decision_snapshot WHERE ledger_id = '$ledgerId' AND request_id = 'import-request-confirm-mixed-payment'",
            ),
            "the mixed-payment decision snapshot must keep both leg amounts and the liability attribution",
        )
        // The mixed confirm's group owners (24.sqm created both tables before v33), guarded so
        // the SELECT * comparison above carries data and read back field by field: the head row
        // keeps the full identity chain and the normalized total, and each leg keeps its frozen
        // class, account and split amount.
        assertEquals(
            1L,
            countOn(driver, "SELECT count(*) FROM mixed_payment_group WHERE ledger_id = '$ledgerId'"),
            "the mixed confirm writes exactly one payment group head",
        )
        assertEquals(
            2L,
            countOn(driver, "SELECT count(*) FROM mixed_payment_group_leg WHERE ledger_id = '$ledgerId'"),
            "the mixed confirm writes exactly two funding legs",
        )
        assertEquals(
            listOf(
                ledgerId,
                "group-tx-import-mixed-payment",
                "import-candidate-mixed-payment",
                "tx-import-mixed-payment",
                "import-request-confirm-mixed-payment",
                "5600",
                "2026-03-11T03:00:00+08:00",
            ),
            singleRowOn(
                driver,
                7,
                "SELECT ledger_id, group_id, candidate_id, transaction_id, request_id, total_minor, generated_at " +
                    "FROM mixed_payment_group WHERE ledger_id = '$ledgerId'",
            ),
            "the mixed payment group head must read back exactly the seeded confirm inputs",
        )
        assertEquals(
            listOf(ledgerId, "group-tx-import-mixed-payment", "1", "asset", "asset-payment-local", "3000"),
            singleRowOn(
                driver,
                6,
                "SELECT ledger_id, group_id, leg_index, leg_class, account_id, amount_minor " +
                    "FROM mixed_payment_group_leg WHERE ledger_id = '$ledgerId' AND leg_index = 1",
            ),
            "the asset leg must read back exactly its seeded split half",
        )
        assertEquals(
            listOf(ledgerId, "group-tx-import-mixed-payment", "2", "liability", "liability-credit-roundtrip", "2600"),
            singleRowOn(
                driver,
                6,
                "SELECT ledger_id, group_id, leg_index, leg_class, account_id, amount_minor " +
                    "FROM mixed_payment_group_leg WHERE ledger_id = '$ledgerId' AND leg_index = 2",
            ),
            "the liability leg must read back exactly its seeded split half",
        )
    }

    /**
     * The formal commit the manual-expense creation callback returns if a replay ever wrongly
     * claims again. It mirrors the seeded `tx-annotated` chain id for id, so a re-created effect
     * fails on the primary keys of the already-present rows instead of quietly adding a second
     * economic effect; an equivalent replay never reaches it.
     */
    private fun replayedManualExpenseCommit(): ConfirmedManualExpenseCommit {
        val postingSet =
            assertIs<DomainResult.Success<PostingSet>>(
                PostingSet.create(
                    PostingSetId("tx-annotated-posting-set-1"),
                    listOf(
                        Posting(PostingId("tx-annotated-posting-0"), AccountId("expense-account-local"), Money.ofMinor(3_580, CurrencyUnit("CNY", 2))),
                        Posting(PostingId("tx-annotated-posting-1"), AccountId("asset-payment-local"), Money.ofMinor(-3_580, CurrencyUnit("CNY", 2))),
                    ),
                ),
            ).value
        return ConfirmedManualExpenseCommit(
            confirmationId = ConfirmationId("confirmation-tx-annotated"),
            transaction =
                assertIs<DomainResult.Success<FormalTransaction>>(
                    FormalTransaction.create(
                        transaction =
                            Transaction(
                                id = TransactionId("tx-annotated"),
                                ledgerId = LedgerId(ledgerId),
                                kind = TransactionKind.EXPENSE,
                                currentVersionId = TransactionVersionId("tx-annotated-version-1"),
                            ),
                        versions =
                            listOf(
                                TransactionVersion(
                                    id = TransactionVersionId("tx-annotated-version-1"),
                                    transactionId = TransactionId("tx-annotated"),
                                    versionNumber = 1,
                                    postingSetId = PostingSetId("tx-annotated-posting-set-1"),
                                    times = TransactionTimes.collapsed(Instant.parse("2026-03-05T02:00:00Z")),
                                ),
                            ),
                        postingSets = listOf(postingSet),
                    ),
                ).value,
        )
    }

    /**
     * The formal commit the Unknown-state creation returns on the source library: a fresh
     * `tx-unknown` chain with ids distinct from every seeded chain, so the committed-but-unobserved
     * request's economic effect is exactly one countable transaction the restore has to carry.
     */
    private fun unknownManualExpenseCommit(): ConfirmedManualExpenseCommit {
        val postingSet =
            assertIs<DomainResult.Success<PostingSet>>(
                PostingSet.create(
                    PostingSetId("tx-unknown-posting-set-1"),
                    listOf(
                        Posting(PostingId("tx-unknown-posting-0"), AccountId("expense-account-local"), Money.ofMinor(4_200, CurrencyUnit("CNY", 2))),
                        Posting(PostingId("tx-unknown-posting-1"), AccountId("asset-payment-local"), Money.ofMinor(-4_200, CurrencyUnit("CNY", 2))),
                    ),
                ),
            ).value
        return ConfirmedManualExpenseCommit(
            confirmationId = ConfirmationId("confirmation-tx-unknown"),
            transaction =
                assertIs<DomainResult.Success<FormalTransaction>>(
                    FormalTransaction.create(
                        transaction =
                            Transaction(
                                id = TransactionId("tx-unknown"),
                                ledgerId = LedgerId(ledgerId),
                                kind = TransactionKind.EXPENSE,
                                currentVersionId = TransactionVersionId("tx-unknown-version-1"),
                            ),
                        versions =
                            listOf(
                                TransactionVersion(
                                    id = TransactionVersionId("tx-unknown-version-1"),
                                    transactionId = TransactionId("tx-unknown"),
                                    versionNumber = 1,
                                    postingSetId = PostingSetId("tx-unknown-posting-set-1"),
                                    times = TransactionTimes.collapsed(Instant.parse("2026-03-06T02:00:00Z")),
                                ),
                            ),
                        postingSets = listOf(postingSet),
                    ),
                ).value,
        )
    }

    /**
     * Reads EVERY row of [table] on both files and compares them as values ([projection] defaults to
     * all columns). Row order comes from [deterministicOrder] — per table, because the four budget
     * tables need a key-based order rather than `rowid`.
     */
    private fun assertValueIdentical(
        sourcePath: String,
        snapshotPath: String,
        tables: List<String>,
        projection: (String) -> String? = { null },
    ) {
        tables.forEach { table ->
            val columns = projection(table) ?: "*"
            assertEquals(
                rowsOf(sourcePath, table, columns, deterministicOrder(table)),
                rowsOf(snapshotPath, table, columns, deterministicOrder(table)),
                "$table round-trip drift",
            )
        }
    }

    /**
     * Deterministic row order per table.
     *
     * `rowid` is NOT a contract for row order: `VACUUM` may renumber implicit rowids, so an
     * `ORDER BY rowid` comparison is not guaranteed by the format. It is stable in practice here
     * only because `VACUUM` copies rows in rowid order, which is why the snapshot this class takes
     * with `VACUUM INTO` currently reads back in the same order.
     *
     * The 11 08.A annotation tables and the manual/receipt tables therefore KEEP `ORDER BY rowid`
     * deliberately: their value assertions were already proven under that order and this batch must
     * not perturb them.
     *
     * The four budget tables instead order by their declared TEXT COMPOSITE primary key, because
     * that key IS a contract: it fully determines the order of these rows, unlike an implicit
     * rowid. They are new comparisons with no prior evidence to preserve, so the stronger ordering
     * costs nothing. Ordering by the full primary key is stable across VACUUM and across the
     * copy/migrate path.
     */
    private fun deterministicOrder(table: String): String =
        when (table) {
            "budget_config" -> "ledger_id, budget_id"
            "budget_command_request" -> "ledger_id, request_id"
            "budget_settings_history" -> "ledger_id, budget_id, revision_number"
            "budget_command_receipt" -> "ledger_id, request_id"
            // The catalog and posting-set owners have declared primary keys, which — like the
            // budget keys above — fully determine row order, unlike an implicit rowid that
            // VACUUM may renumber.
            "catalog_version" -> "ledger_id"
            "catalog_account" -> "ledger_id, account_id"
            "catalog_category" -> "ledger_id, category_id"
            "catalog_name_history" -> "ledger_id, owner_kind, owner_id, version_number"
            "catalog_command_request" -> "ledger_id, request_id"
            "catalog_command_receipt" -> "ledger_id, request_id"
            "posting_set" -> "posting_set_id"
            "entry_pin" -> "ledger_id, target_kind, target_id"
            "counterparty" -> "ledger_id, counterparty_id"
            "counterparty_name_history" -> "ledger_id, counterparty_id, version_number"
            "transaction_void_request" -> "ledger_id, request_id"
            "transaction_void_fact" -> "ledger_id, transaction_id, sequence"
            "transaction_void_receipt" -> "ledger_id, request_id"
            "import_request" -> "ledger_id, request_id"
            "import_source_record" -> "ledger_id, source_id"
            "import_evidence" -> "ledger_id, evidence_id"
            "import_candidate" -> "ledger_id, candidate_id"
            "import_candidate_requires_confirmation" -> "ledger_id, candidate_id, requirement_index"
            "import_candidate_payment_profile" -> "ledger_id, candidate_id"
            "import_candidate_status_history" -> "ledger_id, candidate_id, sequence"
            // The session pair has a declared composite primary key, so its declared key — not the
            // implicit rowid VACUUM may renumber — fixes the order of the v41 leg's comparison.
            "import_session" -> "ledger_id, input_ref"
            "import_session_item" -> "ledger_id, input_ref, record_ordinal"
            "import_confirmation" -> "ledger_id, confirmation_id"
            "import_candidate_decision_snapshot" -> "ledger_id, request_id"
            "import_receipt" -> "ledger_id, request_id"
            "mixed_payment_group" -> "ledger_id, group_id"
            "mixed_payment_group_leg" -> "ledger_id, group_id, leg_index"
            "import_duplicate_candidate" -> "ledger_id, candidate_id"
            "import_duplicate_status_history" -> "ledger_id, candidate_id, sequence"
            "import_duplicate_review_request" -> "ledger_id, request_id"
            "import_duplicate_review_snapshot" -> "ledger_id, request_id"
            "import_duplicate_review_receipt" -> "ledger_id, request_id"
            "evidence_projection" -> "ledger_id, projection_id"
            "evidence_link" -> "ledger_id, link_id"
            "evidence_link_history" -> "ledger_id, link_id, sequence"
            "posting_reconciliation" -> "ledger_id, reconciliation_id"
            "posting_reconciliation_history" -> "ledger_id, reconciliation_id, sequence"
            "reconciliation_request" -> "ledger_id, request_id"
            "reconciliation_request_snapshot" -> "ledger_id, request_id"
            "reconciliation_receipt" -> "ledger_id, request_id"
            "transaction_note_update_request" -> "ledger_id, request_id"
            "confirmed_transaction_note_update_receipt" -> "ledger_id, request_id"
            "transaction_note_update_request" -> "ledger_id, request_id"
            "confirmed_transaction_note_update_receipt" -> "ledger_id, request_id"
            "quick_entry_template" -> "ledger_id, template_id"
            "quick_entry_one_tap_intent" -> "ledger_id, intent_id"
            "transaction_annotation_original_amount" -> "ledger_id, transaction_id, annotation_revision"
            "manual_create_request_original_amount" -> "ledger_id, request_kind, request_id"
            "suggestion_dismissal" -> "ledger_id, dedupe_key"
            "suggestion_dedupe_state" -> "ledger_id, dedupe_key"
            else -> "rowid"
        }

    /**
     * All rows of [table] ([order] clause), the projected columns as stored values; NULL stays NULL.
     * The JDBC access rides the same `JdbcSqliteDriver` the rest of the module uses (a bare
     * `DriverManager.getConnection` has no registered sqlite driver in this JVM).
     */
    private fun rowsOf(
        path: String,
        table: String,
        columns: String,
        order: String,
    ): List<List<String?>> {
        val driver = JdbcSqliteDriver("jdbc:sqlite:$path")
        return try {
            driver.getConnection().createStatement().use { statement ->
                statement.executeQuery("SELECT $columns FROM $table ORDER BY $order").use { rows ->
                    buildList {
                        while (rows.next()) {
                            add((1..rows.metaData.columnCount).map { column -> rows.getString(column) })
                        }
                    }
                }
            }
        } finally {
            driver.close()
        }
    }

    /** The `fact_kind` values of the seeded void/restore facts, in append (sequence) order. */
    private fun transactionVoidFactKinds(driver: SqlDriver): List<String> =
        driver
            .executeQuery(
                null,
                "SELECT fact_kind FROM transaction_void_fact WHERE ledger_id = '$ledgerId' ORDER BY sequence",
                { cursor ->
                    app.cash.sqldelight.db.QueryResult
                        .Value(
                            buildList {
                                while (cursor.next().value) {
                                    add(requireNotNull(cursor.getString(0)))
                                }
                            },
                        )
                },
                0,
            ).value

    /**
     * The single row of a keyed owner query as stored values; NULL stays NULL. [columns] fixes the
     * projection width so a schema drift shows up as an assertion failure rather than a silent
     * truncation.
     */
    private fun singleRowOn(
        driver: SqlDriver,
        columns: Int,
        sql: String,
    ): List<String?> =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    check(cursor.next().value)
                    app.cash.sqldelight.db.QueryResult
                        .Value(
                            buildList {
                                repeat(columns) { index -> add(cursor.getString(index)) }
                            },
                        )
                },
                0,
            ).value

    private fun countOn(
        driver: SqlDriver,
        sql: String,
    ): Long =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    check(cursor.next().value)
                    app.cash.sqldelight.db.QueryResult
                        .Value(requireNotNull(cursor.getLong(0)))
                },
                0,
            ).value

    private fun columnInfo(
        driver: SqlDriver,
        table: String,
    ): List<String> =
        driver
            .executeQuery(
                null,
                "PRAGMA table_info($table)",
                { cursor ->
                    val rows =
                        buildList {
                            while (cursor.next().value) {
                                add("${cursor.getString(1)}|${cursor.getString(2)}|${cursor.getLong(3)}|${cursor.getLong(5)}")
                            }
                        }
                    app.cash.sqldelight.db.QueryResult
                        .Value(rows)
                },
                0,
            ).value

    /**
     * Every `import_session_item` guard trigger the file carries. `40.sqm` creates the UPDATE pair
     * and `41.sqm` the INSERT pair, so the count is the whole guard surface of the table.
     */
    private fun sessionItemGuardCountOn(driver: SqlDriver): Long =
        countOn(
            driver,
            "SELECT count(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'import_session_item_%'",
        )

    /** The `41.sqm` INSERT guard pair alone (the v42 addition), counted by name. */
    private fun sessionItemInsertGuardCountOn(driver: SqlDriver): Long =
        countOn(
            driver,
            "SELECT count(*) FROM sqlite_master WHERE type = 'trigger' AND name IN (" +
                "'import_session_item_selected_override_valid_insert', " +
                "'import_session_item_selected_override_duplicate_guard_insert')",
        )

    private fun tempDir(): File {
        val directory = Files.createTempDirectory("p708-restore-roundtrip").toFile()
        directory.deleteOnExit()
        return directory
    }

    private fun foreignKeyProperties(): java.util.Properties = java.util.Properties().apply { setProperty("foreign_keys", "true") }
}
