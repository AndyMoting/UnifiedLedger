package com.unifiedledger.android

import android.accessibilityservice.AccessibilityService
import android.app.Instrumentation
import android.app.UiAutomation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.BaseColumns
import android.provider.MediaStore
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.unifiedledger.application.CATALOG_MANAGED_CURRENCY
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualExpenseCommitIds
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualTransferCommitIds
import com.unifiedledger.application.ConfirmedManualTransferResult
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.DEFAULT_EXPENSE_LEAF_ID
import com.unifiedledger.application.DEFAULT_HIDDEN_EXPENSE_ACCOUNT_ID
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.ManualExpenseRequestIdentity
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.ManualTransferRequestIdentity
import com.unifiedledger.application.ManualTransferRequestSnapshot
import com.unifiedledger.application.ManualTransferTransactionFactory
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.export.readable.READABLE_EXPORT_SUGGESTED_NAME_PREFIX
import com.unifiedledger.application.export.readable.ReadableExportLegFacts
import com.unifiedledger.application.export.readable.readableExportAccountName
import com.unifiedledger.application.export.readable.readableExportAmountText
import com.unifiedledger.application.export.readable.readableExportCategoryPath
import com.unifiedledger.application.export.readable.readableExportKindLabel
import com.unifiedledger.application.export.readable.readableExportSourceLabel
import com.unifiedledger.application.export.readable.readableExportWallClockText
import com.unifiedledger.application.export.readable.resolveReadableExportPresentation
import com.unifiedledger.application.import.selfentry.SelfEntrySourceTokens
import com.unifiedledger.application.import.selfentry.SelfEntryTemplateGenerator
import com.unifiedledger.data.AndroidLedgerDatabaseHandle
import com.unifiedledger.data.createAndroidLedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.AccountTransferIds
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseCommand
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseIds
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.createAssetPaidOrdinaryExpense
import com.unifiedledger.ui.ImportFilePickResultChannel
import com.unifiedledger.ui.LedgerStorageLayout
import com.unifiedledger.ui.P503LedgerFacade
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Instant

/**
 * P8-07 Q2 flow 1 device support (design section 2, first row): the shared seed's device
 * equivalent, the two self-entry workbooks, the live-ledger read access and the system-picker
 * plumbing.
 *
 * WHY THIS FILE CARRIES NO TEST ANNOTATION: `tools/python/android_scale/inventory.py` enumerates
 * exactly one class per file that contains a test method, so this helper never enters the
 * inventory.
 *
 * THE SEED IS THE JVM SHARED SEED'S DEVICE EQUIVALENT. `P807SharedAcceptanceSeedWriterTest`
 * (`ledger-data/src/jvmTest`) writes a host-side SQLite file and is not on the androidTest
 * classpath. This file builds the SAME initial state on the device through the SAME production
 * entry points, over the app's own stable storage:
 * - the real default catalog seed plus two owned ASSET accounts created through the real catalog
 *   command (对账到账账户 = the transfer's destination, 退款到账账户 = the refundable expense's
 *   payment account);
 * - one confirmed `ACCOUNT_TRANSFER` of exactly 12.34 CNY (two legs, fee 0) at the shared seed's
 *   pinned instant 2026-10-14T04:00:00Z;
 * - one confirmed manual EXPENSE of exactly 21.00 CNY from 退款到账账户 into the default 早餐 leaf
 *   at 2026-10-15T02:00:00Z;
 * - one resolved import intake (source + evidence + pending candidate) for the transfer's
 *   destination leg as `transfer_flow_source`, written in one transaction.
 * The two transactions / four postings / one pending candidate counts, the exact balances and the
 * candidate status are ASSERTED before the app is launched, never assumed.
 *
 * THE STORAGE IS THE APP'S OWN, ON PURPOSE. A Q2 flow must drive the launched app's UI, so the
 * fixture seeds the storage `MainActivity` itself opens (`openAndroidStableStorageLedger` over the
 * target context) and then closes its graph. The case therefore has to be the FIRST case of its
 * shard process (no earlier app launch, no earlier ledger handle), which is why it is registered
 * first in `tools/ci/android-instrumented-inventory.txt`. The previous stable-storage state is
 * reset first (generations directory, active pointer, switch journal, legacy files), so a re-run
 * on an emulator that already holds this app's data still starts from the shared seed and never
 * from a prior run's writes. Only the disposable CI app's own storage is written.
 *
 * READ-BACK GOES THROUGH THE PRODUCT'S OWN RUNTIME ACCESSOR. After the launch the instrumentation
 * lives in the app's process and reads the ONE active graph through
 * `ledgerProcessHolderFor(context)?.ledger?.withFacade { ... }` — the same lease-scoped accessor
 * every business read/write uses. The formal snapshot is built from the production read use cases
 * (`queryCurrentState`, `queryTransactionDetail`, `queryImportReviewRows`), never from SQL.
 *
 * THE EXPORT ARTIFACT IS THE ONE NON-UI READ. The readable export's target is the system SAF
 * `CreateDocument` picker; after the user (here: UiAutomation) confirms the save, the bytes live
 * in the platform's Documents-provider storage and the app intentionally keeps no handle on them.
 * This file reads the committed file through the instrumentation's shell identity (`ls -t` /
 * `cat` under the platform Download/Documents roots) and parses it with the PRODUCTION
 * `BoundedXlsxReader`. The export's own UI steps stay real; only the artifact read crosses the
 * system-dialog boundary.
 */
internal object P807Q2Flow1Facts {
    /** The one grep-able device-evidence prefix of this flow. */
    const val PREFIX = "P807-Q2FLOW1"

    // The JVM shared seed's created ASSET accounts.
    const val RECONCILE_ACCOUNT_NAME = "对账到账账户"
    const val REFUND_ACCOUNT_NAME = "退款到账账户"

    // The JVM shared seed's transaction facts.
    const val TRANSFER_NOTE = "P807 对账样本转账"
    const val TRANSFER_MINOR = 1_234L
    const val REFUNDABLE_EXPENSE_NOTE = "P807 可退样本支出"
    const val REFUNDABLE_EXPENSE_MINOR = 2_100L

    val TRANSFER_INSTANT: Instant = Instant.parse("2026-10-14T04:00:00Z")
    val TRANSFER_CREATED_AT: Instant = Instant.parse("2026-10-14T04:05:00Z")
    val REFUNDABLE_EXPENSE_INSTANT: Instant = Instant.parse("2026-10-15T02:00:00Z")
    val REFUNDABLE_EXPENSE_CREATED_AT: Instant = Instant.parse("2026-10-15T02:05:00Z")
    val IMPORT_GENERATED_AT: Instant = Instant.parse("2026-10-14T04:01:00Z")

    // The JVM shared seed's fixed ids (a fresh device storage holds no collision).
    const val TRANSFER_TRANSACTION_ID = "p807-seed-transfer"
    const val TRANSFER_SOURCE_POSTING_ID = "p807-seed-transfer-out"
    const val TRANSFER_DESTINATION_POSTING_ID = "p807-seed-transfer-in"
    const val REFUNDABLE_EXPENSE_TRANSACTION_ID = "p807-seed-refundable-expense"
    const val SEEDED_CANDIDATE_ID = "p807-seed-import-candidate"
    const val SEEDED_SOURCE_ID = "p807-seed-import-source"
    const val SEEDED_EVIDENCE_ID = "p807-seed-import-evidence"
    const val SEEDED_STATUS_ID = "p807-seed-import-status"
    const val SEEDED_INPUT_REF = "p807-shared-seed-statement"

    // The flow's own import row: one parsed-and-matched self-entry row, confirmed below.
    const val WRONG_HEADER_FILE = "p807-q2-wrong-header.xlsx"
    const val CORRECT_FILE = "p807-q2-correct.xlsx"
    const val IMPORTED_AMOUNT_TEXT = "7.77"
    const val IMPORTED_AMOUNT_MINOR = 777L

    /** The shared seed's pending import candidate amount; the confirmation page must never carry it. */
    const val SEED_CANDIDATE_AMOUNT_MINOR = TRANSFER_MINOR
    const val IMPORTED_OCCURRED_AT_TEXT = "2026-11-02 10:00:00"
    const val IMPORTED_OCCURRED_AT_INSTANT = "2026-11-02T02:00:00Z"

    /**
     * The confirmed-date filter: P1-10 renders the custom window as two `YYYY-MM-DD` date fields
     * and resolves the inclusive end date to the half-open window
     * `[start 00:00, end+1d 00:00)` in the reporting zone, so this window contains only the
     * imported 2026-11-02 10:00 Shanghai row.
     */
    const val SEARCH_WINDOW_START = "2026-11-01"
    const val SEARCH_WINDOW_END = "2026-11-03"

    /**
     * The seed-only window. With P1-10's inclusive `YYYY-MM-DD` bounds it brackets BOTH seeded
     * Shanghai rows (2026-10-14 12:00 and 2026-10-15 10:00) and excludes the imported
     * 2026-11-02 10:00 row, so its result count can only be 2 when the window's upper end is
     * APPLIED — a surface that ignored it would answer 共 3 笔. The first window cannot observe
     * that end: its single row sits inside every plausible bound, so an ignored upper end would
     * still answer 共 1 笔.
     */
    const val SEARCH_SEED_WINDOW_START = "2026-10-01"
    const val SEARCH_SEED_WINDOW_END = "2026-10-20"

    /** The self-entry format row and its picker MIME filter (the product matrix is the source). */
    val SELF_ENTRY_FORMAT = ImportFormatCapabilities.SELF_ENTRY_XLSX
    val SELF_ENTRY_MIME: String = ImportFormatCapabilities.SELF_ENTRY_XLSX.mimeFilters.first()

    // UI copy mirrored as literals: these strings are internal to app-ui, which androidTest does
    // not see. A divergent copy fails the assertion instead of passing silently (the P805 mirror
    // discipline).
    const val HOME_SEARCH_CAPSULE = "搜索账目"
    const val DRAWER_OPEN_DESCRIPTION = "打开菜单"
    const val DRAWER_IMPORT_ROW = "导入账单"
    const val DRAWER_EXPORT_ROW = "导出账目"
    const val IMPORT_SCREEN_MARKER = "选择账单文件"

    /** D-376 batch 3B: the self-entry channel's full-width action after its row is selected. */
    const val PICK_FILE_BUTTON = "导入自填模板"
    const val INTAKE_BATCH_REJECTED = "文件解析失败（诊断码 STRUCTURE_MISMATCH），本次导入已中止。"

    /** D-376 三步 HIG 导入：成功入库后落在明细预览（会话范围只含本次 1 条候选）。 */
    const val PREVIEW_SESSION_TITLE_ONE = "共 1 笔明细"
    const val PREVIEW_SUMMARY_PREFIX = "可导入 "
    const val PREVIEW_CONFIRMED_BADGE = "已确认"
    const val COMPLETION_OK = "完成"
    const val COMPLETION_BODY_PREFIX = "成功导入 "
    const val BATCH_READY_EXPAND = "展开"
    const val BATCH_READY_EXPAND_DESCRIPTION = "展开可直接入账"
    const val CANDIDATE_DETAIL_TITLE = "候选详情"
    const val CANDIDATE_DECISION_COMPLETE = "决策已补全。"
    const val CANDIDATE_CHECKBOX_DESCRIPTION = "勾选候选"

    /** The detail-only selection-row copy; the checkbox is the single 勾选候选 node in its Row. */
    const val CANDIDATE_SELECTION_HINT = "勾选进入批量确认（须先补齐决策）"

    /** The imported self-entry row's kind line prefix (the imported 7.77 CNY candidate is ordinary_flow). */
    const val CANDIDATE_IMPORTED_META_PREFIX = "类型 普通收支"

    /**
     * The self-entry row names 一级分类 餐饮 + 二级分类 早餐, so the D-18/D-19 basis carries the full
     * path as its source text and resolves it through D-024's path disambiguation: the rendered
     * category line is `分类：餐饮/早餐 → 早餐（路径消歧）`.
     */
    const val CANDIDATE_MATCH_BASIS_CATEGORY = "分类：餐饮/早餐 → 早餐（路径消歧）"
    const val CANDIDATE_MATCH_BASIS_ACCOUNT = "资金账户：默认支付账户 → 默认支付账户"
    const val CANDIDATE_BATCH_ENTRY = "进入批量确认"
    const val BATCH_CONFIRM_TITLE = "批量确认"
    const val BATCH_BACK_BUTTON = "‹ 返回"
    const val REVIEW_SURFACE_MARKER = PREVIEW_SESSION_TITLE_ONE
    const val BATCH_AUTHORIZE_BUTTON = "确认入账（1 项）"
    const val SEARCH_WINDOW_HEADER = "时间窗"
    const val SEARCH_WINDOW_CUSTOM = "自定义起止"
    const val SEARCH_CUSTOM_START_LABEL = "开始日期"
    const val SEARCH_CUSTOM_END_LABEL = "结束日期（含当天）"
    const val SEARCH_KEYWORD_LABEL = "关键词（备注 / 商家名 / 分类名）"
    const val SEARCH_SUBMIT_DESCRIPTION = "提交搜索"

    /** The submitted-filter summary bar's re-open key (`P8_SEARCH_EDIT_FILTERS_LABEL`). */
    const val SEARCH_EDIT_FILTERS_LABEL = "修改筛选"

    /** The product's own unresolvable-custom-range copy (app-ui `P8_SEARCH_CUSTOM_INVALID_TEXT`). */
    const val SEARCH_CUSTOM_INVALID_TEXT = "请填写有效日期，且开始日期不能晚于结束日期。"
    const val SEARCH_RESULTS_ONE = "搜索结果 · 共 1 笔"
    const val SEARCH_RESULTS_TWO = "搜索结果 · 共 2 笔"

