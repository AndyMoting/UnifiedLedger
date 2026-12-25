package com.unifiedledger.ui

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.AnnotationReceiptOutcome
import com.unifiedledger.application.AnnotationRequestId
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.MerchantMonthlyAccumulationResult
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantCommandReceipt
import com.unifiedledger.application.TagMerchantCommandResult
import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantFilterPage
import com.unifiedledger.application.TagMerchantFilterReadResult
import com.unifiedledger.application.TagMerchantReceiptOutcome
import com.unifiedledger.application.TagMerchantRequestId
import com.unifiedledger.application.TransactionAnnotationReader
import com.unifiedledger.application.TransactionAnnotationReceipt
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.application.TransactionAnnotationSnapshot
import com.unifiedledger.application.projectCatalogSnapshot
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CatalogViolation
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.Counterparty
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CounterpartyNameVersion
import com.unifiedledger.domain.CounterpartyViolation
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.shell.DARK_MERCHANT_ACCUMULATION_DISCLOSURE
import com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_ANNOTATION_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkAnnotationUpdateOutcome
import com.unifiedledger.ui.shell.DarkCounterpartyCommandOutcome
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkTagMerchantAnnotatedEntriesResult
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantCommandOutcome
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkAnnotationFailureMessage
import com.unifiedledger.ui.shell.darkAnnotationUpdateOutcome
import com.unifiedledger.ui.shell.darkCounterpartyCommandOutcome
import com.unifiedledger.ui.shell.darkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationAmountLines
import com.unifiedledger.ui.shell.darkSearchResultAmountLineText
import com.unifiedledger.ui.shell.darkSearchResultItem
import com.unifiedledger.ui.shell.darkSearchTagGroupAmountText
import com.unifiedledger.ui.shell.darkSearchTagGroupTotalDisplays
import com.unifiedledger.ui.shell.darkSearchWindowSummary
import com.unifiedledger.ui.shell.darkSortTagMerchantFilterEntries
import com.unifiedledger.ui.shell.darkTagMerchantAnnotatedEntries
import com.unifiedledger.ui.shell.darkTagMerchantCommandOutcome
import com.unifiedledger.ui.shell.darkTagMerchantFilterFailureMessage
import com.unifiedledger.ui.shell.darkTagMerchantFilterResultFromRead
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkTagMerchantMappingTest {
    private val ledgerId = darkTagMerchantLedgerId
    private val cny = darkTagMerchantCny
    private val transactionId = darkTagMerchantTransactionId
    private val versionId = darkTagMerchantVersionId
    private val march = darkTagMerchantMarch
    private val assetId = darkTagMerchantAssetId
    private val expenseId = darkTagMerchantExpenseId
    private val tagA = darkTagMerchantTagA
    private val tagB = darkTagMerchantTagB

    private fun baseCatalog(): DarkTagMerchantCatalog = darkTagMerchantBaseCatalog()

    // ---- pure mapping helpers ----

    @Test
    fun catalogCommandOutcomeMappingPreservesFailureAndConflictCodes() {
        val receipt =
            TagMerchantCommandReceipt(
                requestId = TagMerchantRequestId("req-1"),
                outcome = TagMerchantReceiptOutcome.ACCEPTED,
                kind = CatalogItemKind.TAG,
                itemId = "tag-existing",
                newRevision = 2L,
            )
        assertEquals(
            DarkTagMerchantCommandOutcome.Accepted,
            darkTagMerchantCommandOutcome(TagMerchantCommandResult.Accepted(receipt)),
        )
        assertEquals(
            DarkTagMerchantCommandOutcome.NoChange,
            darkTagMerchantCommandOutcome(TagMerchantCommandResult.NoChange(receipt)),
        )
        val rejected =
            assertIs<DarkTagMerchantCommandOutcome.Rejected>(
                darkTagMerchantCommandOutcome(
                    TagMerchantCommandResult.Rejected(TagMerchantFailureCode.TAG_MERCHANT_HAS_REFERENCES),
                ),
            )
        assertEquals(TagMerchantFailureCode.TAG_MERCHANT_HAS_REFERENCES, rejected.failureCode)
        assertTrue(rejected.message.contains("已有交易引用"))

        val conflict =
            assertIs<DarkTagMerchantCommandOutcome.Conflict>(
                darkTagMerchantCommandOutcome(
                    TagMerchantCommandResult.Conflict(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT),
                ),
            )
        assertEquals(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT, conflict.failureCode)
        assertTrue(conflict.message.contains("目录已变化"))
    }

    @Test
    fun counterpartyCommandOutcomeMappingCoversViolations() {
        val created =
            CounterpartyCommandResult.Created(
                Counterparty(
                    id = CounterpartyId("cp-1"),
                    ledgerId = ledgerId,
                    name = "往来甲",
                    receivableAccountId = AccountId("acc-1"),
                    active = true,
                    nameHistory = listOf(CounterpartyNameVersion(1, "往来甲", true)),
                ),
            )
        val accepted = assertIs<DarkCounterpartyCommandOutcome.Accepted>(darkCounterpartyCommandOutcome(created))
        assertEquals(CounterpartyId("cp-1"), accepted.counterparty?.id)
        assertEquals("往来甲", accepted.counterparty?.name)

        val notFound =
            assertIs<DarkCounterpartyCommandOutcome.Rejected>(
                darkCounterpartyCommandOutcome(CounterpartyCommandResult.Rejected(CounterpartyViolation.CounterpartyNotFound)),
            )
        assertTrue(notFound.message.contains("往来对象"))
        val emptyName =
            assertIs<DarkCounterpartyCommandOutcome.Rejected>(
                darkCounterpartyCommandOutcome(CounterpartyCommandResult.Rejected(CatalogViolation.CatalogNameEmpty)),
            )
        assertEquals("名称不能为空", emptyName.message)
    }

    @Test
    fun annotationOutcomeMappingSurfacesConflictAndRejectionMessages() {
        val acceptedResult =
            TransactionAnnotationResult.Accepted(
                TransactionAnnotationReceipt(
                    requestId = AnnotationRequestId("annot-1"),
                    outcome = AnnotationReceiptOutcome.ACCEPTED,
                    transactionId = transactionId,
                    newAnnotationRevision = 3L,
                ),
            )
        assertEquals(
            DarkAnnotationUpdateOutcome.Accepted(3L),
            darkAnnotationUpdateOutcome(acceptedResult),
        )
        val conflict =
            assertIs<DarkAnnotationUpdateOutcome.Conflict>(
                darkAnnotationUpdateOutcome(
                    TransactionAnnotationResult.Conflict(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT),
                ),
            )
        assertEquals(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT, conflict.failureCode)
        assertTrue(conflict.message.contains("已被修改"))
        val rejected =
            assertIs<DarkAnnotationUpdateOutcome.Rejected>(
                darkAnnotationUpdateOutcome(
                    TransactionAnnotationResult.Rejected(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE),
                ),
            )
        assertTrue(rejected.message.contains("已停用"))
        assertTrue(darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_VOIDED_TRANSACTION).contains("作废"))
        assertTrue(darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG).isNotBlank())
    }

    // ---- filter / accumulation mapping ----

    private fun ledgerCatalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(assetId, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(expenseId, ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(CategoryId("category-1"), ledgerId, parentId = null, postingAccountId = expenseId, active = true),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("test catalog must be valid")
        }

    private fun filterEntry(
        transactionId: String,
        amountMinor: Long,
        tagIds: List<TagId>,
        statisticsAt: String,
        expenseAccountId: AccountId = expenseId,
    ): com.unifiedledger.application.TagMerchantFilterEntry =
        darkTagMerchantFilterEntry(
            transactionId = transactionId,
            amountMinor = amountMinor,
            tagIds = tagIds,
            statisticsAt = statisticsAt,
            expenseAccountId = expenseAccountId,
        )

    @Test
    fun filterResultSortsEntriesAndKeepsPerTagGroupsNonAdditive() {
        val tx1 = filterEntry("tx-1", 10_000L, listOf(tagA, tagB), "2026-03-10T02:00:00Z")
        val tx2 = filterEntry("tx-2", 10_000L, listOf(tagA), "2026-03-10T01:00:00Z")
        val tx3 = filterEntry("tx-3", 10_000L, listOf(tagB), "2026-03-10T00:00:00Z")
        val page =
            TagMerchantFilterPage(
                catalogItemVersion = 7L,
                entries = listOf(tx2, tx3, tx1),
                hasMore = true,
                nextCursor = TagMerchantFilterCursor(123L, "tx-3"),
                catalog = ledgerCatalog(),
            )
        val result =
            darkTagMerchantFilterResultFromRead(
                TagMerchantFilterReadResult.Success(page),
                selectedTagIds = setOf(tagA, tagB),
                ledgerId = ledgerId,
            )
        val loaded = assertIs<DarkTagMerchantFilterResult.Loaded>(result)
        assertEquals(7L, loaded.page.catalogItemVersion)
        assertTrue(loaded.page.hasMore)
        assertEquals(TagMerchantFilterCursor(123L, "tx-3"), loaded.page.nextCursor)
        // Display order: statisticsAt DESC, then occurredAt DESC, then transaction id ASC.
        assertEquals(listOf("tx-1", "tx-2", "tx-3"), loaded.page.entries.map { it.row.transactionId.value })
        assertEquals(20_000L, loaded.page.tagGroupTotals.getValue(tagA)[cny])
        assertEquals(20_000L, loaded.page.tagGroupTotals.getValue(tagB)[cny])
        assertTrue(
            loaded.page.tagGroupTotals.getValue(tagA)[cny]!! + loaded.page.tagGroupTotals.getValue(tagB)[cny]!! != 30_000L,
            "overlapping tag groups must never be added together",
        )
    }

    @Test
    fun filterResultFailsClosedOnReadFailureAndBadCatalog() {
        val failed =
            darkTagMerchantFilterResultFromRead(
                TagMerchantFilterReadResult.Failed(TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION),
                selectedTagIds = setOf(tagA),
                ledgerId = ledgerId,
            )
        val failure = assertIs<DarkTagMerchantFilterResult.Failed>(failed)
        assertEquals(TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION, failure.failureCode)
        assertTrue(failure.message.isNotBlank())

        val orphan = filterEntry("tx-orphan", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z", AccountId("account-unknown"))
        val badCatalog =
            darkTagMerchantFilterResultFromRead(
                TagMerchantFilterReadResult.Success(
                    TagMerchantFilterPage(
                        catalogItemVersion = 1L,
                        entries = listOf(orphan),
                        hasMore = false,
                        nextCursor = null,
                        catalog = ledgerCatalog(),
                    ),
                ),
                selectedTagIds = setOf(tagA),
                ledgerId = ledgerId,
            )
        assertEquals(
            TagMerchantFilterFailureCode.FILTER_BAD_CATALOG,
            assertIs<DarkTagMerchantFilterResult.Failed>(badCatalog).failureCode,
        )
    }

    @Test
    fun merchantAccumulationCarriesMandatoryDisclosureAndFailsClosed() {
        assertEquals("不含特殊消费", DARK_MERCHANT_ACCUMULATION_DISCLOSURE)
        val merchantId = MerchantId("m-1")
        val loaded =
            assertIs<DarkMerchantMonthlyAccumulationResult.Loaded>(
                darkMerchantMonthlyAccumulationResult(
                    merchantId = merchantId,
                    month = march,
                    result =
                        MerchantMonthlyAccumulationResult.Success(
                            catalogItemVersion = 3L,
                            netExpenseByCurrency = mapOf(cny to 3_000L),
                            transactionCount = 2,
                        ),
                ),
            )
        assertEquals("不含特殊消费", loaded.accumulation.disclosure)
        assertEquals(mapOf(cny to 3_000L), loaded.accumulation.netExpenseByCurrency)
        assertEquals(2, loaded.accumulation.transactionCount)
        assertEquals(march, loaded.accumulation.month)

        val failed =
            assertIs<DarkMerchantMonthlyAccumulationResult.Failed>(
                darkMerchantMonthlyAccumulationResult(
                    merchantId = merchantId,
                    month = march,
                    result = MerchantMonthlyAccumulationResult.Failed(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG),
                ),
            )
        assertEquals(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG, failed.failureCode)
        assertTrue(failed.message.isNotBlank())
    }

    @Test
    fun fakeGatewayAccumulationFailsClosedUntilResponderConfigured() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway()
            val failed =
                gateway.loadMerchantMonthlyAccumulation(MerchantId("m-1"), march)
            assertIs<DarkMerchantMonthlyAccumulationResult.Failed>(failed)

            gateway.accumulationResponder = { merchantId, month ->
                DarkMerchantMonthlyAccumulationResult.Loaded(
                    DarkMerchantMonthlyAccumulation(
                        merchantId = merchantId,
                        month = month,
                        netExpenseByCurrency = mapOf(cny to 1_234L),
                        transactionCount = 1,
                    ),
                )
            }
            val loaded =
                assertIs<DarkMerchantMonthlyAccumulationResult.Loaded>(
                    gateway.loadMerchantMonthlyAccumulation(MerchantId("m-1"), march),
                )
            assertEquals("不含特殊消费", loaded.accumulation.disclosure)
            assertEquals(1_234L, loaded.accumulation.netExpenseByCurrency[cny])
        }

    @Test
    fun customWindowSummaryDistinguishesDateOnlyAndIsoInstantRanges() {
        val instantSummary =
            darkSearchWindowSummary(
                SearchTimeWindow.Custom(
                    Instant.parse("2026-05-01T00:30:00Z"),
                    Instant.parse("2026-05-01T01:30:00Z"),
                ),
            )
        assertFalse(instantSummary.contains("2026-04-30"))
        assertTrue(instantSummary.contains("2026-05-01T00:30:00Z"))
        assertTrue(instantSummary.contains("2026-05-01T01:30:00Z"))

        val dateOnly = searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "2026-11-30")
        assertEquals("2026-11-01 至 2026-11-30", darkSearchWindowSummary(assertNotNull(dateOnly)))
        val sameDay = searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "2026-11-01")
        assertEquals("2026-11-01 至 2026-11-01", darkSearchWindowSummary(assertNotNull(sameDay)))
    }

    @Test
    fun tagMerchantAnnotatedEntriesFailExplicitlyOnAnnotationReadFailure() {
        val row = filterEntry("tx-1", 10_000L, emptyList(), "2026-03-10T02:00:00Z").row
        val missing =
            assertIs<DarkTagMerchantAnnotatedEntriesResult.Failed>(
                darkTagMerchantAnnotatedEntries(ledgerId, listOf(row), reader = null),
            )
        assertEquals(DARK_TAG_MERCHANT_ANNOTATION_UNAVAILABLE_MESSAGE, missing.message)

        val throwing = TransactionAnnotationReader { _, _ -> throw IllegalStateException("annotation db failure") }
        val failed =
            assertIs<DarkTagMerchantAnnotatedEntriesResult.Failed>(
                darkTagMerchantAnnotatedEntries(ledgerId, listOf(row), throwing),
            )
        assertEquals(DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE, failed.message)

        val nullSnapshot = TransactionAnnotationReader { _, _ -> null }
        val failedNull =
            assertIs<DarkTagMerchantAnnotatedEntriesResult.Failed>(
                darkTagMerchantAnnotatedEntries(ledgerId, listOf(row), nullSnapshot),
            )
        assertEquals(DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE, failedNull.message)

        val cancellation = CancellationException("annotation-cancel")
        val cancelling = TransactionAnnotationReader { _, _ -> throw cancellation }
        assertSame(
            cancellation,
            assertFailsWith<CancellationException> {
                darkTagMerchantAnnotatedEntries(ledgerId, listOf(row), cancelling)
            },
        )

        val loaded =
            assertIs<DarkTagMerchantAnnotatedEntriesResult.Loaded>(
                darkTagMerchantAnnotatedEntries(
                    ledgerId = ledgerId,
                    rows = listOf(row),
                    reader =
                        TransactionAnnotationReader { _, transaction ->
                            TransactionAnnotationSnapshot(
                                ledgerId = ledgerId,
                                transactionId = transaction,
                                currentAnnotationRevision = 1L,
                                currentVersionId = versionId,
                                tagIds = listOf(tagA),
                                merchantId = MerchantId("m-existing"),
                            )
                        },
                ),
            )
        assertEquals(listOf(tagA), loaded.entries.single().tagIds)
        assertEquals(MerchantId("m-existing"), loaded.entries.single().merchantId)
    }

    @Test
    fun tagMerchantSearchProjectionMatchesRegularSearchAmounts() {
        val entry = filterEntry("tx-1", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z")
        val catalog = ledgerCatalog()
        val snapshot = projectCatalogSnapshot(CatalogAuthority(ledgerId, catalog, 1L))
        val result =
            darkTagMerchantFilterResultFromRead(
                result =
                    TagMerchantFilterReadResult.Success(
                        TagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(entry),
                            hasMore = false,
                            nextCursor = null,
                            catalog = catalog,
                        ),
                    ),
                selectedTagIds = setOf(tagA),
                ledgerId = ledgerId,
            ) { item -> darkSearchResultItem(item.row, snapshot, catalog) }
        val loaded = assertIs<DarkTagMerchantFilterResult.Loaded>(result)
        val projected =
            assertNotNull(
                loaded.page.entries
                    .single()
                    .searchItem,
            )
        val regular = darkSearchResultItem(entry.row, snapshot, catalog)
        assertEquals(regular.amountLines, projected.amountLines)
        assertEquals(regular.headerText, projected.headerText)
        assertEquals(regular.categoryBadges, projected.categoryBadges)
        assertTrue(projected.amountLines.isNotEmpty())

        val sorted = darkSortTagMerchantFilterEntries(loaded.page.entries)
        assertEquals(projected, sorted.single().searchItem)
    }

    @Test
    fun tagMerchantSearchUiHelpersMaskAmountsWhenEnabled() {
        val accumulation =
            DarkMerchantMonthlyAccumulation(
                merchantId = MerchantId("m-existing"),
                month = march,
                netExpenseByCurrency = mapOf(cny to 1_234L),
                transactionCount = 2,
            )
        assertEquals(listOf("12.34 CNY"), darkSearchMerchantAccumulationAmountLines(accumulation))
        val maskedAccumulation = darkSearchMerchantAccumulationAmountLines(accumulation, masked = true)
        assertTrue(maskedAccumulation.single().contains(HIG_AMOUNT_MASK_TOKEN))
        assertFalse(maskedAccumulation.single().contains("12.34"))

        assertEquals("12.34 CNY", darkSearchTagGroupAmountText(mapOf(cny to 1_234L)))
        val maskedGroup = darkSearchTagGroupAmountText(mapOf(cny to 1_234L), masked = true)
        assertTrue(maskedGroup.contains(HIG_AMOUNT_MASK_TOKEN))
        assertFalse(maskedGroup.contains("12.34"))

        val displays =
            darkSearchTagGroupTotalDisplays(
                totals = mapOf(tagA to mapOf(cny to 1_234L)),
                catalog = baseCatalog(),
                masked = true,
            )
        assertTrue(
            displays
                .single()
                .amountLines
                .single()
                .contains(HIG_AMOUNT_MASK_TOKEN),
        )
        assertFalse(
            displays
                .single()
                .amountLines
                .single()
                .contains("12.34"),
        )

        val line = DarkLedgerAmountLine(accountName = "银行卡", minorUnits = -10_000L, currency = cny)
        val maskedLine = darkSearchResultAmountLineText(line, masked = true)
        assertTrue(maskedLine.contains("银行卡"))
        assertTrue(maskedLine.contains(HIG_AMOUNT_MASK_TOKEN))
        assertFalse(maskedLine.contains("100.00"))
        assertEquals(-10_000L, line.minorUnits)
    }
}
