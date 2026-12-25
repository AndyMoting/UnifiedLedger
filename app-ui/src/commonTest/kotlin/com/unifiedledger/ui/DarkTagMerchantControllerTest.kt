package com.unifiedledger.ui

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.AnnotationReceiptOutcome
import com.unifiedledger.application.AnnotationRequestId
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.LedgerEntryRow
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
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_MERCHANT_ACCUMULATION_DISCLOSURE
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
import com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_ANNOTATION_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkAnnotationEditController
import com.unifiedledger.ui.shell.DarkAnnotationUpdateOutcome
import com.unifiedledger.ui.shell.DarkCounterpartyCommandOutcome
import com.unifiedledger.ui.shell.DarkCounterpartyItem
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkTagMerchantAnnotatedEntriesResult
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantCatalogResult
import com.unifiedledger.ui.shell.DarkTagMerchantCommandOutcome
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantGateway
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import com.unifiedledger.ui.shell.DarkTagMerchantManagerController
import com.unifiedledger.ui.shell.DarkTagMerchantManagerTab
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.DarkTransactionAnnotation
import com.unifiedledger.ui.shell.DarkTransactionAnnotationResult
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkAnnotationFailureMessage
import com.unifiedledger.ui.shell.darkAnnotationMerchantLabel
import com.unifiedledger.ui.shell.darkAnnotationTagLabel
import com.unifiedledger.ui.shell.darkAnnotationUpdateOutcome
import com.unifiedledger.ui.shell.darkAnnotationVisibleMerchants
import com.unifiedledger.ui.shell.darkAnnotationVisibleTags
import com.unifiedledger.ui.shell.darkCounterpartyCommandOutcome
import com.unifiedledger.ui.shell.darkManagerSupportsDelete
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkTagMerchantControllerTest {
    private val ledgerId = LedgerId("ledger-tag-merchant")
    private val cny = CurrencyUnit("CNY", 2)
    private val transactionId = TransactionId("tx-1")
    private val versionId = TransactionVersionId("version-1")
    private val march = YearMonth(2026, 3)

    private fun item(
        kind: CatalogItemKind,
        id: String,
        name: String,
        active: Boolean = true,
        tombstoned: Boolean = false,
        revision: Long = 1L,
    ): DarkTagMerchantItem =
        DarkTagMerchantItem(
            kind = kind,
            id = id,
            name = name,
            active = active,
            tombstoned = tombstoned,
            revision = revision,
        )

    private fun baseCatalog(): DarkTagMerchantCatalog =
        DarkTagMerchantCatalog(
            tags =
                listOf(
                    item(CatalogItemKind.TAG, "tag-existing", "日常"),
                    item(CatalogItemKind.TAG, "tag-off", "停用标签", active = false),
                    item(CatalogItemKind.TAG, "tag-off-2", "另一个停用标签", active = false),
                    item(CatalogItemKind.TAG, "tag-dead", "删除标签", active = false, tombstoned = true),
                ),
            merchants =
                listOf(
                    item(CatalogItemKind.MERCHANT, "m-existing", "商家甲"),
                    item(CatalogItemKind.MERCHANT, "m-off", "停用商家", active = false),
                    item(CatalogItemKind.MERCHANT, "m-off-2", "另一个停用商家", active = false),
                ),
            counterparties = listOf(DarkCounterpartyItem(CounterpartyId("cp-existing"), "往来甲", active = true)),
            catalogItemVersion = 4L,
        )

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

    private val assetId = AccountId("account-asset")
    private val expenseId = AccountId("account-expense")
    private val tagA = TagId("tag-a")
    private val tagB = TagId("tag-b")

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
    ): com.unifiedledger.application.TagMerchantFilterEntry {
        val instant = Instant.parse(statisticsAt)
        return com.unifiedledger.application.TagMerchantFilterEntry(
            row =
                LedgerEntryRow(
                    transactionId = TransactionId(transactionId),
                    currentVersionId = TransactionVersionId("version-$transactionId"),
                    kind = TransactionKind.EXPENSE,
                    occurredAt = instant,
                    statisticsAt = instant,
                    note = null,
                    postings =
                        listOf(
                            Posting(PostingId("p-$transactionId-expense"), expenseAccountId, Money.ofMinor(amountMinor, cny)),
                            Posting(PostingId("p-$transactionId-asset"), assetId, Money.ofMinor(-amountMinor, cny)),
                        ),
                ),
            tagIds = tagIds,
            merchantId = null,
        )
    }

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

    // ---- manager controller ----

    @Test
    fun managerLoadsCatalogAndFailsClosedWhenUnavailable() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            assertIs<DarkTagMerchantCatalogResult.Loaded>(controller.load())
            assertEquals(baseCatalog(), controller.catalog)
            assertNull(controller.loadError)

            gateway.catalogAvailable = false
            assertEquals(
                DarkTagMerchantCatalogResult.Unavailable(com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE),
                controller.load(),
            )
            assertNull(controller.catalog)
            assertTrue(controller.loadError != null)

            gateway.catalogAvailable = true
            gateway.catalogLoadError = "读取失败"
            assertEquals(DarkTagMerchantCatalogResult.Unavailable("读取失败"), controller.load())
            assertNull(controller.catalog)
            assertEquals("读取失败", controller.loadError)

            val unwired = DarkTagMerchantManagerController(null)
            assertIs<DarkTagMerchantCatalogResult.Unavailable>(unwired.load())
            assertNull(unwired.catalog)
            assertEquals("当前暂不支持标签与商家管理", unwired.loadError)
        }

    @Test
    fun managerCreateRenameToggleAndTombstoneDeleteHonorsCasAndReferences() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()
            val loadsAfterLoad = gateway.catalogLoads

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.createTag("  新标签  "))
            assertTrue(controller.feedbackMessage == "已保存" && !controller.feedbackIsError)
            assertEquals(loadsAfterLoad + 1, gateway.catalogLoads)
            val created = controller.catalog!!.tags.first { it.name == "新标签" }
            assertTrue(created.active && !created.tombstoned)

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.renameItem(created, "重命名标签"))
            val renamed = controller.catalog!!.tags.first { it.id == created.id }
            assertEquals("重命名标签", renamed.name)
            assertEquals(created.revision + 1, renamed.revision)

            val loadsBeforeConflict = gateway.catalogLoads
            val stale = controller.renameItem(created, "过期修改")
            val conflict = assertIs<DarkTagMerchantCommandOutcome.Conflict>(stale)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT, conflict.failureCode)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))
            assertTrue(controller.feedbackMessage.orEmpty().contains("重试"))
            assertTrue(controller.feedbackIsError)
            assertEquals(loadsBeforeConflict + 1, gateway.catalogLoads)

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.setItemActive(renamed, false))
            val disabled = controller.catalog!!.tags.first { it.id == created.id }
            assertTrue(!disabled.active && !disabled.tombstoned)

            gateway.referencedCatalogItemIds = setOf(created.id)
            val referenced = controller.deleteItem(disabled)
            val rejected = assertIs<DarkTagMerchantCommandOutcome.Rejected>(referenced)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_HAS_REFERENCES, rejected.failureCode)
            assertEquals("已有交易引用，不能删除，请改用停用", rejected.message)
            assertTrue(controller.feedbackIsError)
            assertTrue(
                !controller.catalog!!
                    .tags
                    .first { it.id == created.id }
                    .tombstoned,
            )

            gateway.referencedCatalogItemIds = emptySet()
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.deleteItem(disabled))
            val deleted = controller.catalog!!.tags.first { it.id == created.id }
            assertTrue(deleted.tombstoned && !deleted.active)
        }

    @Test
    fun managerCreateMerchantRejectsDuplicateNameAndSupportsDeleteCapability() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.createMerchant("新商家"))
            val duplicate = controller.createMerchant("新商家")
            val rejected = assertIs<DarkTagMerchantCommandOutcome.Rejected>(duplicate)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_NAME_CONFLICT, rejected.failureCode)
            assertTrue(rejected.message.contains("名称已存在"))
            assertTrue(controller.feedbackIsError)

            assertTrue(darkManagerSupportsDelete(DarkTagMerchantManagerTab.TAGS))
            assertTrue(darkManagerSupportsDelete(DarkTagMerchantManagerTab.MERCHANTS))
            assertTrue(!darkManagerSupportsDelete(DarkTagMerchantManagerTab.COUNTERPARTIES))
            assertTrue(darkManagerSupportsDelete(CatalogItemKind.TAG))
            assertTrue(darkManagerSupportsDelete(CatalogItemKind.MERCHANT))
            assertTrue(!darkManagerSupportsDelete(null))
        }

    @Test
    fun managerCounterpartyIsAppendOnlyAndNeverHardDeleted() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()

            val created = assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.createCounterparty("新往来"))
            val newItem = created.counterparty!!
            assertEquals("新往来", newItem.name)
            assertTrue(controller.catalog!!.counterparties.any { it.id == newItem.id })

            assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.renameCounterparty(newItem, "改名往来"))
            val renamed = controller.catalog!!.counterparties.first { it.id == newItem.id }
            assertEquals("改名往来", renamed.name)
            assertEquals("名称不能为空", assertIs<DarkCounterpartyCommandOutcome.Rejected>(controller.renameCounterparty(renamed, " ")).message)

            assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.setCounterpartyActive(renamed, false))
            val disabled = controller.catalog!!.counterparties.first { it.id == newItem.id }
            assertTrue(!disabled.active)
            // Append-only: no counterparty was removed or tombstoned.
            assertTrue(controller.catalog!!.counterparties.any { it.id == newItem.id && it.name == "改名往来" })
            assertEquals(2, controller.catalog!!.counterparties.size)

            gateway.counterpartyAvailable = false
            val unavailable = assertIs<DarkCounterpartyCommandOutcome.Unavailable>(controller.createCounterparty("x"))
            assertTrue(unavailable.message.contains("往来对象"))
        }

    @Test
    fun managerRethrowsCancellationAndClearsBusyFlag() =
        runBlocking<Unit> {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val loadToken = CancellationException("load-cancel")
            val cancellingLoad =
                object : DarkTagMerchantGateway by base {
                    override suspend fun loadCatalog(): DarkTagMerchantCatalogResult = throw loadToken
                }
            val loadController = DarkTagMerchantManagerController(cancellingLoad)
            val loadError = assertFailsWith<CancellationException> { loadController.load() }
            assertSame(loadToken, loadError)
            assertTrue(!loadController.loading)

            base.catalogAvailable = true
            val createToken = CancellationException("create-cancel")
            val cancellingCreate =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome = throw createToken
                }
            val createController = DarkTagMerchantManagerController(cancellingCreate)
            createController.load()
            val createError = assertFailsWith<CancellationException> { createController.createTag("取消") }
            assertSame(createToken, createError)
            assertTrue(!createController.busy)
        }

    // ---- annotation edit controller ----

    private fun seedAnnotation(gateway: FakeDarkTagMerchantGateway) {
        gateway.seedAnnotation(
            DarkTransactionAnnotation(
                transactionId = transactionId,
                tagIds = setOf(TagId("tag-off")),
                merchantId = MerchantId("m-off"),
                annotationRevision = 2L,
                currentVersionId = versionId,
                retainedTagIds = setOf(TagId("tag-off")),
                retainedMerchantId = MerchantId("m-off"),
            ),
        )
    }

    @Test
    fun editLoadsAnnotationAndCatalogWithRetainedInactiveAssociation() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            assertTrue(controller.load(transactionId))
            val annotation = controller.annotation!!
            assertEquals(2L, annotation.annotationRevision)
            assertEquals(versionId, annotation.currentVersionId)
            assertEquals(setOf(TagId("tag-off")), annotation.retainedTagIds)
            assertEquals(MerchantId("m-off"), annotation.retainedMerchantId)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            val catalog = controller.catalog!!
            val visibleTags = darkAnnotationVisibleTags(catalog, annotation.retainedTagIds)
            assertEquals(setOf("tag-existing", "tag-off"), visibleTags.map { it.id }.toSet())
            assertTrue(visibleTags.none { it.tombstoned })
            val visibleMerchants = darkAnnotationVisibleMerchants(catalog, annotation.retainedMerchantId)
            assertEquals(setOf("m-existing", "m-off"), visibleMerchants.map { it.id }.toSet())

            val inactiveTag = catalog.tags.first { it.id == "tag-off" }
            assertEquals("停用标签（已停用）", darkAnnotationTagLabel(inactiveTag))
            assertEquals("日常", darkAnnotationTagLabel(catalog.tags.first { it.id == "tag-existing" }))
            assertEquals("停用商家（已停用）", darkAnnotationMerchantLabel(catalog.merchants.first { it.id == "m-off" }))
        }

    @Test
    fun editKeepsRetainedInactiveButRejectsNewlySelectingDeactivatedItems() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)

            controller.toggleTag(TagId("tag-active-missing"))
            assertTrue(controller.feedbackIsError)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)

            // New selection of a deactivated tag is disallowed in the controller and leaves selection unchanged.
            controller.clearFeedback()
            controller.toggleTag(TagId("tag-off-2"))
            assertTrue(controller.feedbackIsError)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已停用"))
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)

            // New selection of a deactivated merchant is disallowed too.
            controller.clearFeedback()
            controller.selectMerchant(MerchantId("m-off-2"))
            assertTrue(controller.feedbackIsError)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            // Retained inactive tag can be kept; an active tag/merchant can be selected.
            controller.toggleTag(TagId("tag-existing"))
            controller.selectMerchant(MerchantId("m-existing"))
            assertEquals(setOf(TagId("tag-off"), TagId("tag-existing")), controller.selectedTagIds)
            assertEquals(MerchantId("m-existing"), controller.selectedMerchantId)

            val result = controller.submit()
            val accepted = assertIs<DarkAnnotationUpdateOutcome.Accepted>(result)
            assertEquals(3L, accepted.newAnnotationRevision)
            val request = gateway.updateRequests.single()
            assertEquals(transactionId, request.transactionId)
            assertEquals(setOf(TagId("tag-off"), TagId("tag-existing")), request.tagIds)
            assertEquals(MerchantId("m-existing"), request.merchantId)
            assertEquals(2L, request.expectedAnnotationRevision)
            assertEquals(versionId, request.expectedCurrentVersionId)
            assertEquals(setOf(TagId("tag-off")), request.retainedTagIds)
            assertEquals(MerchantId("m-off"), request.retainedMerchantId)
            assertEquals(3L, controller.annotation?.annotationRevision)
            assertTrue(!controller.feedbackIsError)

            // The gateway itself rejects a newly selected deactivated tag/merchant not in the retained set.
            val rejectedTag =
                gateway.updateTransactionAnnotation(
                    transactionId = transactionId,
                    tagIds = setOf(TagId("tag-off-2")),
                    merchantId = null,
                    expectedAnnotationRevision = 3L,
                    expectedCurrentVersionId = versionId,
                    retainedTagIds = setOf(TagId("tag-off")),
                    retainedMerchantId = MerchantId("m-off"),
                )
            assertEquals(
                AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE,
                assertIs<DarkAnnotationUpdateOutcome.Rejected>(rejectedTag).failureCode,
            )
            val rejectedMerchant =
                gateway.updateTransactionAnnotation(
                    transactionId = transactionId,
                    tagIds = emptySet(),
                    merchantId = MerchantId("m-off-2"),
                    expectedAnnotationRevision = 3L,
                    expectedCurrentVersionId = versionId,
                    retainedTagIds = setOf(TagId("tag-off")),
                    retainedMerchantId = MerchantId("m-off"),
                )
            assertEquals(
                AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE,
                assertIs<DarkAnnotationUpdateOutcome.Rejected>(rejectedMerchant).failureCode,
            )
        }

    @Test
    fun editRevisionAndVersionConflictsReloadAndPromptRetry() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))
            val loadsBefore = gateway.annotationLoads to gateway.catalogLoads

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Conflict(
                    AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT),
                )
            val revisionConflict = assertIs<DarkAnnotationUpdateOutcome.Conflict>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT, revisionConflict.failureCode)
            assertEquals(loadsBefore.first + 1, gateway.annotationLoads)
            assertEquals(loadsBefore.second + 1, gateway.catalogLoads)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))
            assertTrue(controller.feedbackMessage.orEmpty().contains("重试"))
            assertTrue(controller.feedbackIsError)
            // The reload reset the pending selection to the freshly loaded snapshot.
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Conflict(
                    AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT),
                )
            controller.toggleTag(TagId("tag-existing"))
            val versionConflict = assertIs<DarkAnnotationUpdateOutcome.Conflict>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT, versionConflict.failureCode)
            assertEquals(loadsBefore.first + 2, gateway.annotationLoads)
            assertEquals(loadsBefore.second + 2, gateway.catalogLoads)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))

            gateway.updateResultOverride = null
            controller.toggleTag(TagId("tag-existing"))
            val retried = assertIs<DarkAnnotationUpdateOutcome.Accepted>(controller.submit())
            assertEquals(3L, retried.newAnnotationRevision)
            assertEquals(3, gateway.updateRequests.size)
            assertEquals(2L, gateway.updateRequests.last().expectedAnnotationRevision)
        }

    @Test
    fun editRejectedOutcomeSurfacesMessageWithoutReload() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            val loadsBefore = gateway.annotationLoads to gateway.catalogLoads

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Rejected(
                    AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE),
                )
            val rejected = assertIs<DarkAnnotationUpdateOutcome.Rejected>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE, rejected.failureCode)
            assertTrue(controller.feedbackIsError)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已停用"))
            assertEquals(loadsBefore, gateway.annotationLoads to gateway.catalogLoads)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
        }

    @Test
    fun editFailsClosedWhenUnwiredOrReadsUnavailable() =
        runBlocking<Unit> {
            val unwired = DarkAnnotationEditController(null)
            assertTrue(!unwired.load(transactionId))
            assertNull(unwired.annotation)
            assertNull(unwired.catalog)
            assertEquals("当前暂不支持修改标签与商家", unwired.loadError)

            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            gateway.annotationAvailable = false
            val controller = DarkAnnotationEditController(gateway)
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertNull(controller.catalog)

            gateway.annotationAvailable = true
            gateway.annotationLoadError = "交易读取失败"
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertEquals("交易读取失败", controller.loadError)

            gateway.annotationLoadError = null
            gateway.catalogLoadError = "目录读取失败"
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertNull(controller.catalog)
            assertEquals("目录读取失败", controller.loadError)
        }

    @Test
    fun editRethrowsCancellationOnLoadAndSubmit() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val loadToken = CancellationException("annot-load-cancel")
            val cancellingLoad =
                object : DarkTagMerchantGateway by gateway {
                    override suspend fun loadTransactionAnnotation(
                        transactionId: TransactionId,
                    ): DarkTransactionAnnotationResult = throw loadToken
                }
            val loadController = DarkAnnotationEditController(cancellingLoad)
            val loadError = assertFailsWith<CancellationException> { loadController.load(transactionId) }
            assertSame(loadToken, loadError)
            assertTrue(!loadController.loading)

            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            val submitToken = CancellationException("annot-submit-cancel")
            val cancellingUpdate =
                object : DarkTagMerchantGateway by gateway {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                    ): DarkAnnotationUpdateOutcome = throw submitToken
                }
            val submitController = DarkAnnotationEditController(cancellingUpdate)
            submitController.load(transactionId)
            val submitError = assertFailsWith<CancellationException> { submitController.submit() }
            assertSame(submitToken, submitError)
            assertTrue(!submitController.submitting)
        }

    @Test
    fun annotationSelectionFiltersTombstonedItemsAndKeepsRetainedOnlyItems() {
        val catalog = baseCatalog()
        val retained = setOf(TagId("tag-off"), TagId("tag-missing"))
        val visibleTags = darkAnnotationVisibleTags(catalog, retained)
        assertEquals(setOf("tag-existing", "tag-off"), visibleTags.map { it.id }.toSet())
        assertTrue(visibleTags.none { it.tombstoned })
        val visibleMerchants = darkAnnotationVisibleMerchants(catalog, MerchantId("m-off"))
        assertEquals(setOf("m-existing", "m-off"), visibleMerchants.map { it.id }.toSet())
        assertTrue(visibleMerchants.none { it.id == "m-off-2" })
    }

    // ---- overlapping cursor pages / write dismissal guards ----

    @Test
    fun overlappingCursorPageIsRejectedWithoutDoubleCountingTagGroupTotals() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, march)
            controller.toggleTag(tagA)
            val nextCursor = TagMerchantFilterCursor(100L, "tx-2")
            val firstPage =
                listOf(
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-1", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-2", 10_000L, listOf(tagA), "2026-03-10T01:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                )
            val overlappingSecondPage =
                listOf(
                    // tx-2 repeats a previously loaded transaction: totals must never count it twice.
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-2", 10_000L, listOf(tagA), "2026-03-10T01:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-3", 10_000L, listOf(tagA), "2026-03-09T00:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                )
            gateway.combinedFilterResponder = { _, _, cursor ->
                if (cursor == null) {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = firstPage,
                            hasMore = true,
                            nextCursor = nextCursor,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 20_000L)),
                        ),
                    )
                } else {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = overlappingSecondPage,
                            hasMore = false,
                            nextCursor = null,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 20_000L)),
                        ),
                    )
                }
            }
            assertTrue(controller.submit(scope))
            assertEquals(20_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })

            assertTrue(controller.loadMore(scope))
            // Overlapping page was rejected: totals stay at the first page's value (not 40_000).
            assertEquals(20_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })
            assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.loadMoreFailure)
            assertNull(controller.nextCursor)
        }

    @Test
    fun annotationEditBlocksDismissWhileSubmitIsInFlight() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(base)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                    ): DarkAnnotationUpdateOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.updateTransactionAnnotation(
                            transactionId = transactionId,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            expectedAnnotationRevision = expectedAnnotationRevision,
                            expectedCurrentVersionId = expectedCurrentVersionId,
                            retainedTagIds = retainedTagIds,
                            retainedMerchantId = retainedMerchantId,
                        )
                    }
                }
            val controller = DarkAnnotationEditController(gated)
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))
            assertTrue(controller.canDismiss)

            val pending = async(Dispatchers.Unconfined) { controller.submit() }
            started.await()
            assertFalse(controller.canDismiss)
            assertNull(controller.submit())
            gate.complete(Unit)
            assertIs<DarkAnnotationUpdateOutcome.Accepted>(pending.await())
            assertTrue(controller.canDismiss)
        }

    @Test
    fun managerBlocksDismissWhileCatalogWriteIsInFlight() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.createCatalogItem(kind, name)
                    }
                }
            val controller = DarkTagMerchantManagerController(gated)
            controller.load()
            assertTrue(controller.canDismiss)

            val pending = async(Dispatchers.Unconfined) { controller.createTag("新标签") }
            started.await()
            assertFalse(controller.canDismiss)
            assertEquals(
                DarkTagMerchantCommandOutcome.Unavailable("正在处理，请稍候"),
                controller.createTag("另一个"),
            )
            gate.complete(Unit)
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, pending.await())
            assertTrue(controller.canDismiss)
        }

    @Test
    fun firstPageDuplicateTransactionIdsAreRejectedBeforeAggregation() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, march)
            controller.toggleTag(tagA)
            val duplicate =
                DarkTagMerchantFilterEntry(
                    row = filterEntry("tx-1", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z").row,
                    tagIds = listOf(tagA),
                    merchantId = null,
                )
            gateway.combinedFilterResponder = { _, _, _ ->
                DarkTagMerchantFilterResult.Loaded(
                    DarkTagMerchantFilterPage(
                        catalogItemVersion = 1L,
                        entries = listOf(duplicate, duplicate),
                        hasMore = true,
                        nextCursor = TagMerchantFilterCursor(100L, "tx-1"),
                        tagGroupTotals = mapOf(tagA to mapOf(cny to 10_000L)),
                    ),
                )
            }
            assertTrue(controller.submit(scope))
            assertTrue(controller.entries.isEmpty())
            assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.failure)
            assertTrue(controller.tagGroupTotals.isEmpty())
            assertNull(controller.nextCursor)
            assertFalse(controller.hasMore)
            assertNull(controller.loadMoreFailure)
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

    @Test
    fun annotationSubmittingCallbackFiresSynchronouslyAroundSuspension() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(base)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                    ): DarkAnnotationUpdateOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.updateTransactionAnnotation(
                            transactionId = transactionId,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            expectedAnnotationRevision = expectedAnnotationRevision,
                            expectedCurrentVersionId = expectedCurrentVersionId,
                            retainedTagIds = retainedTagIds,
                            retainedMerchantId = retainedMerchantId,
                        )
                    }
                }
            val events = mutableListOf<Boolean>()
            val controller = DarkAnnotationEditController(gated, onSubmittingChanged = { events += it })
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))

            val pending = async(Dispatchers.Unconfined) { controller.submit() }
            started.await()
            assertEquals(listOf(true), events)
            assertTrue(controller.submitting)
            assertFalse(controller.canDismiss)

            gate.complete(Unit)
            assertIs<DarkAnnotationUpdateOutcome.Accepted>(pending.await())
            assertEquals(listOf(true, false), events)
            assertTrue(controller.canDismiss)
        }

    @Test
    fun managerBusyCallbackFiresSynchronouslyAroundSuspension() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.createCatalogItem(kind, name)
                    }
                }
            val events = mutableListOf<Boolean>()
            val controller = DarkTagMerchantManagerController(gated, onBusyChanged = { events += it })
            controller.load()

            val pending = async(Dispatchers.Unconfined) { controller.createTag("新标签") }
            started.await()
            assertEquals(listOf(true), events)
            assertTrue(controller.busy)
            assertFalse(controller.canDismiss)

            gate.complete(Unit)
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, pending.await())
            assertEquals(listOf(true, false), events)
            assertTrue(controller.canDismiss)
        }
}