    /**
     * The transaction detail's toolbar title. HIG (§10.3) states it as the inline toolbar title `详情`;
     * the pre-HIG screen said `交易详情`, so this constant follows the rendered surface.
     */
    const val TRANSACTION_DETAIL_TITLE = "详情"

    /**
     * The HIG detail's two time-row labels (`higDetailFactRows` in `HigTransactionDetailScreen.kt`);
     * the P8 role words (`发生时间` / `统计时间`) are no longer rendered on this page.
     */
    const val TRANSACTION_DETAIL_OCCURRED_LABEL = "交易时间"
    const val TRANSACTION_DETAIL_STATISTICS_LABEL = "计入统计时间"

    /** The HIG detail's note-row label (`HIG_DETAIL_NOTE_LABEL`); rendered only for a non-blank note. */
    const val TRANSACTION_DETAIL_NOTE_LABEL = "商户 / 备注"

    /**
     * The transaction detail's back affordance. HIG's pushed page carries its exit in the inline
     * toolbar as the `‹ 上级` text button (§9.1), NOT as a `返回` button; the label is its tab word.
     */
    const val TRANSACTION_DETAIL_BACK_LABEL = "‹ 首页"
    const val EXPORT_START_BUTTON = "开始导出"
    const val EXPORT_SUCCESS_PREFIX_3 = "已导出 3 笔"

    /**
     * The readable-export surface's exit. 2026-12-12 外观迁移（D-375）：导出账目已换成推入页，返回是
     * 内容里的一行「‹ 上一页」，词仍是那个「返回」，节点文本带上推入页的箭头前缀，所以这里跟着渲染
     * 后的节点文本走（与 [TRANSACTION_DETAIL_BACK_LABEL] 同一种读法）。
     */
    const val BACK_LABEL = "‹ 返回"

    /** The self-entry template's frozen header is the generator's own constant (never a copy). */
    val SELF_ENTRY_HEADERS: List<String> = SelfEntryTemplateGenerator.HEADERS.toList()
}

// ------------------------------------------------------------------ the formal-ledger snapshot

/**
 * One read of the formal ledger through the production read use cases. `transactions`, `legs`,
 * `balances` and `candidates` are comparable strings, so a before/after equality is a whole
 * ledger-face equality rather than a row-count approximation.
 */
internal data class P807FormalSnapshot(
    val transactionTotal: Int,
    val transactions: List<String>,
    val legs: List<String>,
    val balances: List<String>,
    val candidates: List<String>,
) {
    fun logLine(): String =
        "tx=$transactionTotal postings=${legs.size} candidates=${candidates.size} " +
            "balances[${balances.joinToString(";")}] candidates[${candidates.joinToString(";")}]"

    fun pendingCandidateCount(): Int = candidates.count { it.contains("|pending_confirmation|") }

    fun candidateStatuses(): List<String> = candidates.map { it.split("|")[1] }.sorted()
}

/** Reads one whole formal snapshot through [facade]'s production read use cases. */
internal fun p807Q2Flow1ReadSnapshot(facade: P503LedgerFacade): P807FormalSnapshot {
    val state =
        when (val read = facade.queryCurrentState.query()) {
            is LedgerCurrentStateResult.Success -> read.state
            LedgerCurrentStateResult.InvalidState -> error("the seeded ledger read as InvalidState")
            LedgerCurrentStateResult.Unavailable -> error("the seeded ledger read as Unavailable")
        }
    val detailQuery = checkNotNull(facade.queryTransactionDetail) { "the production graph must wire the transaction detail read" }
    val transactions = mutableListOf<String>()
    val legs = mutableListOf<String>()
    state.transactions.sortedBy { it.transactionId.value }.forEach { row ->
        val detail =
            when (val read = detailQuery.query(row.transactionId)) {
                is TransactionDetailResult.Success -> read.detail
                TransactionDetailResult.NotFound -> error("transaction ${row.transactionId.value} is not in the current set")
                TransactionDetailResult.InvalidState -> error("transaction ${row.transactionId.value} read as InvalidState")
                TransactionDetailResult.Unavailable -> error("transaction ${row.transactionId.value} read as Unavailable")
            }
        transactions +=
            "${row.transactionId.value}|${row.kind}|${detail.occurredAt}|${detail.statisticsAt}|" +
            "${detail.note.orEmpty()}|legs=${row.postings.size}"
        detail.legs.forEach { leg ->
            legs +=
                "${row.transactionId.value}|${leg.postingId.value}|${leg.accountId.value}|${leg.accountName}|" +
                "${leg.amount.minorUnits}|${leg.amount.currency.code}|${leg.amount.currency.precision}|${leg.categoryName.orEmpty()}"
        }
    }
    val reviewRows = checkNotNull(facade.queryImportReviewRows) { "the production graph must wire the import review read" }
    val page =
        when (val read = reviewRows.queryPage(facade.ledgerId, 50L, null)) {
            is ImportReviewRowsPageResult.Page -> read
            ImportReviewRowsPageResult.Unavailable -> error("the import review read answered Unavailable")
        }
    val candidates =
        page.rows
            .map { row ->
                "${row.candidateId.value}|${row.candidateStatus}|${row.duplicateStatus?.name.orEmpty()}|" +
                    "${row.amountMinor}|${row.currencyCode.orEmpty()}"
            }.sorted()
    val balances =
        state.balances
            .map { balance ->
                "${balance.accountId.value}|${balance.currency.code}|${balance.currency.precision}|${balance.displayMinorUnits}"
            }.sorted()
    return P807FormalSnapshot(
        transactionTotal = state.transactionTotal,
        transactions = transactions,
        legs = legs,
        balances = balances,
        candidates = candidates,
    )
}

/** The imported transaction's detail, resolved as the single id the confirmation added. */
internal fun p807Q2Flow1AddedTransaction(
    facade: P503LedgerFacade,
    knownTransactionIds: Set<String>,
): TransactionDetail {
    val state =
        when (val read = facade.queryCurrentState.query()) {
            is LedgerCurrentStateResult.Success -> read.state
            LedgerCurrentStateResult.InvalidState -> error("the ledger read as InvalidState after the confirmation")
            LedgerCurrentStateResult.Unavailable -> error("the ledger read as Unavailable after the confirmation")
        }
    val addedIds = state.transactions.map { it.transactionId.value }.filterNot { it in knownTransactionIds }
    check(addedIds.size == 1) {
        "the confirmation must add exactly one transaction, added=${addedIds.sorted()} known=${knownTransactionIds.sorted()}"
    }
    val detailQuery = checkNotNull(facade.queryTransactionDetail) { "the production graph must wire the transaction detail read" }
    return when (val read = detailQuery.query(TransactionId(addedIds.single()))) {
        is TransactionDetailResult.Success -> read.detail
        TransactionDetailResult.NotFound -> error("the added transaction is not in the current set")
        TransactionDetailResult.InvalidState -> error("the added transaction read as InvalidState")
        TransactionDetailResult.Unavailable -> error("the added transaction read as Unavailable")
    }
}

/** One transaction's detail by its stable id (the same production read the added-row helper uses). */
internal fun p807Q2Flow1TransactionDetail(
    facade: P503LedgerFacade,
    transactionId: String,
): TransactionDetail {
    val detailQuery = checkNotNull(facade.queryTransactionDetail) { "the production graph must wire the transaction detail read" }
    return when (val read = detailQuery.query(TransactionId(transactionId))) {
        is TransactionDetailResult.Success -> read.detail
        TransactionDetailResult.NotFound -> error("transaction $transactionId is not in the current set")
        TransactionDetailResult.InvalidState -> error("transaction $transactionId read as InvalidState")
        TransactionDetailResult.Unavailable -> error("transaction $transactionId read as Unavailable")
    }
}

/** The added transaction's formal posting row, used to derive the expected export cells. */
internal fun p807Q2Flow1AddedPostingRow(
    facade: P503LedgerFacade,
    transactionId: String,
): CurrentVersionRow {
    val state =
        when (val read = facade.queryCurrentState.query()) {
            is LedgerCurrentStateResult.Success -> read.state
            LedgerCurrentStateResult.InvalidState -> error("the ledger read as InvalidState for the export row")
            LedgerCurrentStateResult.Unavailable -> error("the ledger read as Unavailable for the export row")
        }
    return checkNotNull(state.transactions.firstOrNull { it.transactionId.value == transactionId }) {
        "the added transaction must still be a current version row"
    }
}

/**
 * The EXACT readable-export row the production exporter must stream for [detail]: every cell is
 * derived through the exporter's own public contract functions and the live catalog, so the test
 * never hand-copies a presentation rule.
 */
internal data class P807ExpectedExportRow(
    val occurredAtText: String,
    val statisticsAtText: String,
    val kindLabel: String,
    val amountText: String,
    val currencyCode: String,
    val account1Name: String,
    val account2Name: String,
    val categoryPathText: String,
    val sourceLabel: String,
) {
    fun cells(): List<String> =
        listOf(
            occurredAtText,
            statisticsAtText,
            kindLabel,
            amountText,
            currencyCode,
            account1Name,
            account2Name,
            categoryPathText,
        )

    /** The complete A..J row: the eight derived cells, the ledger's note face and the J source cell. */
    fun rowCells(note: String): List<String> = cells() + note + sourceLabel

    fun logLine(): String = "exportRow[${cells().joinToString("|")}]"
}

internal fun p807Q2Flow1ExpectedExportRow(
    facade: P503LedgerFacade,
    detail: TransactionDetail,
): P807ExpectedExportRow {
    val catalog = facade.catalog
    val row = p807Q2Flow1AddedPostingRow(facade, detail.transactionId.value)
    val legFacts =
        row.postings.map { posting ->
            ReadableExportLegFacts(
                posting = posting,
                accountKind = catalog.accounts.firstOrNull { it.id == posting.accountId }?.kind,
                categoryId = catalog.categories.firstOrNull { it.postingAccountId == posting.accountId }?.id,
            )
        }
    val presentation = resolveReadableExportPresentation(row.kind, legFacts)
    check(presentation.resolved) { "the imported transaction's export presentation must resolve" }
    val currency = checkNotNull(presentation.currency) { "a resolved presentation must name its currency" }
    val minor = checkNotNull(presentation.amountMinor) { "a resolved presentation must carry its amount" }
    return P807ExpectedExportRow(
        occurredAtText = readableExportWallClockText(detail.occurredAt),
        statisticsAtText = readableExportWallClockText(detail.statisticsAt),
        kindLabel = readableExportKindLabel(row.kind),
        amountText = readableExportAmountText(minor, currency.precision),
        currencyCode = currency.code,
        account1Name = readableExportAccountName(catalog, presentation.account1).orEmpty(),
        account2Name = readableExportAccountName(catalog, presentation.account2).orEmpty(),
        categoryPathText = readableExportCategoryPath(catalog, presentation.categoryAnchorAccountId).orEmpty(),
        sourceLabel = readableExportSourceLabel(detail.creationEntry),
    )
}

// ------------------------------------------------------------------ the seed

/** The sealed starting state: the snapshot plus the ids the later legs compare against. */
internal data class P807SeededLedger(
    val initial: P807FormalSnapshot,
    val reconcileAccountId: AccountId,
    val refundAccountId: AccountId,
    val knownTransactionIds: Set<String>,
)

