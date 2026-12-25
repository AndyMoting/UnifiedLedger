package com.unifiedledger.ui.shell

import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.tagMerchantFailureMessage

internal fun createCatalogItemInLease(
    facade: P503LedgerFacade,
    kind: CatalogItemKind,
    name: String,
): DarkTagMerchantCommandOutcome {
    val command =
        facade.executeTagMerchantCommand
            ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
    return darkTagMerchantCommandOutcome(command.createItem(facade.ledgerId, kind, name, expectedRevision = 0L))
}

internal fun renameCatalogItemInLease(
    facade: P503LedgerFacade,
    id: String,
    name: String,
    expectedRevision: Long,
    kind: CatalogItemKind?,
): DarkTagMerchantCommandOutcome {
    val command =
        facade.executeTagMerchantCommand
            ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
    val resolvedKind =
        kind ?: resolveCatalogKind(facade, id)
            ?: return DarkTagMerchantCommandOutcome.Rejected(
                TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
            )
    return darkTagMerchantCommandOutcome(command.renameItem(facade.ledgerId, resolvedKind, id, name, expectedRevision))
}

internal fun setCatalogItemActiveInLease(
    facade: P503LedgerFacade,
    id: String,
    active: Boolean,
    expectedRevision: Long,
    kind: CatalogItemKind?,
): DarkTagMerchantCommandOutcome {
    val command =
        facade.executeTagMerchantCommand
            ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
    val resolvedKind =
        kind ?: resolveCatalogKind(facade, id)
            ?: return DarkTagMerchantCommandOutcome.Rejected(
                TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
            )
    return darkTagMerchantCommandOutcome(
        command.setItemActive(facade.ledgerId, resolvedKind, id, active, expectedRevision),
    )
}

internal fun deleteCatalogItemInLease(
    facade: P503LedgerFacade,
    id: String,
    expectedRevision: Long,
    kind: CatalogItemKind?,
): DarkTagMerchantCommandOutcome {
    val command =
        facade.executeTagMerchantCommand
            ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
    val resolvedKind =
        kind ?: resolveCatalogKind(facade, id)
            ?: return DarkTagMerchantCommandOutcome.Rejected(
                TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
            )
    return darkTagMerchantCommandOutcome(command.deleteItem(facade.ledgerId, resolvedKind, id, expectedRevision))
}

internal fun loadCatalogInLease(facade: P503LedgerFacade): DarkTagMerchantCatalogResult {
    val reader = facade.tagMerchantCatalogReader?.invoke()
    val authority =
        if (reader != null) {
            reader.load(facade.ledgerId)
                ?: return DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
        } else {
            null
        }
    val counterparties = facade.counterpartyCommands?.list(facade.ledgerId).orEmpty()
    val tags =
        authority
            ?.tags
            .orEmpty()
            .filter { it.kind == CatalogItemKind.TAG }
            .map { DarkTagMerchantItem(it.kind, it.id, it.name, it.active, it.tombstoned, it.revision) }
    val merchants =
        authority
            ?.merchants
            .orEmpty()
            .filter { it.kind == CatalogItemKind.MERCHANT }
            .map { DarkTagMerchantItem(it.kind, it.id, it.name, it.active, it.tombstoned, it.revision) }
    return DarkTagMerchantCatalogResult.Loaded(
        DarkTagMerchantCatalog(
            tags = tags,
            merchants = merchants,
            counterparties = counterparties.map(::darkCounterpartyItem),
            catalogItemVersion = authority?.catalogItemVersion ?: 0L,
        ),
    )
}

private fun resolveCatalogKind(
    facade: P503LedgerFacade,
    id: String,
): CatalogItemKind? {
    val authority = facade.tagMerchantCatalogReader?.invoke()?.load(facade.ledgerId) ?: return null
    return when {
        authority.tags.any { it.id == id } -> CatalogItemKind.TAG
        authority.merchants.any { it.id == id } -> CatalogItemKind.MERCHANT
        else -> null
    }
}
