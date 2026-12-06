package com.unifiedledger.application

import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.isP705RestoreSupportedKind
import com.unifiedledger.domain.revalidateTransferVersionReferences

/**
 * P7-05 restore revalidation against the current authoritative catalog (spec sections 3.3/8.2,
 * DP-9 as clarified by D-156; the transfer-aware branch is D-228 slice 3; the import restore
 * shapes are D-372 batch 5 C2-2).
 *
 * A restore never blindly re-applies a stale state and never silently substitutes a
 * reference: it re-reads the catalog and either admits the transaction's current version
 * references as they are, or rejects with a typed code while the transaction stays voided.
 * Only an inadmissible reference (missing, cross-ledger, inactive, wrong kind/leaf, or no
 * longer an owned real asset) is a rejection reason — a rename changes display names only and
 * therefore stays admissible (`ACCOUNTING_RULES.md`: stable ids do not change on rename).
 *
 * This is the one restore judgment: the restore use case (`ExecuteRestoreTransaction`) and the
 * recycle-bin read face ([QueryRecycleBin]) both call this function, so the read face never
 * restates the predicate. Its kind gate is the restore matrix
 * [isP705RestoreSupportedKind], which is wider than the correction matrix: it additionally
 * admits `CREDIT_REPAYMENT` (no category leg). `REFUND_RECEIPT` and every other unsupported
 * kind keep the typed kind rejection; refund restore is a later batch.
 *
 * Kind dispatch: every posting account must first resolve in-ledger, active and in the leg's
 * own currency (one shared baseline for all supported kinds); an `ACCOUNT_TRANSFER` version
 * is then admitted by the domain's transfer revalidation (endpoints + fee category + fee
 * posting account through the creation-factory delegation), an `EXPENSE`/`INCOME` version by
 * the category revalidation below, and a `CREDIT_REPAYMENT` version by the baseline alone. The
 * binary category-kind mapping is never reachable for a transfer or a repayment.
 *
 * Returns `null` when the references are admissible; otherwise the frozen rejection code.
 */
fun revalidateRestoreVersionReferences(
    catalog: LedgerCatalog,
    ledgerId: LedgerId,
    kind: TransactionKind,
    postings: List<Posting>,
): P705FailureCode? {
    if (!isP705RestoreSupportedKind(kind)) return P705FailureCode.P705_KIND_NOT_SUPPORTED
    for (posting in postings) {
        val account =
            catalog.accounts.firstOrNull { it.id == posting.accountId }
                ?: return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
        if (account.ledgerId != ledgerId) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
        if (!account.active) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
        if (account.currency != posting.amount.currency) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
    }

    return when (kind) {
        TransactionKind.ACCOUNT_TRANSFER ->
            revalidateTransferVersionReferences(catalog = catalog, ledgerId = ledgerId, postings = postings)
        TransactionKind.EXPENSE, TransactionKind.INCOME ->
            revalidateOrdinaryCategoryReferences(catalog = catalog, ledgerId = ledgerId, kind = kind, postings = postings)
        // A repayment carries no category leg: the account baseline above is its whole recheck.
        TransactionKind.CREDIT_REPAYMENT -> null
        // Unreachable behind the restore matrix gate; spelled out so a future matrix row cannot
        // silently fall through to an admission (fail closed).
        else -> P705FailureCode.P705_KIND_NOT_SUPPORTED
    }
}

/**
 * The first slice's `EXPENSE`/`INCOME` category revalidation, moved verbatim behind the kind
 * dispatch: same judgments in the same order with the same rejection codes (an ordinary row
 * must carry exactly one active leaf category of the transaction's own kind on a posting
 * account). Every other leg must be an owned real asset; an `EXPENSE` additionally admits an
 * owned real `LIABILITY` leg (the mixed and pure-credit import shapes), while an `INCOME` keeps
 * the asset-only rule (a payment leg of an income is an asset receipt, never a credit).
 */
private fun revalidateOrdinaryCategoryReferences(
    catalog: LedgerCatalog,
    ledgerId: LedgerId,
    kind: TransactionKind,
    postings: List<Posting>,
): P705FailureCode? {
    val postingAccountIds = postings.map { it.accountId }.toSet()
    val category =
        catalog.categories.firstOrNull { it.ledgerId == ledgerId && it.postingAccountId in postingAccountIds }
            ?: return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
    val expectedCategoryKind =
        if (kind == TransactionKind.EXPENSE) CategoryKind.EXPENSE else CategoryKind.INCOME
    if (category.kind != expectedCategoryKind) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
    if (category.parentId == null) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
    if (!category.active) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE

    val categoryAccountId = category.postingAccountId
    for (posting in postings) {
        if (posting.accountId == categoryAccountId) continue
        val account = checkNotNull(catalog.accounts.firstOrNull { it.id == posting.accountId })
        val admissibleRealLeg =
            account.ownedByUser &&
                account.realAccount &&
                (account.kind == AccountKind.ASSET || (kind == TransactionKind.EXPENSE && account.kind == AccountKind.LIABILITY))
        if (!admissibleRealLeg) return P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
    }
    return null
}