internal object P807Q2Flow1Seed {
    /**
     * Resets the app's ledger storage, seeds the shared initial state through the production
     * graph, asserts it and closes the graph so the launched app can open it. Call only in a
     * process that has not opened the ledger yet.
     */
    fun prepare(
        context: Context,
        log: (String) -> Unit,
    ): P807SeededLedger {
        val layout = scaleFixtureLayout(context)
        p807Q2Flow1RequireNoOpenLedgerHandle(layout.hostDirectory, log)
        p807Q2Flow1ResetLedgerStorage(context, layout, log)
        var handle: AndroidLedgerDatabaseHandle? = null
        val graph =
            openAndroidStableStorageLedger(
                context = context,
                importFilePickPort =
                    AndroidImportFilePickPort<Uri>(
                        launchOpenDocument = {},
                        resolveMetadata = { PickedSafFileMetadata(displayName = "", sizeBytes = null) },
                        openInputStream = { null },
                        onResult = {},
                    ),
                importPickChannel = ImportFilePickResultChannel(),
                openDriver = { name -> createAndroidLedgerDatabase(context, name).also { handle = it } },
            )
        try {
            val facade = graph.facade
            val ledgerId = facade.ledgerId
            val commands = checkNotNull(graph.catalogCommands) { "the production graph must wire the catalog commands" }
            val reconcileAccountId = p807Q2Flow1CreateAccount(commands, ledgerId, P807Q2Flow1Facts.RECONCILE_ACCOUNT_NAME, 1L)
            val refundAccountId = p807Q2Flow1CreateAccount(commands, ledgerId, P807Q2Flow1Facts.REFUND_ACCOUNT_NAME, 2L)
            // The catalog commands moved the authoritative catalog (two new ASSET accounts); the
            // session's read models rebuild from the reloaded authority, so the seed's read-back
            // below validates the transfer's and expense's legs against the CURRENT catalog instead
            // of a stale build-time snapshot (the composition roots' own post-command rule).
            checkNotNull(graph.catalogSession) { "the production graph must wire the catalog session" }.refresh()
            val databaseHandle = checkNotNull(handle) { "the graph open must capture its database handle" }
            val catalog =
                checkNotNull(databaseHandle.catalogStore.loadCurrent(ledgerId)) {
                    "the seeded ledger must carry its current catalog"
                }
            p807Q2Flow1CommitTransfer(databaseHandle, ledgerId, catalog, reconcileAccountId)
            p807Q2Flow1CommitRefundableExpense(databaseHandle, ledgerId, catalog, refundAccountId)
            p807Q2Flow1IntakeTransferEvidence(databaseHandle, ledgerId)

            val initial = p807Q2Flow1ReadSnapshot(facade)
            // The shared seed's exact starting facts: two transactions, four postings, one pending
            // candidate, and the exact balances the two writes moved.
            check(initial.transactionTotal == 2) {
                "the shared seed must start with 2 transactions, got ${initial.transactionTotal}: ${initial.logLine()}"
            }
            check(initial.legs.size == 4) {
                "the shared seed must start with 4 postings, got ${initial.legs.size}: ${initial.logLine()}"
            }
            check(initial.pendingCandidateCount() == 1) {
                "the shared seed must start with one pending import candidate: ${initial.logLine()}"
            }
            val expectedBalances =
                p807Q2Flow1Balances(
                    DEFAULT_MANAGEABLE_ACCOUNT_ID to -P807Q2Flow1Facts.TRANSFER_MINOR,
                    reconcileAccountId.value to P807Q2Flow1Facts.TRANSFER_MINOR,
                    refundAccountId.value to -P807Q2Flow1Facts.REFUNDABLE_EXPENSE_MINOR,
                    DEFAULT_HIDDEN_EXPENSE_ACCOUNT_ID to P807Q2Flow1Facts.REFUNDABLE_EXPENSE_MINOR,
                )
            check(initial.balances == expectedBalances) {
                "the shared seed's balances are not the exact seeded amounts: expected=$expectedBalances got=${initial.balances}"
            }
            log(
                "${P807Q2Flow1Facts.PREFIX} seed transactions=${initial.transactionTotal} postings=${initial.legs.size} " +
                    "candidates=${initial.candidates.size} balances=${initial.balances.joinToString(";")}",
            )
            return P807SeededLedger(
                initial = initial,
                reconcileAccountId = reconcileAccountId,
                refundAccountId = refundAccountId,
                knownTransactionIds =
                    setOf(
                        P807Q2Flow1Facts.TRANSFER_TRANSACTION_ID,
                        P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID,
                    ),
            )
        } finally {
            graph.close()
        }
    }
}

/** The exact balance snapshot text of one set of account/minor-unit pairs. */
internal fun p807Q2Flow1Balances(vararg expected: Pair<String, Long>): List<String> =
    expected
        .map { (accountId, minor) -> "$accountId|${CATALOG_MANAGED_CURRENCY.code}|${CATALOG_MANAGED_CURRENCY.precision}|$minor" }
        .sorted()

private fun p807Q2Flow1CreateAccount(
    commands: ExecuteCatalogCommand,
    ledgerId: LedgerId,
    name: String,
    expectedCatalogVersion: Long,
): AccountId =
    when (
        val result =
            commands.createAccount(
                ledgerId = ledgerId,
                name = name,
                kind = AccountKind.ASSET,
                expectedCatalogVersion = expectedCatalogVersion,
            )
    ) {
        is CatalogCommandResult.Accepted ->
            checkNotNull(result.receipt.createdManageableAccountId) { "an accepted CreateAccount must name the account it created" }
        else -> error("the shared seed's account [$name] must be created, got $result")
    }

private fun p807Q2Flow1CommitTransfer(
    handle: AndroidLedgerDatabaseHandle,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
    destinationAccountId: AccountId,
) {
    val snapshot =
        ManualTransferRequestSnapshot(
            ledgerId = ledgerId,
            sourceAccountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID),
            destinationAccountId = destinationAccountId,
            destinationCredit = Money.ofMinor(P807Q2Flow1Facts.TRANSFER_MINOR, CATALOG_MANAGED_CURRENCY),
            fee = Money.ofMinor(0L, CATALOG_MANAGED_CURRENCY),
            feeCategoryId = null,
            occurredAt = P807Q2Flow1Facts.TRANSFER_INSTANT,
            note = P807Q2Flow1Facts.TRANSFER_NOTE,
        )
    val ids =
        AccountTransferIds(
            transactionId = TransactionId(P807Q2Flow1Facts.TRANSFER_TRANSACTION_ID),
            versionId = TransactionVersionId("${P807Q2Flow1Facts.TRANSFER_TRANSACTION_ID}-version"),
            postingSetId = PostingSetId("${P807Q2Flow1Facts.TRANSFER_TRANSACTION_ID}-posting-set"),
            sourcePostingId = PostingId(P807Q2Flow1Facts.TRANSFER_SOURCE_POSTING_ID),
            destinationPostingId = PostingId(P807Q2Flow1Facts.TRANSFER_DESTINATION_POSTING_ID),
            feePostingId = PostingId("${P807Q2Flow1Facts.TRANSFER_TRANSACTION_ID}-fee"),
        )
    val result =
        handle.transferCommitPort.commitOnce(
            identity = ManualTransferRequestIdentity(ledgerId, RequestId("p807-device-transfer-request")),
            requestSnapshot = snapshot,
            createdAt = P807Q2Flow1Facts.TRANSFER_CREATED_AT,
        ) {
            ManualTransferTransactionFactory(catalog).create(
                snapshot,
                ConfirmedManualTransferCommitIds(
                    confirmationId = ConfirmationId("p807-device-transfer-confirmation"),
                    transferIds = ids,
                ),
            )
        }
    check(result is ConfirmedManualTransferResult.Created) { "the shared seed's transfer must be created, got $result" }
}

private fun p807Q2Flow1CommitRefundableExpense(
    handle: AndroidLedgerDatabaseHandle,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
    paymentAccountId: AccountId,
) {
    val amount = Money.ofMinor(P807Q2Flow1Facts.REFUNDABLE_EXPENSE_MINOR, CATALOG_MANAGED_CURRENCY)
    val snapshot =
        ManualExpenseRequestSnapshot(
            ledgerId = ledgerId,
            amount = amount,
            categoryId = CategoryId(DEFAULT_EXPENSE_LEAF_ID),
            paymentAccountId = paymentAccountId,
            occurredAt = P807Q2Flow1Facts.REFUNDABLE_EXPENSE_INSTANT,
            note = P807Q2Flow1Facts.REFUNDABLE_EXPENSE_NOTE,
        )
    val ids =
        ConfirmedManualExpenseCommitIds(
            confirmationId = ConfirmationId("p807-device-refundable-expense-confirmation"),
            expenseIds =
                AssetPaidOrdinaryExpenseIds(
                    transactionId = TransactionId(P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID),
                    versionId = TransactionVersionId("${P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID}-version"),
                    postingSetId = PostingSetId("${P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID}-posting-set"),
                    expensePostingId = PostingId("${P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID}-expense"),
                    paymentPostingId = PostingId("${P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID}-payment"),
                ),
        )
    val result =
        handle.commitPort.commitOnce(
            identity = ManualExpenseRequestIdentity(ledgerId, RequestId("p807-device-refundable-expense-request")),
            requestSnapshot = snapshot,
            createdAt = P807Q2Flow1Facts.REFUNDABLE_EXPENSE_CREATED_AT,
        ) {
            when (
                val created =
                    createAssetPaidOrdinaryExpense(
                        catalog = catalog,
                        command =
                            AssetPaidOrdinaryExpenseCommand(
                                ledgerId = ledgerId,
                                amount = amount,
                                categoryId = snapshot.categoryId,
                                paymentAccountId = paymentAccountId,
                                times = TransactionTimes.collapsed(snapshot.occurredAt),
                                note = snapshot.note,
                            ),
                        ids = ids.expenseIds,
                    )
            ) {
                is DomainResult.Success ->
                    DomainResult.Success(
                        ConfirmedManualExpenseCommit(
                            confirmationId = ids.confirmationId,
                            transaction = created.value,
                        ),
                    )
                is DomainResult.Failure -> created
            }
        }
    check(result is ConfirmedManualExpenseResult.Created) { "the shared seed's refundable expense must be created, got $result" }
}

private fun p807Q2Flow1IntakeTransferEvidence(
    handle: AndroidLedgerDatabaseHandle,
    ledgerId: LedgerId,
) {
    val intake =
        ExecuteImportIntake(
            commitPort = handle.importSpineStore,
            idSource =
                object : ImportIntakeIdSource {
                    override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
                        require(requiredDuplicateIds == 0) { "the shared seed has no prior import sources to duplicate" }
                        return ImportIntakeIds(
                            sourceId = ImportSourceId(P807Q2Flow1Facts.SEEDED_SOURCE_ID),
                            evidenceId = ImportEvidenceId(P807Q2Flow1Facts.SEEDED_EVIDENCE_ID),
                            candidateId = ImportCandidateId(P807Q2Flow1Facts.SEEDED_CANDIDATE_ID),
                            statusHistoryId = ImportStatusHistoryId(P807Q2Flow1Facts.SEEDED_STATUS_ID),
                        )
                    }
                },
            fingerprint = ImportContentFingerprint(),
        )
    val result =
        intake.execute(
            ImportIntakeRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId("p807-device-import-request")),
                inputRef = P807Q2Flow1Facts.SEEDED_INPUT_REF,
                recordOrdinal = 0,
                recordKind = ImportRecordKind.TRANSFER_FLOW_SOURCE,
                facts =
                    ImportSourceFacts(
                        amountMinor = P807Q2Flow1Facts.TRANSFER_MINOR,
                        currencyCode = CATALOG_MANAGED_CURRENCY.code,
                        currencyPrecision = CATALOG_MANAGED_CURRENCY.precision,
                        occurredAt = P807Q2Flow1Facts.TRANSFER_INSTANT.toString(),
                        directionToken = "in",
                        statusToken = "settled",
                        fundingState = ImportFundingState.SETTLED,
                        fundingRuleId = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                        fundingRuleVersion = 1,
                    ),
                completeness = ImportCompleteness.VALID_COMPLETE,
                candidateGeneratedAt = P807Q2Flow1Facts.IMPORT_GENERATED_AT.toString(),
            ),
        )
    check(result is ImportIntakeResult.Accepted) { "the shared seed's evidence intake must be accepted, got $result" }
}

// ------------------------------------------------------------------ live-ledger read access

/** Reads through the launched app's ONE runtime owner (the lease-scoped production accessor). */
internal class P807Q2Flow1Ledger(
    private val context: Context,
) {
    fun <T> read(block: (P503LedgerFacade) -> T): T {
        val holder =
            checkNotNull(ledgerProcessHolderFor(context)) {
                "the launched app must expose the process-scoped runtime holder"
            }
        val scope = checkNotNull(holder.ledger) { "the launched runtime must have reached Ready" }
        return checkNotNull(scope.withFacade { facade, _ -> block(facade) }) {
            "the runtime lease could not be acquired"
        }
    }

    fun snapshot(): P807FormalSnapshot = read(::p807Q2Flow1ReadSnapshot)
}

// ------------------------------------------------------------------ self-entry workbooks

/**
 * One minimal six-part OOXML workbook shaped like the production template generator (the
 * `SelfEntryAndroidInstrumentedTest` synthetic builder's layout). The header row is always the
 * generator's own frozen [P807Q2Flow1Facts.SELF_ENTRY_HEADERS]; [rows] are the data rows, the
 * amount column carrying exact decimal text in `<v>` and every other cell a shared string (the
 * D-16.3 contract).
 */
internal fun p807Q2Flow1SelfEntryWorkbook(rows: List<List<String>>): ByteArray =
    p807Q2Flow1Xlsx(
        headerCells = P807Q2Flow1Facts.SELF_ENTRY_HEADERS,
        rows = rows,
    )

/** The wrong-header workbook: row 1 carries only eight of the frozen nine header cells. */
internal fun p807Q2Flow1WrongHeaderWorkbook(): ByteArray =
    p807Q2Flow1Xlsx(
        headerCells = P807Q2Flow1Facts.SELF_ENTRY_HEADERS.dropLast(1),
        rows = listOf(listOf("支出")),
    )

/** The correct one-row workbook the flow confirms. */
internal fun p807Q2Flow1CorrectWorkbook(): ByteArray =
    p807Q2Flow1SelfEntryWorkbook(
        listOf(
            listOf(
                "支出",
                P807Q2Flow1Facts.IMPORTED_OCCURRED_AT_TEXT,
                P807Q2Flow1Facts.IMPORTED_AMOUNT_TEXT,
                // 币种 carries the frozen CNY token, NOT blank. A blank cell raises
                // REQUIRED_FACT_UNRESOLVED(currency) (SelfEntryXlsxParser), which demotes the record
                // to VALID_INCOMPLETE; the spine then persists the candidate status as "incomplete"
                // (pending_confirmation requires VALID_COMPLETE + funding SETTLED), the review
                // surfaces 来源事实不完整——不可确认, and the row is never selectable. The
                // generator's own EXAMPLE_ROWS leave this cell blank, so the token is taken from
                // SelfEntrySourceTokens rather than from the examples.
                SelfEntrySourceTokens.CURRENCY_CNY,
                "餐饮",
                "早餐",
                "默认支付账户",
                "",
                "",
            ),
        ),
    )

