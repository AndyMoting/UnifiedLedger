package com.unifiedledger.android

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.unifiedledger.application.CATALOG_MANAGED_CURRENCY
import com.unifiedledger.application.DEFAULT_HIDDEN_EXPENSE_ACCOUNT_ID
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailLeg
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.application.export.readable.READABLE_EXPORT_HEADERS
import com.unifiedledger.application.export.readable.readableExportAmountText
import com.unifiedledger.application.import.selfentry.SelfEntryRowResult
import com.unifiedledger.application.import.selfentry.SelfEntryXlsxParser
import com.unifiedledger.application.import.wechat.BoundedXlsxReader
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.application.presentationTimes
import com.unifiedledger.application.statisticsPresentationTime
import com.unifiedledger.application.transactionKindBusinessName
import com.unifiedledger.domain.TransactionKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Instant

/**
 * P8-07 Q2 flow 1, the stage-acceptance design's first cross-slice flow (design section 2, row 1;
 * the original criteria are P8-04 D-10 / P8-02 / P8-05): IMPORT → SEARCH → EXPORT, on the dev
 * device, over the shared anonymous starting seed.
 *
 * WHAT THIS CASE IS. One device run of the whole flow, from the shared seed's independent initial
 * state (two confirmed transactions / four postings / one pending import candidate, the device
 * equivalent built by [P807Q2Flow1Seed]), through the real UI, with the formal ledger read before
 * and after every write leg through the app's own runtime accessor.
 *
 * THE STEPS AND WHAT EACH ONE PROVES
 * 1. Seed: the initial formal snapshot is read and asserted to be the shared seed's exact state
 *    (2 transactions, 4 postings, 1 pending candidate, the exact four account balances).
 * 2. Wrong-header import: the app is launched, the drawer's 导入账单 surface is opened, the
 *    self-entry format row's 选择文件 starts the REAL SAF picker, and the deliberately damaged
 *    XLSX (eight of the nine frozen header cells) is selected. The UI must report the BATCH-LEVEL
 *    rejection (parser diagnostic STRUCTURE_MISMATCH) and the formal snapshot must be UNCHANGED.
 * 3. Correct import + review confirmation: the correct one-row workbook (支出 / 7.77 CNY / 餐饮 >
 *    早餐 / 默认支付账户) is picked the same way; the intake must land exactly one new candidate;
 *    the candidate detail must show the prefilled decision as complete and the session match basis
 *    (分类 早餐 → 早餐, 资金账户 默认支付账户 → 默认支付账户); the checkbox + 进入批量确认 + the
 *    authorization page's 确认入账（1 项） must land exactly ONE transaction (3 transactions /
 *    6 postings, the exact balances, one confirmed candidate beside the still-pending seed one).
 * 4. Search by the confirmed DATE: leaving the import surface, the home search capsule opens the
 *    search surface; the custom window (the P1-10 date fields 2026-11-01 .. 2026-11-03, end day
 *    inclusive) that only the imported row falls in is typed into the two custom fields, and 提交搜索
 *    must answer exactly one row. Opening it must show the ledger-consistent detail (交易时间/计入统计时间,
 *    类型, the exact signed amount and every leg line derived from the ledger's own detail read),
 *    and 返回 must land back on the same result surface (原路返回). A SECOND window
 *    (2026-10-01 .. 2026-10-20, end day inclusive) then brackets both seeded rows and excludes
 *    the imported one: its 共 2 笔 is the only observation that can prove the window's upper end is
 *    applied, because a surface that ignored it would also carry the November row (共 3 笔) while
 *    the first window's single row lies inside every plausible bound.
 * 5. Export the whole ledger: the Mine hub's 数据导出与备份恢复 → 导出账目 surface's 开始导出 starts the REAL SAF
 *    CreateDocument picker; the platform save is confirmed; the app must report 已导出 3 笔. The
 *    committed file is read back and parsed with the PRODUCTION `BoundedXlsxReader`: the frozen
 *    ten-column header, exactly three data rows, the exact amount multiset
 *    {-12.34, 21.00, 7.77}, and the imported transaction's row equal to the cells derived from
 *    the exporter's own contract functions over the live catalog. The formal snapshot after the
 *    export must equal the snapshot after the confirmation (导出不改账本).
 *
 * THE UNPROVEN STEP (recorded here deliberately, never papered over). The system SAF CreateDocument
 * save dialog is the ONE step with no in-repo precedent: the P8-05 device chain replaces the picker
 * UI with a synthetic target, and the P8-02/P8-04 device legs only ever OPEN a document. This case
 * therefore drives the real picker with bounded waits and both the Chinese and English platform
 * labels (`保存` / `Save`, `下载` / `Downloads`, the roots drawer), and names the observed picker
 * windows when it cannot confirm the save. The SEED FILE and the flow's own artifacts are otherwise
 * untouched.
 *
 * WHY THIS CASE IS FIRST IN ITS SHARD. It seeds the app's OWN stable storage before any activity
 * launch, exactly like `ImportReviewPagingInstrumentedTest` publishes its library before the app
 * opens it. An earlier case that launched `MainActivity` would hold the ledger open, so the seed's
 * guard fails loudly instead of writing under a live handle. The ordinary inventory lists this
 * case first for that reason (see the manifest's header note).
 *
 * WHAT IS NOT CLAIMED: no duration; no real-Excel/WPS open (P8-05 R1's registered device item); no
 * stage acceptance (the design's section 6 keeps acceptance to its own decision).
 */
