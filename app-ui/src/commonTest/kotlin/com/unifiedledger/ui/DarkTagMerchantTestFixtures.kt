package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DarkCounterpartyItem
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

internal val darkTagMerchantLedgerId = LedgerId("ledger-tag-merchant")
internal val darkTagMerchantCny = CurrencyUnit("CNY", 2)
internal val darkTagMerchantTransactionId = TransactionId("tx-1")
internal val darkTagMerchantVersionId = TransactionVersionId("version-1")
internal val darkTagMerchantMarch = YearMonth(2026, 3)
internal val darkTagMerchantAssetId = AccountId("account-asset")
internal val darkTagMerchantExpenseId = AccountId("account-expense")
internal val darkTagMerchantTagA = TagId("tag-a")
internal val darkTagMerchantTagB = TagId("tag-b")

internal fun darkTagMerchantItem(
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

internal fun darkTagMerchantBaseCatalog(): DarkTagMerchantCatalog =
    DarkTagMerchantCatalog(
        tags =
            listOf(
                darkTagMerchantItem(CatalogItemKind.TAG, "tag-existing", "日常"),
                darkTagMerchantItem(CatalogItemKind.TAG, "tag-off", "停用标签", active = false),
                darkTagMerchantItem(CatalogItemKind.TAG, "tag-off-2", "另一个停用标签", active = false),
                darkTagMerchantItem(CatalogItemKind.TAG, "tag-dead", "删除标签", active = false, tombstoned = true),
            ),
        merchants =
            listOf(
                darkTagMerchantItem(CatalogItemKind.MERCHANT, "m-existing", "商家甲"),
                darkTagMerchantItem(CatalogItemKind.MERCHANT, "m-off", "停用商家", active = false),
                darkTagMerchantItem(CatalogItemKind.MERCHANT, "m-off-2", "另一个停用商家", active = false),
            ),
        counterparties = listOf(DarkCounterpartyItem(CounterpartyId("cp-existing"), "往来甲", active = true)),
        catalogItemVersion = 4L,
    )

internal fun darkTagMerchantFilterEntry(
    transactionId: String,
    amountMinor: Long,
    tagIds: List<TagId>,
    statisticsAt: String,
    expenseAccountId: AccountId,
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
                        Posting(PostingId("p-$transactionId-expense"), expenseAccountId, Money.ofMinor(amountMinor, darkTagMerchantCny)),
                        Posting(PostingId("p-$transactionId-asset"), darkTagMerchantAssetId, Money.ofMinor(-amountMinor, darkTagMerchantCny)),
                    ),
            ),
        tagIds = tagIds,
        merchantId = null,
    )
}