private fun p807Q2Flow1Xlsx(
    headerCells: List<String>,
    rows: List<List<String>>,
): ByteArray {
    val sharedStrings = LinkedHashSet<String>()
    sharedStrings.addAll(headerCells)
    rows.forEach { sharedStrings.addAll(it) }
    val index = sharedStrings.withIndex().associate { (position, value) -> value to position }

    fun sharedCell(value: String): String = "<c t=\"s\"><v>${index.getValue(value)}</v></c>"

    val sheet = StringBuilder(XML_DECLARATION)
    sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
    sheet.append("<row r=\"1\">")
    headerCells.forEach { header -> sheet.append(sharedCell(header)) }
    sheet.append("</row>")
    rows.forEachIndexed { rowIndex, cells ->
        sheet.append("<row r=\"").append(rowIndex + 2).append("\">")
        cells.forEachIndexed { columnIndex, value ->
            if (columnIndex == AMOUNT_COLUMN) {
                sheet.append("<c><v>").append(value).append("</v></c>")
            } else {
                sheet.append(sharedCell(value))
            }
        }
        sheet.append("</row>")
    }
    sheet.append("</sheetData></worksheet>")

    val sharedStringsXml =
        StringBuilder(XML_DECLARATION)
            .append("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"")
            .append(sharedStrings.size)
            .append("\" uniqueCount=\"")
            .append(sharedStrings.size)
            .append("\">")
            .apply { sharedStrings.forEach { item -> append("<si><t>").append(item).append("</t></si>") } }
            .append("</sst>")

    val parts =
        linkedMapOf(
            CONTENT_TYPES_PART to CONTENT_TYPES_XML,
            ROOT_RELS_PART to ROOT_RELS_XML,
            WORKBOOK_PART to WORKBOOK_XML,
            WORKBOOK_RELS_PART to WORKBOOK_RELS_XML,
            SHARED_STRINGS_PART to sharedStringsXml.toString(),
            SHEET_PART to sheet.toString(),
        )
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        parts.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

// ------------------------------------------------------------------ Downloads fixtures

/** Inserts fixture files into the platform Download collection so the system picker can open them. */
internal class P807Q2Flow1Downloads(
    private val resolver: ContentResolver,
) {
    private val inserted = mutableListOf<Uri>()

    fun insert(
        name: String,
        mime: String,
        bytes: ByteArray,
    ): Uri {
        val values =
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
                "the fixture file [$name] must be insertable into the Download collection"
            }
        try {
            val stream: OutputStream =
                checkNotNull(resolver.openOutputStream(uri, "w")) { "the fixture file [$name] must open for write" }
            stream.use { it.write(bytes) }
            val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            check(resolver.update(uri, published, null, null) == 1) { "the fixture file [$name] must be published" }
        } catch (failure: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
        inserted += uri
        return uri
    }

    fun deleteAll() {
        inserted.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
        inserted.clear()
    }
}

// ------------------------------------------------------------------ command + exported-file read

/**
 * One device command through the instrumentation's shell identity. THE PLATFORM RUNS NO SHELL:
 * sdk 36's `UiAutomationConnection` hands the string to `Runtime.getRuntime().exec(command)`
 * (`UiAutomationConnection.java:552`), and `Runtime.exec(String)` splits it with a `StringTokenizer`
 * (`Runtime.java:530`). Quotes are literal characters, `2>`/`;`/`$?` are argv tokens and nothing
 * expands `*`, so every command below is a bare argv with no shell syntax and the glob characters
 * belong to the invoked command (`find`). This is also why an earlier read missed: its quoted paths
 * reached `ls` as literal text and its `echo "exit=$?"` never ran.
 *
 * stdout and stderr ride separate descriptors. `executeShellCommandRwe` is public API in the sdk 37
 * stubs (`android-37.0/android-stubs-src.jar`, `android/app/UiAutomation.java`:
 * `@NonNull ParcelFileDescriptor[] executeShellCommandRwe(String)`), returning (out, in, err), so
 * the call is compiled directly — no reflection, because the stub proves the method is not hidden —
 * and a refusal lands on its own line instead of being lost. The public API exposes no exit status,
 * so none is invented. Bytes come back untouched (the workbook read needs them); a failed call
 * becomes the stderr text so the diagnostic chain survives.
 */
internal fun p807Q2Flow1Command(
    automation: UiAutomation,
    argv: String,
): Pair<ByteArray, ByteArray> {
    val result =
        runCatching {
            val descriptors = automation.executeShellCommandRwe(argv)
            // Closing the write side immediately gives the child EOF on stdin; nothing reads it.
            runCatching { descriptors[1].close() }
            val stdout = ParcelFileDescriptor.AutoCloseInputStream(descriptors[0]).use { stream -> stream.readBytes() }
            val stderr = ParcelFileDescriptor.AutoCloseInputStream(descriptors[2]).use { stream -> stream.readBytes() }
            stdout to stderr
        }
    return result.getOrElse { failure -> ByteArray(0) to "executeShellCommandRwe failed: $failure".toByteArray(Charsets.UTF_8) }
}

/** The text face of one command stream; diagnostics only, never the export file's bytes. */
private fun p807Q2Flow1CommandText(bytes: ByteArray): String = String(bytes, Charsets.UTF_8).trim()

/**
 * The roots a SAF `CreateDocument` save can land in on this platform: the two logical roots in both
 * alias spellings, because the shell identity's `/sdcard` and `/storage/emulated/0` views need not
 * expose the same thing.
 */
private val EXPORT_ROOTS =
    listOf(
        "/sdcard/Download",
        "/storage/emulated/0/Download",
        "/sdcard/Documents",
        "/storage/emulated/0/Documents",
    )

/**
 * One listing pass over [EXPORT_ROOTS]: every absolute export path the command channel can see,
 * with one log line per root (argv, the paths found, stderr). It is the freshness gate's and the
 * pinned read's single source of truth, and it never reads file bytes.
 */
internal fun p807Q2Flow1ExportFiles(
    automation: UiAutomation,
    log: (String) -> Unit,
): List<String> {
    val files = mutableListOf<String>()
    for (root in EXPORT_ROOTS) {
        val argv = "find $root -maxdepth 1 -name ${READABLE_EXPORT_SUGGESTED_NAME_PREFIX}*.xlsx -print"
        val (out, err) = p807Q2Flow1Command(automation, argv)
        val paths = p807Q2Flow1CommandText(out).lines().map { it.trim() }.filter { it.isNotEmpty() }
        log(
            "${P807Q2Flow1Facts.PREFIX} exportList root=$root argv=[$argv] found=${paths.size} " +
                "paths=[${paths.joinToString(" ¦ ")}] err=[${p807Q2Flow1CommandText(err)}]",
        )
        files += paths
    }
    return files
}

/**
 * Removes every export file an earlier run left in [EXPORT_ROOTS] and then PROVES the removal: a
 * second listing pass must be empty, or the run stops here. Freshness is a precondition of the
 * pinned read, so a failed cleanup cannot stay a log line that a successful read papers over.
 * `find` needs no shell. This device write belongs to the ONE-SHOT CI AVD: the flow owns the whole
 * device and deletes nothing but files carrying the product's own export-name prefix.
 */
internal fun p807Q2Flow1ClearExportFiles(
    automation: UiAutomation,
    log: (String) -> Unit,
) {
    for (root in EXPORT_ROOTS) {
        val argv = "find $root -maxdepth 1 -name ${READABLE_EXPORT_SUGGESTED_NAME_PREFIX}*.xlsx -print -delete"
        val (out, err) = p807Q2Flow1Command(automation, argv)
        log(
            "${P807Q2Flow1Facts.PREFIX} exportReset root=$root argv=[$argv] " +
                "removed=[${p807Q2Flow1CommandText(out)}] err=[${p807Q2Flow1CommandText(err)}]",
        )
    }
    val leftovers = p807Q2Flow1ExportFiles(automation, log)
    check(leftovers.isEmpty()) {
        "the export roots must hold no export file after the freshness cleanup, got ${leftovers.size}:\n" +
            leftovers.joinToString("\n")
    }
}

/** One MediaStore Downloads row, carried as a diagnostic channel rather than the expected reader. */
private data class P807ExportMediaRow(
    val id: Long,
    val name: String,
    val relativePath: String,
    val pending: Int,
    val owner: String,
) {
    fun logText(): String = "id=$id name=$name relativePath=$relativePath pending=$pending owner=$owner"
}

/**
 * Every Downloads row, newest first, with the five columns that make a miss attributable. The
 * selection is empty on purpose and the prefix filter runs in Kotlin: this case inserts its two
 * fixture files into the same Download collection before the app starts, so a row count here is
 * evidence about the collection, never proof about the export file. The collection is therefore
 * logged only — see [p807Q2Flow1LogExportMediaRows] — and no bytes are taken from it.
 */
private fun p807Q2Flow1ExportMediaRows(resolver: ContentResolver): List<P807ExportMediaRow> {
    val projection =
        arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_PENDING,
            MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
        )
    val rows = mutableListOf<P807ExportMediaRow>()
    val cursor =
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )
    cursor?.use { open ->
        val idColumn = open.getColumnIndexOrThrow(BaseColumns._ID)
        val nameColumn = open.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val pathColumn = open.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
        val pendingColumn = open.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING)
        val ownerColumn = open.getColumnIndexOrThrow(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        while (open.moveToNext()) {
            rows +=
                P807ExportMediaRow(
                    id = open.getLong(idColumn),
                    name = open.getString(nameColumn).orEmpty(),
                    relativePath = open.getString(pathColumn).orEmpty(),
                    pending = open.getInt(pendingColumn),
                    owner = open.getString(ownerColumn).orEmpty(),
                )
        }
    }
    return rows
}

/**
 * The Downloads collection as EVIDENCE ONLY: five columns, no SQL LIKE, a client-side prefix
 * filter, one line per matching row and the open attempt. This case inserts its two fixture rows
 * into the same collection before the app starts, so rows here can neither prove nor disprove the
 * export file's presence; the pinned listing/read below is the only positive channel, and nothing
 * is returned from here even when a row exists.
 */
private fun p807Q2Flow1LogExportMediaRows(
    resolver: ContentResolver,
    record: (String) -> Unit,
) {
    val query = runCatching { p807Q2Flow1ExportMediaRows(resolver) }
    val rows = query.getOrNull()
    if (rows == null) {
        record("${P807Q2Flow1Facts.PREFIX} exportRead media query failed error=${query.exceptionOrNull()}")
        return
    }
    record("${P807Q2Flow1Facts.PREFIX} exportRead media query rows=${rows.size}")
    val matches = rows.filter { row -> row.name.startsWith(READABLE_EXPORT_SUGGESTED_NAME_PREFIX) }
    record("${P807Q2Flow1Facts.PREFIX} exportRead media prefixMatches=${matches.size}")
    for (row in matches) {
        record("${P807Q2Flow1Facts.PREFIX} exportRead media row ${row.logText()}")
        val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row.id)
        val opened = runCatching { resolver.openInputStream(uri)?.use { stream -> stream.readBytes().size } ?: 0 }
        val detail = opened.getOrNull()?.let { size -> "bytes=$size" } ?: "error=${opened.exceptionOrNull()}"
        record("${P807Q2Flow1Facts.PREFIX} exportRead media open uri=$uri $detail")
    }
}

/**
 * The workbook the picker just wrote, read from ONE positively identified path. The read is
 * fail-closed: a listing pass must name exactly ONE export file across [EXPORT_ROOTS] — a stale,
 * duplicated or absent file stops the run instead of being papered over — that file's own root is
 * the only root read, and the bytes must be non-empty. The alias roots can spell the same physical
 * file twice, so identity is the file NAME and the first root in [EXPORT_ROOTS] order owns it; the
 * other spellings are logged. `find <root> … -exec cat {} +` hands each match to cat as its OWN
 * argument, so a platform duplicate-counter name with a space stays whole. The three probes
 * (channel alive, directory readable, any file) and the Downloads collection are DIAGNOSTICS: what
 * they can see is never evidence that the pinned read may proceed.
 */
internal fun p807Q2Flow1NewestExportFile(
    automation: UiAutomation,
    resolver: ContentResolver,
    log: (String) -> Unit,
): ByteArray {
    val diagnostics = mutableListOf<String>()

    fun record(line: String) {
        log(line)
        diagnostics += line
    }

    fun probe(
        label: String,
        argv: String,
    ) {
        val (out, err) = p807Q2Flow1Command(automation, argv)
        record(
            "${P807Q2Flow1Facts.PREFIX} exportRead $label argv=[$argv] " +
                "out=[${p807Q2Flow1CommandText(out)}] err=[${p807Q2Flow1CommandText(err)}]",
        )
    }

    // ---- discriminating probes: channel alive, directory readable, file present
    probe("probe sdcard", "ls -d /sdcard")
    probe("probe download", "ls -d /sdcard/Download")
    probe("probe listing", "find /sdcard/Download -maxdepth 1 -name ${READABLE_EXPORT_SUGGESTED_NAME_PREFIX}*.xlsx -print")
    p807Q2Flow1LogExportMediaRows(resolver) { line -> record(line) }

    // ---- the pinned read: exactly one file name must be listed, and only its own root is read
    val files = p807Q2Flow1ExportFiles(automation) { line -> record(line) }
    val names = files.map { path -> path.substringAfterLast('/') }.distinct()
    if (names.size != 1) {
        error(
            "the export listing must carry exactly one file after the save, got ${files.size} paths / ${names.size} names; " +
                "one line per diagnostic:\n" + diagnostics.joinToString("\n"),
        )
    }
    val name = names.single()
    val root = EXPORT_ROOTS.firstOrNull { candidate -> files.any { path -> path == "$candidate/$name" } }
    if (root == null) {
        error(
            "the listed export file [$name] sits under none of $EXPORT_ROOTS; " +
                "one line per diagnostic:\n" + diagnostics.joinToString("\n"),
        )
    }
    val path = "$root/$name"
    record(
        "${P807Q2Flow1Facts.PREFIX} exportRead pinned name=$name root=$root " +
            "aliases=[${files.filter { listed -> listed != path }.joinToString(" ¦ ")}]",
    )
    val argv = "find $root -maxdepth 1 -name ${READABLE_EXPORT_SUGGESTED_NAME_PREFIX}*.xlsx -exec cat {} +"
    val (out, err) = p807Q2Flow1Command(automation, argv)
    if (out.isEmpty()) {
        error(
            "the listed export file [$path] read back empty via [$argv] err=[${p807Q2Flow1CommandText(err)}]; " +
                "one line per diagnostic:\n" + diagnostics.joinToString("\n"),
        )
    }
    record("${P807Q2Flow1Facts.PREFIX} exportRead hit via=find-cat root=$root path=$path bytes=${out.size}")
    return out
}