@RunWith(AndroidJUnit4::class)
class P807Q2ImportSearchExportInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val targetContext = instrumentation.targetContext
    private var downloads: P807Q2Flow1Downloads? = null

    @After
    fun removeTheDownloadedFixtures() {
        downloads?.deleteAll()
        downloads = null
    }

    @Test
    fun theSharedSeedFlowsFromImportThroughSearchToTheExactExportRow() {
        val log: (String) -> Unit = { line -> Log.i(TAG, line) }
        val seeded = P807Q2Flow1Seed.prepare(targetContext, log)
        log("${P807Q2Flow1Facts.PREFIX} initial ${seeded.initial.logLine()}")

        val media =
            P807Q2Flow1Downloads(targetContext.contentResolver).also { downloads = it }
        media.insert(P807Q2Flow1Facts.WRONG_HEADER_FILE, P807Q2Flow1Facts.SELF_ENTRY_MIME, p807Q2Flow1WrongHeaderWorkbook())
        media.insert(P807Q2Flow1Facts.CORRECT_FILE, P807Q2Flow1Facts.SELF_ENTRY_MIME, p807Q2Flow1CorrectWorkbook())

        val ui = P807Q2Flow1Ui(instrumentation, log)
        val ledger = P807Q2Flow1Ledger(targetContext)

        // ---------------------------------------------------------------- launch + the seeded home
        ui.launch()
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the launched home must render the live overview's search orb (搜索) " +
                "(the seeded ledger opened); editable-less state is a failed launch",
            ui.awaitHomeSearchOrb(),
        )

        // ---------------------------------------------------------------- leg 1: wrong-header XLSX
        ui.openImport()
        assertTrue("${P807Q2Flow1Facts.PREFIX} the self-entry format chip must be reachable", ui.pickSelfEntryFormat())
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the wrong-header XLSX must be selectable in the real system picker",
            ui.pickImportFile(P807Q2Flow1Facts.WRONG_HEADER_FILE),
        )
        ui.awaitAppText(P807Q2Flow1Facts.INTAKE_BATCH_REJECTED)
        ui.awaitAppText(P807Q2Flow1Facts.IMPORT_SCREEN_MARKER)
        val afterRejection = ledger.snapshot()
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} a batch-level rejection must leave the formal ledger unchanged",
            seeded.initial,
            afterRejection,
        )
        log("${P807Q2Flow1Facts.PREFIX} rejection ${afterRejection.logLine()}")

        // ---------------------------------------------------------------- leg 2: correct file + confirmation
        ui.backToImportTop()
        assertTrue("${P807Q2Flow1Facts.PREFIX} the self-entry format chip must remain reachable after the rejection", ui.pickSelfEntryFormat())
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the correct XLSX must be selectable in the real system picker",
            ui.pickImportFile(P807Q2Flow1Facts.CORRECT_FILE),
        )
        ui.proceedThroughAccountLink()
        ui.awaitAppText(P807Q2Flow1Facts.PREVIEW_TITLE)
        ui.awaitAppText(P807Q2Flow1Facts.PREVIEW_SUBTITLE_ONE)
        val importedAmountText = candidateAmountText(P807Q2Flow1Facts.IMPORTED_AMOUNT_MINOR, "out")
        ui.awaitAppText(importedAmountText)
        // The preview scope holds only this session's one imported candidate, with its pre-filled
        // category and funding account already resolved in the card's meta line.
        ui.seekApp(P807Q2Flow1Facts.PREVIEW_META_CATEGORY)
        val metaRow = ui.findAppNode { node -> ui.textOf(node).startsWith(P807Q2Flow1Facts.PREVIEW_META_CATEGORY) }
        assertNotNull(
            "${P807Q2Flow1Facts.PREFIX} the imported candidate row must render its pre-filled meta line",
            metaRow,
        )
        val metaText = ui.textOf(metaRow!!)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the pre-filled meta line must carry the resolved category: [$metaText]",
            metaText.contains(P807Q2Flow1Facts.PREVIEW_META_CATEGORY),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the pre-filled meta line must carry the funding account: [$metaText]",
            metaText.contains(P807Q2Flow1Facts.DEFAULT_PAYMENT_ACCOUNT_LABEL),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the pre-filled meta line must carry the row's time: [$metaText]",
            metaText.contains(P807Q2Flow1Facts.PREVIEW_META_TIME_PREFIX),
        )
        assertNull(
            "${P807Q2Flow1Facts.PREFIX} the session preview must never include the seed's pending candidate",
            ui.awaitNoAppText(candidateAmountText(P807Q2Flow1Facts.SEED_CANDIDATE_AMOUNT_MINOR, "in")),
        )
        ui.seekApp(P807Q2Flow1Facts.CONFIRM_BATCH_BUTTON_ONE)
        ui.clickApp(P807Q2Flow1Facts.CONFIRM_BATCH_BUTTON_ONE)
        // The design gate comes FIRST: the formal ledger gains exactly one transaction.
        val afterConfirmation = awaitConfirmationApplied(ledger)
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the confirmation must leave exactly 3 transactions",
            3,
            afterConfirmation.transactionTotal,
        )
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the confirmation must leave exactly 6 postings",
            6,
            afterConfirmation.legs.size,
        )
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} exactly one new transaction may land",
            listOf("confirmed", "pending_confirmation"),
            afterConfirmation.candidateStatuses(),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the seed's own import candidate must stay pending — the confirmed row is the imported one",
            afterConfirmation.candidates.any { row -> row.startsWith("${P807Q2Flow1Facts.SEEDED_CANDIDATE_ID}|pending_confirmation") },
        )
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the confirmed balances must be the seeded amounts plus the imported row",
            p807Q2Flow1Balances(
                DEFAULT_MANAGEABLE_ACCOUNT_ID to -(P807Q2Flow1Facts.TRANSFER_MINOR + P807Q2Flow1Facts.IMPORTED_AMOUNT_MINOR),
                seeded.reconcileAccountId.value to P807Q2Flow1Facts.TRANSFER_MINOR,
                seeded.refundAccountId.value to -P807Q2Flow1Facts.REFUNDABLE_EXPENSE_MINOR,
                DEFAULT_HIDDEN_EXPENSE_ACCOUNT_ID to (P807Q2Flow1Facts.REFUNDABLE_EXPENSE_MINOR + P807Q2Flow1Facts.IMPORTED_AMOUNT_MINOR),
            ),
            afterConfirmation.balances,
        )
        // UI evidence for the same fact: the dark preview's batch-result card reports the one
        // confirmed row and its completion action returns to the ledger overview.
        ui.awaitAppText(P807Q2Flow1Facts.BATCH_RESULT_TITLE)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the batch result card must state the one confirmed row",
            ui.hasAppText(P807Q2Flow1Facts.BATCH_RESULT_SUMMARY_ONE),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the batch completion action must return to the ledger overview",
            ui.finishImportToHome(),
        )
        val detail =
            ledger.read { facade -> p807Q2Flow1AddedTransaction(facade, seeded.knownTransactionIds) }
        assertEquals("${P807Q2Flow1Facts.PREFIX} the imported row must land as an EXPENSE", TransactionKind.EXPENSE, detail.kind)
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the imported row's occurred-at must be the file's own time",
            Instant.parse(P807Q2Flow1Facts.IMPORTED_OCCURRED_AT_INSTANT),
            detail.occurredAt,
        )
        // P0-5: the self-entry sample's 备注 cell is blank, so the display note stays the frozen empty string.
        val correctRow =
            SelfEntryXlsxParser
                .parse(P807Q2Flow1Facts.CORRECT_FILE, p807Q2Flow1CorrectWorkbook())
                .rows
                .single() as SelfEntryRowResult.Accepted
        val expectedNote = buildImportDisplayNote(correctRow.readableFields).orEmpty()
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the self-entry import confirm persists the source's display note " +
                "(buildImportDisplayNote over the row's ImportReadableFields; the sample's 备注 cell is blank)",
            expectedNote,
            detail.note,
        )
        assertEquals("${P807Q2Flow1Facts.PREFIX} the imported expense carries exactly two legs", 2, detail.legs.size)
        val expected = ledger.read { facade -> p807Q2Flow1ExpectedExportRow(facade, detail) }
        log("${P807Q2Flow1Facts.PREFIX} confirmed ${afterConfirmation.logLine()} ${expected.logLine()}")

        // ---------------------------------------------------------------- leg 3: confirmed-date search
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} leaving the import flow must return to the home overview",
            ui.awaitHomeSearchOrb(),
        )
        ui.clickApp(P807Q2Flow1Facts.HOME_SEARCH_ORB_DESCRIPTION)
        ui.awaitAppText(P807Q2Flow1Facts.SEARCH_WINDOW_HEADER)
        ui.clickAppUntilSelected(P807Q2Flow1Facts.SEARCH_WINDOW_CUSTOM, P807Q2Flow1Facts.SEARCH_CUSTOM_START_LABEL)
        ui.seekApp(P807Q2Flow1Facts.SEARCH_CUSTOM_END_LABEL)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the custom window must expose both bound fields",
            ui.editableFieldCount() >= 2,
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the custom window's lower bound must be typeable",
            ui.setFieldByLabel(P807Q2Flow1Facts.SEARCH_CUSTOM_START_LABEL, P807Q2Flow1Facts.SEARCH_WINDOW_START),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the custom window's upper bound must be typeable",
            ui.setFieldByLabel(P807Q2Flow1Facts.SEARCH_CUSTOM_END_LABEL, P807Q2Flow1Facts.SEARCH_WINDOW_END),
        )
        ui.submitSearch()
        val resultRow =
            ui.findAppNode { node -> ui.textOf(node).startsWith("${transactionKindBusinessName(detail.kind)} · 统计 ") }
        assertNotNull("${P807Q2Flow1Facts.PREFIX} the single search result row must render", resultRow)
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the result row must carry the confirmed transaction's statistics time and note",
            searchRowText(detail),
            ui.textOf(resultRow!!),
        )
        ui.tap(resultRow!!)
        ui.awaitAppText(P807Q2Flow1Facts.TRANSACTION_DETAIL_TITLE)
        ui.seekApp(transactionHeadline(detail))
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the detail headline must be the exact signed amount",
            ui.hasAppText(transactionHeadline(detail)),
        )
        val times = presentationTimes(detail.occurredAt, detail.statisticsAt)
        val kindLabel = transactionKindBusinessName(detail.kind)
        ui.seekApp(kindLabel)
        assertNotNull(
            "${P807Q2Flow1Facts.PREFIX} the detail must show its kind label [$kindLabel]",
            ui.findAppNode { node -> ui.textOf(node) == kindLabel },
        )
        detail.legs.forEach { leg ->
            ui.seekApp(leg.accountName)
            val legLine = ui.findAppNode { node -> ui.textOf(node).startsWith(leg.accountName) }
            assertNotNull(
                "${P807Q2Flow1Facts.PREFIX} the detail must show the leg's account [${leg.accountName}]",
                legLine,
            )
            leg.categoryName?.let { name ->
                assertTrue(
                    "${P807Q2Flow1Facts.PREFIX} the detail leg line must carry its category [$name]: [${ui.textOf(legLine!!)}]",
                    ui.textOf(legLine!!).contains(name),
                )
            }
            val amount = detailLegAmountText(leg)
            ui.seekApp(amount)
            assertTrue(
                "${P807Q2Flow1Facts.PREFIX} the detail must show the leg's exact amount [$amount]",
                ui.hasAppText(amount),
            )
        }
        listOf(
            P807Q2Flow1Facts.TRANSACTION_DETAIL_OCCURRED_LABEL,
            times.occurred.text(),
            P807Q2Flow1Facts.TRANSACTION_DETAIL_STATISTICS_LABEL,
            times.statistics.text(),
            P807Q2Flow1Facts.TRANSACTION_DETAIL_SOURCE_LABEL,
            P807Q2Flow1Facts.TRANSACTION_DETAIL_NOTE_LABEL,
            P807Q2Flow1Facts.TRANSACTION_DETAIL_EMPTY_NOTE,
        ).forEach { nodeText ->
            ui.seekApp(nodeText)
            assertTrue(
                "${P807Q2Flow1Facts.PREFIX} the detail must show the fact node [$nodeText]",
                ui.hasAppText(nodeText),
            )
        }
        ui.scrollBackTo(P807Q2Flow1Facts.TRANSACTION_DETAIL_BACK_LABEL)
        ui.clickApp(P807Q2Flow1Facts.TRANSACTION_DETAIL_BACK_LABEL)
        ui.awaitAppText(P807Q2Flow1Facts.SEARCH_RESULTS_ONE)
        log("${P807Q2Flow1Facts.PREFIX} search rows=1 detail=${detail.transactionId.value}")

        // ---- the UPPER bound must be OBSERVED, not inferred. The second window brackets both
        // seeded October rows and excludes the imported November row, so only an applied upper
        // end can answer 共 2 笔. The detail's close returns to the same result surface; the
        // submitted form stays collapsed behind the summary bar until 「修改筛选」 re-opens it.
        ui.clickAppUntil(P807Q2Flow1Facts.SEARCH_EDIT_FILTERS_LABEL, P807Q2Flow1Facts.SEARCH_WINDOW_HEADER)
        ui.seekApp(P807Q2Flow1Facts.SEARCH_CUSTOM_END_LABEL)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the seed window's form must be back in the viewport",
            ui.editableFieldCount() >= 2,
        )
        val seedExpense =
            ledger.read { facade -> p807Q2Flow1TransactionDetail(facade, P807Q2Flow1Facts.REFUNDABLE_EXPENSE_TRANSACTION_ID) }
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the seed window's lower bound must be typeable",
            ui.setFieldByLabel(P807Q2Flow1Facts.SEARCH_CUSTOM_START_LABEL, P807Q2Flow1Facts.SEARCH_SEED_WINDOW_START),
        )
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the seed window's upper bound must be typeable",
            ui.setFieldByLabel(P807Q2Flow1Facts.SEARCH_CUSTOM_END_LABEL, P807Q2Flow1Facts.SEARCH_SEED_WINDOW_END),
        )
        ui.submitSearch(P807Q2Flow1Facts.SEARCH_RESULTS_TWO)
        val seedRowText = searchRowText(seedExpense)
        ui.seekApp(seedRowText)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the seed window must carry the seeded expense row [$seedRowText]",
            ui.hasAppText(seedRowText),
        )
        assertNull(
            "${P807Q2Flow1Facts.PREFIX} the seed window's exclusive upper bound must exclude the imported November row",
            ui.awaitNoAppText(searchRowText(detail)),
        )
        log(
            "${P807Q2Flow1Facts.PREFIX} search rows=2 seed=${seedExpense.transactionId.value} " +
                "row=[$seedRowText] excluded=[${searchRowText(detail)}]",
        )

        ui.backToHome()
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} closing the search surface must return to the home overview",
            ui.awaitHomeSearchOrb(),
        )

        // ---------------------------------------------------------------- leg 4: full-ledger export
        ui.openReadableExport()
        ui.awaitAppText(P807Q2Flow1Facts.EXPORT_START_BUTTON)
        p807Q2Flow1ClearExportFiles(instrumentation.uiAutomation, log)
        ui.clickApp(P807Q2Flow1Facts.EXPORT_START_BUTTON)
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the real system CreateDocument picker must accept the save",
            ui.saveExportFile(),
        )
        ui.awaitAppText(P807Q2Flow1Facts.EXPORT_SUCCESS_PREFIX_3)
        val exportedBytes = p807Q2Flow1NewestExportFile(instrumentation.uiAutomation, targetContext.contentResolver, log)
        assertExportedWorkbook(exportedBytes, expected, detail)
        val afterExport = ledger.snapshot()
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the export must not change the ledger",
            afterConfirmation,
            afterExport,
        )
        ui.clickApp(P807Q2Flow1Facts.BACK_LABEL)
        ui.backToHome()
        assertTrue(
            "${P807Q2Flow1Facts.PREFIX} the export surface must return to the home overview",
            ui.awaitHomeSearchOrb(),
        )
        log(
            "${P807Q2Flow1Facts.PREFIX} PASS transactions=${afterExport.transactionTotal} postings=${afterExport.legs.size} " +
                "exportAmounts=[${EXPORTED_AMOUNTS.joinToString(",")}] imported=${detail.transactionId.value} " +
                "amount=${expected.amountText} ${CATALOG_MANAGED_CURRENCY.code}",
        )
    }

    // ------------------------------------------------------------------ export workbook assertions

    private fun assertExportedWorkbook(
        bytes: ByteArray,
        expected: P807ExpectedExportRow,
        detail: TransactionDetail,
    ) {
        val workbook = BoundedXlsxReader.read(bytes)
        assertEquals("${P807Q2Flow1Facts.PREFIX} the export resolves exactly one sheet", 1, workbook.numberOfSheets)
        val sheet = workbook.firstSheet
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the export carries the header row plus every ledger transaction",
            EXPORTED_ROWS + 1,
            sheet.lastRowNum + 1,
        )
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the header row carries the frozen ten columns",
            READABLE_EXPORT_HEADERS.size,
            sheet.getRow(0)!!.lastCellNum,
        )
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the header row is the frozen column contract",
            READABLE_EXPORT_HEADERS,
            rowTexts(sheet, 0),
        )
        val dataRows = (1..EXPORTED_ROWS).map { index -> rowTexts(sheet, index) }
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the export must carry the exact seeded and imported amounts",
            EXPORTED_AMOUNTS.sorted(),
            dataRows.map { row -> row[3] }.sorted(),
        )
        val matches =
            dataRows.filter { row ->
                row[3] == expected.amountText &&
                    row[2] == expected.kindLabel &&
                    row[5] == expected.account1Name &&
                    row[6] == expected.account2Name
            }
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} exactly one exported row may match the confirmed transaction: expected=${expected.logLine()} " +
                "rows=${dataRows.map { row -> row.joinToString("|") }}",
            1,
            matches.size,
        )
        val row = matches.single()
        assertEquals(
            "${P807Q2Flow1Facts.PREFIX} the imported transaction's exported row must equal the exporter's own A..J cells " +
                "(the ledger's note face and the J source label included)",
            expected.rowCells(detail.note.orEmpty()),
            row,
        )
        Log.i(TAG, "${P807Q2Flow1Facts.PREFIX} export rows=$EXPORTED_ROWS row=${row.joinToString("|")}")
    }

    // ------------------------------------------------------------------ display mirrors (app-ui internal copy)

    /**
     * The exact signed amount text the dark import preview renders for one candidate row
     * (`formatDarkPreviewSignedAmount`): an outgoing expense gets a leading `-` and an incoming
     * income a leading `+`; a neutral row stays unsigned. The export amount column keeps its own
     * unsigned [readableExportAmountText] shape and does not use this helper.
     */
    private fun candidateAmountText(
        minorUnits: Long,
        directionToken: String,
    ): String {
        val amountText = readableExportAmountText(minorUnits, CATALOG_MANAGED_CURRENCY.precision) + " " + CATALOG_MANAGED_CURRENCY.code
        return when (directionToken) {
            "out" -> "-$amountText"
            "in" -> "+$amountText"
            else -> amountText
        }
    }

    /**
     * The product's own result-row copy for [detail] (`flowRowHeaderText`, the shared search row
     * under the Android profile): Chinese business name · 统计 · 上海本地墙钟 · a non-blank note.
     */
    private fun searchRowText(detail: TransactionDetail): String {
        val time = statisticsPresentationTime(detail.statisticsAt).text()
        val note = detail.note?.takeIf { it.isNotBlank() }
        return transactionKindBusinessName(detail.kind) + " · 统计 " + time + (note?.let { " · $it" } ?: "")
    }

    /** `transactionDetailHeadlineAmount` for a two-leg EXPENSE (the exact signed amount headline). */
    private fun transactionHeadline(detail: TransactionDetail): String {
        val magnitude = detail.legs.maxOf { leg -> kotlin.math.abs(leg.amount.minorUnits) }
        return "-" + readableExportAmountText(magnitude, CATALOG_MANAGED_CURRENCY.precision) + " " + CATALOG_MANAGED_CURRENCY.code
    }

    /**
     * The exact signed amount text the transaction detail's per-leg row prints (`darkDetailSignedAmount`):
     * the product's own `presentationAmountText` (带符号金额 + 空格 + 币种代码), with a leading `+`
     * added for a positive leg, not a re-implementation. The accounting line renders the account name
     * and the category as one `账户 · 分类` node and the signed amount as its own node.
     */
    private fun detailLegAmountText(leg: TransactionDetailLeg): String {
        val raw = presentationAmountText(leg.amount.minorUnits, leg.amount.currency)
        return if (leg.amount.minorUnits > 0L) "+$raw" else raw
    }

    /**
     * The design gate: the formal ledger gains exactly one transaction. Polls the live ledger
     * (bounded) until the new transaction count and posting count land, so the authorize's async
     * per-item dispatch is not raced; a miss returns the last snapshot for the loud asserts.
     */
    private fun awaitConfirmationApplied(
        ledger: P807Q2Flow1Ledger,
        timeoutMillis: Long = CONFIRMATION_TIMEOUT_MILLIS,
    ): P807FormalSnapshot {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var snapshot = runCatching { ledger.snapshot() }.getOrNull()
        while (SystemClock.elapsedRealtime() < deadline) {
            val current = snapshot
            if (current != null && current.transactionTotal == EXPORTED_ROWS && current.legs.size == EXPORTED_POSTINGS) return current
            SystemClock.sleep(500)
            snapshot = runCatching { ledger.snapshot() }.getOrNull() ?: snapshot
        }
        return snapshot ?: ledger.snapshot()
    }

    /** One row's cell texts, positionally resolved (numeric cells carry their text in `rawValue`). */
    private fun rowTexts(
        sheet: BoundedXlsxReader.Sheet,
        rowIndex: Int,
    ): List<String> =
        (0 until READABLE_EXPORT_HEADERS.size).map { column ->
            sheet
                .getRow(rowIndex)!!
                .getCell(column)
                ?.let { cell -> cell.string ?: cell.rawValue }
                .orEmpty()
        }

    private companion object {
        const val TAG = "UnifiedLedger"

        /** The initial seed's two transactions plus the flow's one confirmed import. */
        const val EXPORTED_ROWS = 3

        /** The same two transactions' four postings plus the imported expense's two legs. */
        const val EXPORTED_POSTINGS = 6

        /** The ledger poll's bound: the authorize dispatches each item asynchronously. */
        const val CONFIRMATION_TIMEOUT_MILLIS = 120_000L

        /**
         * The exact exported amount column of the shared seed plus this flow's row: the transfer's
         * outflow leg (-12.34), the refundable expense (+21.00) and the imported expense (+7.77),
         * as the frozen signed decimal text.
         */
        val EXPORTED_AMOUNTS = listOf("-12.34", "21.00", "7.77")
    }
}