// ------------------------------------------------------------------ the UI driver

/**
 * The flow's UI driver: the real app through [AndroidScaleUi] (the launch/drawer/scroll/click
 * discipline the scale suite already uses) plus the platform SAF picker windows. Every step is an
 * accessibility action or an injected gesture on a real node; no application service stands in for
 * a user action.
 */
internal class P807Q2Flow1Ui(
    private val instrumentation: Instrumentation,
    private val log: (String) -> Unit,
) {
    val ui = AndroidScaleUi(instrumentation) {}

    private val automation: UiAutomation = instrumentation.uiAutomation

    // ---- app surface

    fun launch() {
        ui.launch()
    }

    fun awaitHomeCapsule(timeoutMillis: Long = HOME_TIMEOUT_MILLIS): Boolean = runCatching { ui.await(timeoutMillis) { ui.has(P807Q2Flow1Facts.HOME_SEARCH_CAPSULE) } }.isSuccess

    fun openImport() {
        ui.openImportViaDrawer()
        awaitAppText(P807Q2Flow1Facts.IMPORT_SCREEN_MARKER)
    }

    fun openDrawerRow(rowText: String) {
        ui.click(P807Q2Flow1Facts.DRAWER_OPEN_DESCRIPTION)
        ui.click(rowText)
    }

    fun awaitAppText(
        textPrefix: String,
        timeoutMillis: Long = NODE_TIMEOUT_MILLIS,
    ) {
        try {
            ui.await(timeoutMillis) { ui.has(textPrefix, prefix = true) }
        } catch (failure: IllegalStateException) {
            val dump = dumpUiSnapshot("awaitAppText:$textPrefix")
            throw IllegalStateException(
                "awaitAppText('$textPrefix') missed its ${timeoutMillis}ms deadline; ${summarizeDump(dump)}",
                failure,
            )
        }
    }

    fun hasAppText(textPrefix: String): Boolean = ui.has(textPrefix, prefix = true)

    /**
     * A BOUNDED negative assertion over the VISIBLE app tree: no node carries a text starting with
     * [prefix]. The tree is sampled [ABSENCE_SAMPLES] times with [POLL_MILLIS] between passes, so a
     * row that is still on screen — or still inside the list's composed window — is caught. It is a
     * SECOND guard, not the judgement: the result-surface count (共 N 笔) is the primary evidence,
     * because a LazyColumn composes rows ahead of the viewport and a fixed sample count cannot see
     * everything, so this helper only reports what leaks into the sampled tree. The first offending
     * text is returned and logged, so the caller's assertNull fails with the row that leaked instead
     * of a bare false; the sample count is fixed, so it never waits for an absence that will not
     * become observable.
     */
    fun awaitNoAppText(prefix: String): String? {
        repeat(ABSENCE_SAMPLES) { sample ->
            appNodes().firstOrNull { node -> textOf(node).startsWith(prefix) }?.let { node ->
                log("${P807Q2Flow1Facts.PREFIX} absence violated prefix=[$prefix] sample=$sample text=[${textOf(node)}]")
                return textOf(node)
            }
            SystemClock.sleep(POLL_MILLIS)
        }
        return null
    }

    /**
     * Leaves the batch surface back to the HIG import preview. Under D-376 the completed batch
     * lands on the preview with a completion sheet in front; its 「完成」 acknowledges the sheet and
     * reveals the preview list. If the sheet is absent (a non-HIG fallback), the surface's own back
     * affordance or the system back is used. The preview's counted title is awaited after each
     * attempt, so reaching the surface is observed, never assumed.
     */
    fun returnToReviewSurface(timeoutMillis: Long = NODE_TIMEOUT_MILLIS): Boolean {
        fun atReview(): Boolean = ui.has(P807Q2Flow1Facts.REVIEW_SURFACE_MARKER, prefix = true)
        if (runCatching { ui.await(timeoutMillis) { ui.has(P807Q2Flow1Facts.COMPLETION_OK) } }.isSuccess) {
            appNodes().firstOrNull { textOf(it).startsWith(P807Q2Flow1Facts.COMPLETION_BODY_PREFIX) }?.let { body ->
                log("${P807Q2Flow1Facts.PREFIX} completion ${textOf(body)}")
            }
            log("${P807Q2Flow1Facts.PREFIX} acknowledging the completion sheet with ${P807Q2Flow1Facts.COMPLETION_OK}")
            ui.click(P807Q2Flow1Facts.COMPLETION_OK)
            if (runCatching { ui.await(timeoutMillis) { atReview() } }.isSuccess) {
                log("${P807Q2Flow1Facts.PREFIX} review surface reached after the completion sheet")
                return true
            }
        }
        if (atReview()) return true
        repeat(2) { attempt ->
            val backButton = appNodes().firstOrNull { textOf(it) == P807Q2Flow1Facts.BATCH_BACK_BUTTON }
            if (backButton != null) {
                log("${P807Q2Flow1Facts.PREFIX} batch page ${P807Q2Flow1Facts.BATCH_BACK_BUTTON} attempt=$attempt ${describeNode(backButton)}")
                tap(backButton)
            } else if (ui.has(P807Q2Flow1Facts.BATCH_CONFIRM_TITLE, prefix = true)) {
                log("${P807Q2Flow1Facts.PREFIX} batch page without a ${P807Q2Flow1Facts.BATCH_BACK_BUTTON} node, system back attempt=$attempt")
                back()
            }
            if (runCatching { ui.await(timeoutMillis) { atReview() } }.isSuccess) {
                log("${P807Q2Flow1Facts.PREFIX} review surface reached attempt=$attempt")
                return true
            }
            settle()
        }
        log("${P807Q2Flow1Facts.PREFIX} review surface never reached; surface=${surfaceTitle()}")
        dumpUiSnapshot("returnToReviewSurface")
        return false
    }

    /** The visible lead texts of the current surface (the surface title's evidence on a miss). */
    fun surfaceTitle(): String =
        appNodes()
            .map { textOf(it) }
            .filter { it.isNotBlank() }
            .take(6)
            .joinToString(" ¦ ")

    fun clickApp(text: String) {
        ui.click(text)
    }

    /**
     * Establishes the selection of THIS detail's candidate. The click target is NOT the window's
     * first 勾选候选 node: the review list can stay in the tree behind the detail, and its first
     * selectable row is the seed's 12.34 transfer_flow candidate — clicking that by description is
     * how an earlier attempt confirmed the wrong candidate (the observed dump: 12.34 moved to
     * 已确认 / 已拒绝, the imported 7.77 still 待确认). The checkbox is instead anchored
     * STRUCTURALLY on the detail-only hint copy 「勾选进入批量确认（须先补齐决策）」: both sit in
     * the same Row, so the checkbox is the single 勾选候选 node inside the hint's nearest ancestor
     * that contains exactly one. The postcondition is the detail's own entry (exact text
     * 进入批量确认), not the checkbox's read-back (D-338).
     */
    fun selectImportedCandidateForBatch(): Boolean {
        if (findDetailBatchEntry() != null) {
            log("${P807Q2Flow1Facts.PREFIX} selection already established (the detail's batch entry is present)")
            return true
        }
        repeat(SELECTION_CLICK_ATTEMPTS) { attempt ->
            val hint = appNodes().firstOrNull { textOf(it) == P807Q2Flow1Facts.CANDIDATE_SELECTION_HINT }
            val checkbox = hint?.let(::selectionCheckboxAnchoredOn)
            if (hint == null || checkbox == null) {
                log("${P807Q2Flow1Facts.PREFIX} detail selection row absent attempt=$attempt hint=${hint != null}")
                settle()
                return@repeat
            }
            log("${P807Q2Flow1Facts.PREFIX} detail checkbox attempt=$attempt ${describeNode(checkbox)} hint=${bounds(hint)}")
            tap(checkbox)
            if (runCatching { ui.await(PICKER_RETURN_TIMEOUT_MILLIS) { findDetailBatchEntry() != null } }.isSuccess) {
                log("${P807Q2Flow1Facts.PREFIX} detail selection established attempt=$attempt")
                return true
            }
        }
        log("${P807Q2Flow1Facts.PREFIX} detail selection never established")
        dumpUiSnapshot("selectImportedCandidateForBatch")
        return false
    }

    /**
     * The checkbox of the detail's selection Row: structurally the single 勾选候选 node inside the
     * [anchor]'s nearest ancestor that holds any, else the one in that ancestor sitting on the
     * anchor's own band and to its left (the Row's checkbox-then-copy order). The detail-only
     * anchor keeps the list's checkboxes out of the choice.
     */
    private fun selectionCheckboxAnchoredOn(anchor: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val band = bounds(anchor)
        var current: AccessibilityNodeInfo? = anchor.parent
        repeat(5) {
            val container = current ?: return null
            val boxes = collectNodes(container).filter { descriptionOf(it) == P807Q2Flow1Facts.CANDIDATE_CHECKBOX_DESCRIPTION }
            if (boxes.size == 1) return boxes.single()
            if (boxes.isNotEmpty()) {
                return boxes
                    .filter { box ->
                        val boxBounds = bounds(box)
                        boxBounds.centerY() in band.top..band.bottom && boxBounds.right <= band.left
                    }.minByOrNull { box -> kotlin.math.abs(bounds(box).centerY() - band.centerY()) }
            }
            current = container.parent
        }
        return null
    }

    /** The detail's own entry: its visible text is exactly the token (the list entry appends a count). */
    private fun findDetailBatchEntry(): AccessibilityNodeInfo? = appNodes().firstOrNull { node -> textOf(node) == P807Q2Flow1Facts.CANDIDATE_BATCH_ENTRY }

    /**
     * Clicks the detail's batch entry by its EXACT text — never a prefix, and not the list-side
     * entry (whose text carries 「（N 项）」 while its contentDescription shares the token). The
     * node is read back and logged before the click, then the batch page is awaited.
     */
    fun enterBatchConfirmation(timeoutMillis: Long = NODE_TIMEOUT_MILLIS): Boolean {
        val appeared = runCatching { ui.await(timeoutMillis) { findDetailBatchEntry() != null } }.isSuccess
        val entry = findDetailBatchEntry()
        if (!appeared || entry == null) {
            log("${P807Q2Flow1Facts.PREFIX} detail batch entry absent windows=${describePickerWindows()}")
            dumpUiSnapshot("enterBatchConfirmation:absent")
            return false
        }
        log("${P807Q2Flow1Facts.PREFIX} detail batch entry ${describeNode(entry)}")
        tap(entry)
        val opened = runCatching { ui.await(timeoutMillis) { ui.has(P807Q2Flow1Facts.BATCH_CONFIRM_TITLE, prefix = true) } }.isSuccess
        if (!opened) {
            log("${P807Q2Flow1Facts.PREFIX} batch page never opened windows=${describePickerWindows()}")
            dumpUiSnapshot("enterBatchConfirmation:page")
        }
        return opened
    }

    /**
     * Reaches a target that may sit below the fold, find-or-scroll: `ui.seek` itself looks before
     * it scrolls, so the list path is unchanged. Only when that fails do we classify the miss — a
     * surface with a scrollable container gets one final loud seek; a short surface (the candidate
     * detail) gets one bounded render wait and then fails with the window dump. The old shape
     * scrolled unconditionally and died with "scroll container absent" before the target was ever
     * looked for; probing the container up front instead would let a stale tree report a false
     * "no container" on a scrollable review list.
     */
    fun seekApp(
        textPrefix: String,
        maxScrolls: Int = 40,
    ) {
        if (ui.has(textPrefix, prefix = true)) return
        repeat(SEEK_ATTEMPTS) {
            if (runCatching { ui.seek(textPrefix, forward = true, maxScrolls = maxScrolls) }.isSuccess) return
            SystemClock.sleep(1_000)
        }
        if (runCatching { ui.scrollable() }.isSuccess) {
            withUiDump("seekApp:$textPrefix") { ui.seek(textPrefix, forward = true, maxScrolls = maxScrolls) }
            return
        }
        if (runCatching { ui.await(SEEK_SHORT_SURFACE_TIMEOUT_MILLIS) { ui.has(textPrefix, prefix = true) } }.isSuccess) return
        withUiDump("seekApp:$textPrefix") {
            error("seekApp('$textPrefix'): the target is absent and the current surface has no scrollable container")
        }
    }

    fun settle() {
        ui.settle()
    }

    /** Scrolls the HIG import entry surface back to its 「导入账单」 title. */
    fun backToImportTop() {
        repeat(SEEK_ATTEMPTS) {
            if (runCatching { ui.seekBackToTop("导入账单", maxSteps = 24, stride = 0.5f) }.isSuccess) return
            SystemClock.sleep(1_000)
        }
        withUiDump("backToImportTop") { ui.seekBackToTop("导入账单", maxSteps = 24, stride = 0.5f) }
    }

    /** Scrolls the current surface back until [marker] is visible again (a top-anchored affordance). */
    fun scrollBackTo(marker: String) {
        repeat(SEEK_ATTEMPTS) {
            if (runCatching { ui.seekBackToTop(marker, maxSteps = 24) }.isSuccess) return
            SystemClock.sleep(1_000)
        }
        withUiDump("scrollBackTo:$marker") { ui.seekBackToTop(marker, maxSteps = 24) }
    }

    /**
     * Leaves the current in-app surface through the system back channel. Under the HIG three-step
     * import shell, Back unwinds PREVIEW -> ENTRY -> home (and dismisses a completion sheet first),
     * so the helper keeps issuing bounded back actions until the home capsule is observed.
     */
    fun backToHome() {
        if (runCatching { ui.await(500) { ui.has(P807Q2Flow1Facts.HOME_SEARCH_CAPSULE) } }.isSuccess) return
        repeat(4) { attempt ->
            back()
            if (runCatching { ui.await(3_000) { ui.has(P807Q2Flow1Facts.HOME_SEARCH_CAPSULE) } }.isSuccess) return
            log("${P807Q2Flow1Facts.PREFIX} back attempt=$attempt not yet home; surface=${surfaceTitle()}")
        }
        error("${P807Q2Flow1Facts.PREFIX} bounded back actions never returned to the home overview")
    }

    fun back() {
        check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
            "the system back action was refused"
        }
        SystemClock.sleep(800)
    }

    fun appNodes(): List<AccessibilityNodeInfo> = ui.nodes(ui.root()).filter { it.isVisibleToUser }

    fun findAppNode(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? = appNodes().firstOrNull(predicate)

    fun tap(node: AccessibilityNodeInfo) {
        ui.clickNode(node)
    }

    fun textOf(node: AccessibilityNodeInfo): String = node.text?.toString().orEmpty()

    fun descriptionOf(node: AccessibilityNodeInfo): String = node.contentDescription?.toString().orEmpty()

    fun bounds(node: AccessibilityNodeInfo): Rect = Rect().also(node::getBoundsInScreen)

    // ---- import format row + picker

    /**
     * Selects the self-entry channel row and taps the single full-width 「导入自填模板」 action, then
     * waits for the picker window. D-376 batch 3B replaced the per-format 选择文件 buttons with one
     * channel action that follows the selected row, so the row must be selected first.
     */
    fun pickSelfEntryFormat(): Boolean {
        val formatName = P807Q2Flow1Facts.SELF_ENTRY_FORMAT.displayName
        repeat(2) {
            runCatching { seekApp(formatName) }
            val format = findAppNode { textOf(it) == formatName }
            if (format == null) {
                settle()
                return@repeat
            }
            tap(format)
            settle()
            // The action follows the channel list, so bring it on screen before looking it up.
            runCatching { seekApp(P807Q2Flow1Facts.PICK_FILE_BUTTON) }
            val action = findAppNode { textOf(it) == P807Q2Flow1Facts.PICK_FILE_BUTTON }
            if (action != null) {
                tap(action)
                // The click only staged the platform pick; the REQUIRED effect is the picker
                // window taking the foreground. Waiting for it turns a refused click into a
                // bounded false instead of a 60s downstream text timeout with no cause.
                val pickerShown = awaitPickerWindow(PICKER_WINDOW_TIMEOUT_MILLIS)
                log("${P807Q2Flow1Facts.PREFIX} formatPick name=$formatName pickerShown=$pickerShown windows=${describePickerWindows()}")
                return pickerShown
            }
            settle()
        }
        return false
    }

    /**
     * Drives the REAL system SAF picker to the given fixture file and waits until the pick has
     * actually RETURNED (the picker released the foreground to the app).
     *
     * THE CLICK TARGET MATTERS (an observed failure). The row is matched by EXACT text, as
     * `AndroidScaleUi.selectSafFixtureOnce` does. A substring/contentDescription match could land
     * on the document's thumbnail, and a tap inside DocumentsUI's preview region runs
     * `QuickViewIntentBuilder` and starts an ACTION_VIEW: the picker stays foreground, no result is
     * delivered, the app never resumes, and the next text await dies 60s later with no cause. The
     * exact-text title node is outside that preview region, so the click is a regular pick.
     */
    fun pickImportFile(
        fileName: String,
        timeoutMillis: Long = PICKER_TIMEOUT_MILLIS,
    ): Boolean {
        if (!awaitPickerWindow(PICKER_WINDOW_TIMEOUT_MILLIS)) {
            log("${P807Q2Flow1Facts.PREFIX} picker window absent file=$fileName windows=${describePickerWindows()}")
            dumpUiSnapshot("pickImportFile:window:$fileName")
            return false
        }
        repeat(PICKER_CLICK_ATTEMPTS) { attempt ->
            val row = awaitPickerRow(fileName, timeoutMillis)
            if (row == null) {
                log("${P807Q2Flow1Facts.PREFIX} picker row absent file=$fileName attempt=$attempt windows=${describePickerWindows()}")
                dumpUiSnapshot("pickImportFile:row:$fileName")
                return false
            }
            log("${P807Q2Flow1Facts.PREFIX} picker row file=$fileName attempt=$attempt ${describeNode(row)}")
            tap(row)
            if (awaitPickerReturned(PICKER_RETURN_TIMEOUT_MILLIS)) {
                log("${P807Q2Flow1Facts.PREFIX} picker returned file=$fileName attempt=$attempt")
                return true
            }
            log(
                "${P807Q2Flow1Facts.PREFIX} picker did not return file=$fileName attempt=$attempt " +
                    "pickerForeground=${pickerForeground()} appForeground=${appForeground()} " +
                    "windows=${describePickerWindows()}",
            )
            // A viewer/quick-view can take the foreground instead of the pick: back out to the
            // picker (bounded) before the retry, so the retry clicks the picker it can see.
            if (!pickerForeground()) {
                runCatching { automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
                awaitPickerForeground(PICKER_WINDOW_TIMEOUT_MILLIS)
            }
        }
        dumpUiSnapshot("pickImportFile:return:$fileName")
        return false
    }

    /**
     * Confirms the readable export's CreateDocument picker: clicks the platform Save action in the
     * documentsui window and waits until the picker hands the foreground back. This is the one
     * system-dialog step with no in-repo precedent (see the file note); the waits are bounded and a
     * failure dumps the whole window picture instead of only a label list.
     */
    fun saveExportFile(timeoutMillis: Long = PICKER_TIMEOUT_MILLIS): Boolean {
        if (!awaitPickerWindow(PICKER_WINDOW_TIMEOUT_MILLIS)) {
            log("${P807Q2Flow1Facts.PREFIX} export picker window absent windows=${describePickerWindows()}")
            dumpUiSnapshot("saveExportFile:window")
            return false
        }
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var navigationSteps = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            val nodes = pickerRoots().flatMap(::collectNodes).filter { it.isVisibleToUser }
            val save = nodes.firstOrNull { textOf(it) in SAVE_LABELS || descriptionOf(it) in SAVE_LABELS }
            if (save != null) {
                log(
                    "${P807Q2Flow1Facts.PREFIX} export picker save ${describeNode(save)} " +
                        "labels=${nodes.map { textOf(it) }.filter { it.isNotBlank() }.take(20)}",
                )
                tap(save)
                if (awaitPickerReturned(PICKER_RETURN_TIMEOUT_MILLIS)) {
                    log("${P807Q2Flow1Facts.PREFIX} export picker returned")
                    return true
                }
                log("${P807Q2Flow1Facts.PREFIX} export picker still foreground windows=${describePickerWindows()}")
                dumpUiSnapshot("saveExportFile:return")
                return false
            }
            if (navigationSteps < PICKER_NAVIGATION_STEPS) {
                val downloads = nodes.firstOrNull { textOf(it) in DOWNLOAD_ROOT_LABELS || descriptionOf(it) in DOWNLOAD_ROOT_LABELS }
                val rootsButton = nodes.firstOrNull { descriptionOf(it) in ROOTS_LABELS }
                when {
                    downloads != null -> {
                        tap(downloads)
                        navigationSteps++
                        SystemClock.sleep(800)
                    }
                    rootsButton != null -> {
                        tap(rootsButton)
                        navigationSteps++
                        SystemClock.sleep(800)
                    }
                    else -> SystemClock.sleep(POLL_MILLIS)
                }
            } else {
                SystemClock.sleep(POLL_MILLIS)
            }
        }
        log("${P807Q2Flow1Facts.PREFIX} export picker save found=false windows=${describePickerWindows()}")
        dumpUiSnapshot("saveExportFile:save")
        return false
    }

    // ---- text fields (the search condition area)

    /** How many editable fields the current screen exposes (the search form's keyword/start/end). */
    fun editableFieldCount(): Int = editableNodes().size

    /**
     * Forces the tree current before a read. The client accessibility cache answers the pre-write
     * node until an event invalidates it, and only a MISS goes through the forcing passes in
     * `AndroidScaleUi.findNode` (`root.refresh()` with bypassCache, then the rate-limited reset),
     * so the sentinel is a guaranteed miss (the same pattern Flow3 uses for its custom-window
     * fields).
     */
    private fun refreshTreeForRead() {
        ui.has(REFRESH_SENTINEL)
    }

    /**
     * Sets one editable field's text and VERIFIES the value landed. On these Compose fields
     * ACTION_SET_TEXT can be accepted without writing anything (observed accepted=true /
     * landed=false), so the path escalates inside the same attempt: focus + SetText, then
     * tap-to-focus, clear and inject the characters as key events; only a refreshed read-back of
     * the value counts. Every attempt dismisses the IME first and re-reads the tree, so the
     * keyboard reflow / stale client cache cannot turn a landed write into a false negative.
     * [fromBottom] counts from the LAST visible field upward (1 = the last field).
     */
    fun setFieldText(
        fromBottom: Int,
        text: String,
    ): Boolean {
        repeat(FIELD_INPUT_ATTEMPTS) { attempt ->
            runCatching { hideKeyboardIfShown() }
            refreshTreeForRead()
            val fields = editableNodes()
            val index = fields.size - fromBottom
            if (index < 0 || index >= fields.size) {
                log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom fields=${fields.size} index=$index attempt=$attempt absent")
                return false
            }
            val node = fields[index]
            log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom index=$index fields=${fields.size} attempt=$attempt ${describeField(node)}")
            if (textOf(node) == text) {
                log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom attempt=$attempt landed=true via=already-set value=$text")
                return true
            }
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
            val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
            val accepted = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            if (awaitFieldValueAt(fromBottom, text)) {
                log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom accepted=$accepted landed=true via=action attempt=$attempt value=$text")
                return true
            }
            // The Compose field can accept ACTION_SET_TEXT without writing the value (observed:
            // accepted=true, landed=false), so the retry drives the editor the way a user does:
            // tap for focus, clear what is there, then inject the characters as key events.
            log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom accepted=$accepted landed=false via=action attempt=$attempt; typing into the field")
            refreshTreeForRead()
            val freshFields = editableNodes()
            val freshNode = freshFields.getOrNull(freshFields.size - fromBottom)
            if (freshNode == null) {
                log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom fields=${freshFields.size} attempt=$attempt absent-after-refresh")
                return@repeat
            }
            tap(freshNode)
            SystemClock.sleep(POLL_MILLIS)
            refreshTreeForRead()
            val currentFields = editableNodes()
            val existing = currentFields.getOrNull(currentFields.size - fromBottom)?.let(::textOf).orEmpty()
            clearFocusedField(maxOf(existing.length, CLEAR_MIN_DELETES))
            val typed = typeTextEvents(text)
            log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom typed=$typed attempt=$attempt value=$text")
            if (awaitFieldValueAt(fromBottom, text)) {
                log("${P807Q2Flow1Facts.PREFIX} setField fromBottom=$fromBottom landed=true via=keys attempt=$attempt value=$text")
                return true
            }
        }
        dumpUiSnapshot("setField:$text")
        return false
    }

    /**
     * Sets the field that belongs to [label] and verifies the refreshed read-back is exactly
     * [text]. The HIG/miuix search fields are addressed by their label row rather than by
     * position, so the custom window's adjacent date fields can never be confused when the
     * keyboard or the invalid-range warning reflows the form. The IME is dismissed before
     * seeking and typing, the label is scrolled into view, and every value judgement forces a
     * fresh tree read ([refreshTreeForRead]) because the client cache can keep answering the
     * pre-write node.
     */
    fun setFieldByLabel(
        label: String,
        text: String,
    ): Boolean {
        repeat(FIELD_INPUT_ATTEMPTS) { attempt ->
            runCatching { hideKeyboardIfShown() }
            runCatching { bringLabelIntoView(label) }
            refreshTreeForRead()
            val location = locateField(appNodes(), label)
            if (location == null) {
                log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt field=absent surface=${surfaceTitle()}")
                return false
            }
            val node = location.node
            log(
                "${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt basis=${location.basis} " +
                    "labelBounds=${location.labelBounds} fieldBounds=${location.fieldBounds} ${describeField(node)}",
            )
            if (textOf(node) == text) {
                log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt landed=true via=already-set value=[$text]")
                return true
            }
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
            val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
            val accepted = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            if (awaitFieldValue(label, text)) {
                log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt accepted=$accepted landed=true via=action value=[$text]")
                return true
            }
            log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt accepted=$accepted landed=false via=action; clearing and typing")
            if (typeIntoLabeledField(label, text)) {
                log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] attempt=$attempt landed=true via=keys value=[$text]")
                return true
            }
        }
        dumpUiSnapshot("setField:$label")
        return false
    }

    /**
     * Brings [label] into the viewport of the current vertical scroll form. The form is a plain
     * one-way scroll column, so the direction is taken from the label node's own bounds against
     * the root viewport rather than assuming the target is below: a field above the current
     * position must scroll backward, while a field below scrolls forward.
     */
    private fun bringLabelIntoView(label: String) {
        if (ui.has(label, prefix = true)) return
        repeat(LABEL_SCROLL_ATTEMPTS) {
            refreshTreeForRead()
            if (ui.has(label, prefix = true)) return
            val root = ui.root()
            val viewport = root?.let(::bounds)
            val target =
                root?.let { r ->
                    ui.nodes(r).firstOrNull { node -> textOf(node) == label || descriptionOf(node) == label }
                }
            val targetBounds = target?.let(::bounds)
            val forward =
                when {
                    viewport != null && targetBounds != null -> targetBounds.top >= viewport.bottom
                    else -> true
                }
            runCatching { ui.scroll(forward = forward, fraction = 0.3f) }
            SystemClock.sleep(POLL_MILLIS)
        }
        runCatching { seekApp(label) }
    }

    /** The key-event channel for one labeled field: tap for focus, clear it, type, verify fresh. */
    private fun typeIntoLabeledField(
        label: String,
        text: String,
    ): Boolean {
        refreshTreeForRead()
        val node = locateField(appNodes(), label)?.node ?: return false
        tap(node)
        SystemClock.sleep(POLL_MILLIS)
        refreshTreeForRead()
        val existing = locateField(appNodes(), label)?.node?.let(::textOf).orEmpty()
        clearFocusedField(maxOf(existing.length, CLEAR_MIN_DELETES))
        val typed = typeTextEvents(text)
        log("${P807Q2Flow1Facts.PREFIX} setField label=[$label] typed=$typed value=[$text]")
        return awaitFieldValue(label, text)
    }

    /** One field resolution inside ONE tree: the editable node, its label/field bounds and the basis. */
    private class FieldLocation(
        val node: AccessibilityNodeInfo,
        val labelBounds: Rect,
        val fieldBounds: Rect,
        val basis: String,
    )

    /**
     * Resolves the ONE editable node belonging to [label] inside [nodes], or null. A label node
     * that is itself editable wins (`self`); else an editable node inside the label bounds
     * (`contained`); else an editable node whose vertical span holds the label's centre and
     * whose bottom is strictly below the label's bottom (`center`, which keeps the row above
     * out when a floated label rides the shared border); else the nearest editable field.
     * Exact label text is preferred so a warning sentence that mentions 开始日期/结束日期 cannot
     * compete with the label node.
     */
    private fun locateField(
        nodes: List<AccessibilityNodeInfo>,
        label: String,
    ): FieldLocation? {
        val exact =
            nodes.filter { node ->
                textOf(node) == label || descriptionOf(node) == label || node.hintText?.toString() == label
            }
        val labelNodes =
            exact.ifEmpty {
                nodes.filter { node -> textOf(node).contains(label) || descriptionOf(node).contains(label) }
            }
        if (labelNodes.isEmpty()) return null
        val fields = nodes.filter(::isEditableNode)
        if (fields.isEmpty()) return null
        labelNodes.firstOrNull(::isEditableNode)?.let { node ->
            return FieldLocation(node, bounds(node), bounds(node), "self")
        }
        var contained: FieldLocation? = null
        var containedArea = Long.MAX_VALUE
        for (labelNode in labelNodes) {
            val labelBounds = bounds(labelNode)
            for (field in fields) {
                val fieldBounds = bounds(field)
                if (!labelBounds.contains(fieldBounds)) continue
                val area = fieldBounds.width().toLong() * fieldBounds.height().toLong()
                if (area < containedArea) {
                    containedArea = area
                    contained = FieldLocation(field, labelBounds, fieldBounds, "contained")
                }
            }
        }
        contained?.let { return it }
        val centered =
            labelNodes
                .flatMap { labelNode ->
                    val labelBounds = bounds(labelNode)
                    val centerY = labelBounds.centerY()
                    fields.mapNotNull { field ->
                        val fieldBounds = bounds(field)
                        if (centerY < fieldBounds.top || centerY > fieldBounds.bottom) return@mapNotNull null
                        if (fieldBounds.bottom <= labelBounds.bottom) return@mapNotNull null
                        FieldLocation(field, labelBounds, fieldBounds, "center")
                    }
                }.minWithOrNull(
                    compareBy(
                        { choice -> choice.fieldBounds.width().toLong() * choice.fieldBounds.height().toLong() },
                        { choice -> -choice.fieldBounds.top },
                        { choice -> choice.fieldBounds.left },
                    ),
                )
        if (centered != null) return centered
        return labelNodes
            .flatMap { labelNode ->
                val labelBounds = bounds(labelNode)
                fields.map { field -> FieldLocation(field, labelBounds, bounds(field), "nearest") }
            }.minWithOrNull(
                compareBy(
                    { choice -> verticalGap(choice.labelBounds, choice.fieldBounds) },
                    { choice -> centerOffsetKey(choice.labelBounds, choice.fieldBounds) },
                    { choice -> kotlin.math.abs(choice.labelBounds.centerX() - choice.fieldBounds.centerX()) },
                    { choice -> choice.fieldBounds.left },
                ),
            )
    }

    /** Zero when the two rects share a row band, else the distance between the facing edges. */
    private fun verticalGap(
        labelBounds: Rect,
        fieldBounds: Rect,
    ): Int =
        if (labelBounds.top < fieldBounds.bottom && fieldBounds.top < labelBounds.bottom) {
            0
        } else {
            minOf(kotlin.math.abs(labelBounds.top - fieldBounds.bottom), kotlin.math.abs(fieldBounds.top - labelBounds.bottom))
        }

    /** Every field whose centre is ABOVE the label falls behind every field at or below it. */
    private fun centerOffsetKey(
        labelBounds: Rect,
        fieldBounds: Rect,
    ): Int {
        val offset = fieldBounds.centerY() - labelBounds.centerY()
        return if (offset >= 0) offset else ABOVE_LABEL_PENALTY + (-offset)
    }

    /** Whether [node] is a writable field on this stack. */
    private fun isEditableNode(node: AccessibilityNodeInfo): Boolean = node.isEditable || node.className?.toString()?.contains("EditText") == true

    /** The three facts the input path needs: what the node is, what it shows, and what it accepts. */
    private fun describeField(node: AccessibilityNodeInfo): String =
        "class=${node.className} editable=${node.isEditable} focusable=${node.isFocusable} focused=${node.isFocused} " +
            "clickable=${node.isClickable} text=[${textOf(node)}] hint=[${node.hintText}] bounds=${bounds(node)} " +
            "actions=${node.actionList.map { action -> action.id }}"

    /** Empties the focused editor: move the caret to the end, then delete [length] characters. */
    private fun clearFocusedField(length: Int) {
        if (length <= 0) return
        runCatching { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_MOVE_END) }
        repeat(length) { runCatching { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DEL) } }
    }

    /** Injects [text] as hardware key events (the platform's virtual keyboard map); no IME needed. */
    private fun typeTextEvents(text: String): Boolean =
        runCatching {
            KeyCharacterMap
                .load(KeyCharacterMap.VIRTUAL_KEYBOARD)
                .getEvents(text.toCharArray())
                .forEach { event -> instrumentation.sendKeySync(event) }
            true
        }.getOrDefault(false)

    /**
     * Hides the soft keyboard while the platform still holds one. The test is the WINDOW LIST — a
     * TYPE_INPUT_METHOD window whose tree renders a visible node — never the window's `isActive`
     * flag: the device run behind this fix had the IME window in the list (its keys were readable
     * in the failure dump) with active=false, so the old gate answered "no keyboard" and the
     * keyboard covering the submit button was never dismissed, while the log carried no line at
     * all. One BACK, then a bounded wait for the window to leave the list; one line before and one
     * after carry the window list and the verdict, so the next run separates "no keyboard" from
     * "hide missed" without a dump. Returns whether the IME window is gone.
     */
    fun hideKeyboardIfShown(timeoutMillis: Long = KEYBOARD_HIDE_TIMEOUT_MILLIS): Boolean {
        val shown = imeWindowShown()
        log("${P807Q2Flow1Facts.PREFIX} keyboard hide before shown=$shown windows=[${describeWindows()}]")
        if (shown) {
            runCatching { automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
            awaitImeWindowGone(timeoutMillis)
        }
        val hidden = !imeWindowShown()
        log("${P807Q2Flow1Facts.PREFIX} keyboard hide after hidden=$hidden windows=[${describeWindows()}]")
        return hidden
    }

    /** The keyboard is present exactly while a TYPE_INPUT_METHOD window still renders visible nodes. */
    private fun imeWindowShown(): Boolean = windows().any { window -> window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD && visibleNodeCount(window) > 0 }

    /**
     * Bounded wait for the IME window to leave the window list (a hide is an asynchronous platform
     * animation). A miss stays a miss: the caller's retry owns the next step and its after-line
     * names the outcome instead of an unbounded sleep standing in for one.
     */
    private fun awaitImeWindowGone(timeoutMillis: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!imeWindowShown()) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return !imeWindowShown()
    }

    /** The current accessibility window list; a failed read is an empty list, never a throw. */
    private fun windows(): List<AccessibilityWindowInfo> = runCatching { automation.windows }.getOrNull().orEmpty()

    private fun visibleNodeCount(window: AccessibilityWindowInfo): Int = runCatching { window.root }.getOrNull()?.let { root -> collectNodes(root).count { it.isVisibleToUser } } ?: 0

    /** One line naming every window: type, its flags, its package and how many nodes it renders visibly. */
    private fun describeWindows(): String =
        windows().joinToString(" | ") { window ->
            val root = runCatching { window.root }.getOrNull()
            "type=${window.type} active=${window.isActive} focused=${window.isFocused} pkg=${root?.packageName} " +
                "visibleNodes=${if (root == null) 0 else collectNodes(root).count { node -> node.isVisibleToUser }}"
        }

    /**
     * Waits until the editable field at [fromBottom] carries [expected], forcing the tree current
     * before every poll so a stale client-cache read can never turn a landed write into a false
     * negative.
     */
    private fun awaitFieldValueAt(
        fromBottom: Int,
        expected: String,
        timeoutMillis: Long = FIELD_SETTLE_TIMEOUT_MILLIS,
    ): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            refreshTreeForRead()
            val fields = editableNodes()
            if (fields.getOrNull(fields.size - fromBottom)?.let(::textOf) == expected) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return false
    }

    /** Waits until the field belonging to [label] carries [expected], refreshing before every poll. */
    private fun awaitFieldValue(
        label: String,
        expected: String,
        timeoutMillis: Long = FIELD_SETTLE_TIMEOUT_MILLIS,
    ): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            refreshTreeForRead()
            if (locateField(appNodes(), label)?.let { location -> textOf(location.node) } == expected) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return false
    }

    private fun editableNodes(): List<AccessibilityNodeInfo> =
        appNodes()
            .filter(::isEditableNode)
            .sortedBy { bounds(it).top }

    // ---- search: submit and its observable effect

    /**
     * Submits the search condition form and PROVES the submit took effect, instead of clicking a
     * description and trusting a later text to fail loudly. The click target is the 提交搜索 node
     * itself, and only while that node self-reports enabled and visible: a disabled submit (an
     * unresolvable custom window) fails here with the node's own shape, the two custom field values
     * the tree carries and whether the product's invalid-range copy is on screen — the three facts
     * that decide the cause — rather than a click the app cannot receive followed by a timeout that
     * names nothing. The effect criterion is the result surface, which the product renders only for
     * a successful read. One bounded retry dismisses the keyboard again, re-locates the node and
     * clicks it again; a second miss dumps the windows and fails. No path waits unboundedly.
     */
    fun submitSearch(
        resultPrefix: String = P807Q2Flow1Facts.SEARCH_RESULTS_ONE,
        timeoutMillis: Long = SEARCH_RESULT_TIMEOUT_MILLIS,
    ) {
        repeat(SEARCH_SUBMIT_ATTEMPTS) { attempt ->
            hideKeyboardIfShown()
            val node = awaitSearchSubmitNode()
            if (node == null || !node.isEnabled || !node.isVisibleToUser) {
                val dump = dumpUiSnapshot(if (node == null) "submitSearch:absent" else "submitSearch:disabled")
                error(
                    "submitSearch attempt=$attempt: ${P807Q2Flow1Facts.SEARCH_SUBMIT_DESCRIPTION} is not clickable as-is " +
                        "(node=${node?.let(::describeSearchSubmit) ?: "absent on this surface"}); " +
                        "${describeSearchCustomWindow()} invalidText=${hasAppText(P807Q2Flow1Facts.SEARCH_CUSTOM_INVALID_TEXT)} " +
                        "surface=${surfaceTitle()} ${summarizeDump(dump)}",
                )
            }
            log("${P807Q2Flow1Facts.PREFIX} search submit attempt=$attempt ${describeSearchSubmit(node)}")
            tap(node)
            if (awaitSearchResults(resultPrefix, timeoutMillis)) {
                log("${P807Q2Flow1Facts.PREFIX} search submit attempt=$attempt took effect results=[$resultPrefix]")
                return
            }
            log(
                "${P807Q2Flow1Facts.PREFIX} search submit attempt=$attempt took no effect: no result surface; " +
                    "surface=${surfaceTitle()} windows=[${describeWindows()}]",
            )
            dumpUiSnapshot("submitSearch:attempt$attempt")
        }
        val dump = dumpUiSnapshot("submitSearch")
        error(
            "submitSearch: the result surface [$resultPrefix] never appeared after $SEARCH_SUBMIT_ATTEMPTS bounded attempts; " +
                "${describeSearchCustomWindow()} ${summarizeDump(dump)}",
        )
    }

    /**
     * Bounded wait for the submit node. The effect probe may leave the condition form scrolled away,
     * so a miss first makes one bounded backward seek instead of the unbounded await the shared
     * click path performs.
     */
    private fun awaitSearchSubmitNode(timeoutMillis: Long = SEARCH_SUBMIT_TIMEOUT_MILLIS): AccessibilityNodeInfo? {
        searchSubmitNode()?.let { return it }
        runCatching { ui.seek(P807Q2Flow1Facts.SEARCH_SUBMIT_DESCRIPTION, forward = false, maxScrolls = SEARCH_RESULT_SCROLLS) }
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            searchSubmitNode()?.let { return it }
            SystemClock.sleep(POLL_MILLIS)
        }
        return null
    }

    private fun searchSubmitNode(): AccessibilityNodeInfo? = appNodes().firstOrNull { node -> descriptionOf(node) == P807Q2Flow1Facts.SEARCH_SUBMIT_DESCRIPTION }

    /**
     * The effect probe: one bounded wait for the result surface, then one bounded forward seek (the
     * results header renders BELOW the condition form, so a successful submit can land it outside
     * the viewport). A surface whose tree carries no scrollable container misses both of them; the
     * caller's retry owns the next move.
     */
    private fun awaitSearchResults(
        resultPrefix: String,
        timeoutMillis: Long,
    ): Boolean {
        if (runCatching { ui.await(timeoutMillis) { ui.has(resultPrefix, prefix = true) } }.isSuccess) return true
        runCatching { ui.seek(resultPrefix, forward = true, maxScrolls = SEARCH_RESULT_SCROLLS) }
        return ui.has(resultPrefix, prefix = true)
    }

    /** What the submit node says about itself: the facts a refusal is judged by. */
    private fun describeSearchSubmit(node: AccessibilityNodeInfo): String =
        "class=${node.className} enabled=${node.isEnabled} visible=${node.isVisibleToUser} " +
            "clickable=${node.isClickable} bounds=${bounds(node)} actions=${node.actionList.map { action -> action.id }} " +
            "text=[${textOf(node)}] desc=[${descriptionOf(node)}]"

    /** The custom window's two bounds as the TREE carries them (the last two editable fields). */
    private fun describeSearchCustomWindow(): String {
        val fields = editableNodes()
        return "fields=${fields.size} start=[${fields.getOrNull(fields.size - 2)?.let(::textOf).orEmpty()}] " +
            "end=[${fields.getOrNull(fields.size - 1)?.let(::textOf).orEmpty()}]"
    }

    // ---- picker windows

    /** Waits until a documentsui window exists OR the app lost the foreground (the picker took over). */
    private fun awaitPickerWindow(timeoutMillis: Long): Boolean = runCatching { ui.await(timeoutMillis) { pickerRoots().isNotEmpty() || !appForeground() } }.isSuccess

    /** Waits until the picker released the foreground AND the app owns the active window again. */
    private fun awaitPickerReturned(timeoutMillis: Long): Boolean = runCatching { ui.await(timeoutMillis) { !pickerForeground() && appForeground() } }.isSuccess

    /** Waits until a documentsui window owns the active window again (after backing out of a viewer). */
    private fun awaitPickerForeground(timeoutMillis: Long): Boolean = runCatching { ui.await(timeoutMillis) { pickerForeground() } }.isSuccess

    /**
     * Waits for the picker's fixture row (EXACT text, the `selectSafFixtureOnce` precedent) and
     * navigates to the Download root when the picker opened on a collection without it.
     */
    private fun awaitPickerRow(
        fileName: String,
        timeoutMillis: Long,
    ): AccessibilityNodeInfo? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var navigationSteps = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            val nodes = pickerRoots().flatMap(::collectNodes).filter { it.isVisibleToUser }
            nodes.firstOrNull { textOf(it) == fileName }?.let { return it }
            nodes.firstOrNull { descriptionOf(it) == fileName }?.let { return it }
            if (navigationSteps < PICKER_NAVIGATION_STEPS) {
                val downloads = nodes.firstOrNull { textOf(it) in DOWNLOAD_ROOT_LABELS || descriptionOf(it) in DOWNLOAD_ROOT_LABELS }
                val rootsButton = nodes.firstOrNull { descriptionOf(it) in ROOTS_LABELS }
                when {
                    downloads != null -> {
                        tap(downloads)
                        navigationSteps++
                        SystemClock.sleep(800)
                    }
                    rootsButton != null -> {
                        tap(rootsButton)
                        navigationSteps++
                        SystemClock.sleep(800)
                    }
                    else -> SystemClock.sleep(POLL_MILLIS)
                }
            } else {
                SystemClock.sleep(POLL_MILLIS)
            }
        }
        return null
    }

    private fun pickerForeground(): Boolean = foregroundPackage()?.contains("documentsui") == true

    private fun appForeground(): Boolean = foregroundPackage()?.contains("com.unifiedledger.android") == true

    /** The active window's package (the ImportScaleTraversal `activeWindowPackage` read, plus a window fallback). */
    private fun foregroundPackage(): String? {
        runCatching { automation.rootInActiveWindow }
            .getOrNull()
            ?.packageName
            ?.toString()
            ?.let { return it }
        return runCatching { automation.windows }
            .getOrNull()
            .orEmpty()
            .firstOrNull { window -> window.isActive || window.isFocused }
            ?.let { window -> runCatching { window.root?.packageName?.toString() }.getOrNull() }
    }

    /**
     * Writes ONE failure-time picture: every window's type/active/focused flags, its package, and
     * the visible text/contentDescription it exposes (the app's surface AND the picker's, so a
     * picker that never returned is visible at a glance). The text is chunked for logcat's
     * per-message bound and returned whole so the caller folds a compact copy into the exception.
     */
    fun dumpUiSnapshot(label: String): String {
        val windows = runCatching { automation.windows }.getOrNull().orEmpty()
        val parts = mutableListOf("windows=${windows.size}")
        windows.forEachIndexed { index, window ->
            val root = runCatching { window.root }.getOrNull()
            val packageName = root?.packageName?.toString().orEmpty()
            val texts =
                if (root == null) {
                    listOf("root=null")
                } else {
                    val collected = mutableListOf<String>()
                    collectNodes(root).filter { it.isVisibleToUser }.forEach { node ->
                        val text = textOf(node)
                        val description = descriptionOf(node)
                        val label =
                            when {
                                text.isNotBlank() -> "T:$text"
                                description.isNotBlank() -> "D:$description"
                                else -> null
                            }
                        if (label != null && label !in collected) collected += label
                    }
                    collected.take(MAX_DUMP_TEXTS)
                }
            parts +=
                "window[$index]{type=${window.type},active=${window.isActive},focused=${window.isFocused},pkg=$packageName," +
                "texts=[${texts.joinToString(" ¦ ")}]}"
        }
        val dump = "${P807Q2Flow1Facts.PREFIX} DUMP $label ${parts.joinToString(" ")}"
        var offset = 0
        while (offset < dump.length) {
            val end = minOf(dump.length, offset + LOGCAT_CHUNK)
            log(dump.substring(offset, end))
            offset = end
        }
        return dump
    }

    private fun summarizeDump(dump: String): String = dump.take(DUMP_SUMMARY_CHARS)

    /** Runs one UI step and, when it fails loudly, writes the window picture before rethrowing. */
    private fun <T> withUiDump(
        label: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (failure: IllegalStateException) {
            val dump = dumpUiSnapshot(label)
            throw IllegalStateException("$label failed; ${summarizeDump(dump)}", failure)
        }

    private fun describeNode(node: AccessibilityNodeInfo): String =
        "class=${node.className} clickable=${node.isClickable} bounds=${bounds(node)} " +
            "text=[${textOf(node)}] desc=[${descriptionOf(node)}]"

    private fun pickerRoots(): List<AccessibilityNodeInfo> =
        runCatching { automation.windows }
            .getOrNull()
            .orEmpty()
            .mapNotNull { window -> runCatching { window.root }.getOrNull() }
            .filter { root -> root.packageName?.toString()?.contains("documentsui") == true }

    private fun collectNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < MAX_TREE_NODES) {
            val node = queue.removeFirst()
            result.add(node)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::add)
            }
        }
        return result
    }

    private fun describePickerWindows(): String =
        runCatching { automation.windows }
            .getOrNull()
            .orEmpty()
            .mapNotNull { window -> runCatching { window.root }.getOrNull() }
            .joinToString(" | ") { root -> "pkg=${root.packageName}" }

    companion object {
        const val NODE_TIMEOUT_MILLIS = 60_000L
        const val HOME_TIMEOUT_MILLIS = 120_000L
        const val PICKER_TIMEOUT_MILLIS = 60_000L
        const val PICKER_WINDOW_TIMEOUT_MILLIS = 30_000L
        const val PICKER_RETURN_TIMEOUT_MILLIS = 20_000L
        const val FIELD_SETTLE_TIMEOUT_MILLIS = 10_000L
        const val FIELD_INPUT_ATTEMPTS = 3
        const val SEEK_SHORT_SURFACE_TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 500L
        const val MAX_TREE_NODES = 2_000
        const val MAX_DUMP_TEXTS = 80
        const val LOGCAT_CHUNK = 1_000
        const val DUMP_SUMMARY_CHARS = 700
        const val PICKER_NAVIGATION_STEPS = 6
        const val PICKER_CLICK_ATTEMPTS = 2
        const val SELECTION_CLICK_ATTEMPTS = 3
        const val SEEK_ATTEMPTS = 2
        const val ABSENCE_SAMPLES = 3
        const val KEYBOARD_HIDE_TIMEOUT_MILLIS = 10_000L
        const val SEARCH_SUBMIT_TIMEOUT_MILLIS = 10_000L
        const val SEARCH_RESULT_TIMEOUT_MILLIS = 15_000L
        const val SEARCH_RESULT_SCROLLS = 8
        const val SEARCH_SUBMIT_ATTEMPTS = 2
        const val CLEAR_MIN_DELETES = 8
        const val ABOVE_LABEL_PENALTY = 10_000
        const val LABEL_SCROLL_ATTEMPTS = 8

        /** A text no visible node can carry: its lookup is the only in-process forced tree refresh. */
        const val REFRESH_SENTINEL = "\u0000P807-Q2FLOW1-refresh"

        val DOWNLOAD_ROOT_LABELS = listOf("下载", "Downloads")
        val ROOTS_LABELS = listOf("显示根目录", "Show roots", "打开导航抽屉", "Open navigation drawer")
        val SAVE_LABELS = listOf("保存", "Save", "SAVE")
    }
}

// ------------------------------------------------------------------ process + storage guards

/**
 * The process must hold no handle on the app's ledger host directory: the seed replaces that
 * storage, and a `MainActivity` from an earlier case in the same process would leave the product
 * writing to the old inode (the ImportReviewPaging guard, mirrored).
 */
internal fun p807Q2Flow1RequireNoOpenLedgerHandle(
    hostDirectory: String,
    log: (String) -> Unit,
) {
    val hostPrefix = File(hostDirectory).canonicalPath + File.separator
    val open =
        File("/proc/self/fd")
            .listFiles()
            .orEmpty()
            .mapNotNull { descriptor -> runCatching { descriptor.canonicalPath }.getOrNull() }
            .filter { path -> path.startsWith(hostPrefix) && (path.contains("ledger.db") || path.contains("ledger-generations")) }
    check(open.isEmpty()) {
        "this process already holds the ledger database open ($open); the P8-07 Q2 flow must be the first case in its " +
            "shard process, because it seeds the app's own stable storage before launching the app"
    }
    log("${P807Q2Flow1Facts.PREFIX} guard openLedgerHandles=0")
}

/** Removes the app's own stable-storage state so this run starts from the shared seed. */
internal fun p807Q2Flow1ResetLedgerStorage(
    context: Context,
    layout: LedgerStorageLayout,
    log: (String) -> Unit,
) {
    File(layout.generationsDirectory).deleteRecursively()
    File(layout.activePointerFile).delete()
    File(layout.switchJournalFile).delete()
    val legacy = context.getDatabasePath("ledger.db")
    listOf(legacy, File(legacy.path + "-wal"), File(legacy.path + "-shm"), File(legacy.path + "-journal")).forEach { file ->
        if (file.exists()) file.delete()
    }
    log(
        "${P807Q2Flow1Facts.PREFIX} reset host=${layout.hostDirectory} " +
            "pointerPresent=${File(layout.activePointerFile).exists()} generationsPresent=${File(layout.generationsDirectory).exists()}",
    )
}

// ------------------------------------------------------------------ workbooks: frozen OOXML parts

private const val AMOUNT_COLUMN = 2
private const val XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
private const val CONTENT_TYPES_PART = "[Content_Types].xml"
private const val ROOT_RELS_PART = "_rels/.rels"
private const val WORKBOOK_PART = "xl/workbook.xml"
private const val WORKBOOK_RELS_PART = "xl/_rels/workbook.xml.rels"
private const val SHARED_STRINGS_PART = "xl/sharedStrings.xml"
private const val SHEET_PART = "xl/worksheets/sheet1.xml"

private const val CONTENT_TYPES_XML =
    XML_DECLARATION +
        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
        "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
        "<Override PartName=\"/xl/sharedStrings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>" +
        "</Types>"

private const val ROOT_RELS_XML =
    XML_DECLARATION +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
        "</Relationships>"

private const val WORKBOOK_XML =
    XML_DECLARATION +
        "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
        "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"

private const val WORKBOOK_RELS_XML =
    XML_DECLARATION +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
        "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>" +
        "</Relationships>"
