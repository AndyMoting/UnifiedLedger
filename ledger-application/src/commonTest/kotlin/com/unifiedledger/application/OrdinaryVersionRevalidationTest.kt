package com.unifiedledger.application

import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.isP705RestoreSupportedKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/**
 * Unit evidence of the P7-05 restore revalidation (spec sections 3.3/8.2; D-156 DP-9; the
 * transfer-aware branch is D-228 slice 3; D-372 batch 5 adds the restore shape rows): the
 * `ACCOUNT_TRANSFER` branch admits what the creation factories would admit at the same catalog
 * state (two-leg without a category, three-leg with an active leaf expense category,
 * rename-but-active endpoints), rejects deactivated/inadmissible references with the frozen
 * catalog code while keeping the transaction voided, and fail-closes on a stored shape no factory
 * could have produced.
 *
 * The restore matrix is wider than the correction matrix: an `EXPENSE` also admits an owned real
 * `LIABILITY` leg (the mixed and pure-credit import shapes), `CREDIT_REPAYMENT` is checked by
 * the account baseline alone (it has no category leg), and `REFUND_RECEIPT` (D-372 batch 5) by the reverse
 * evidence plus its inherited category. `INCOME` keeps the first slice's asset-only rule, and
 * `LEND`/`STORED_VALUE_SPEND` stay typed kind rejections. The baseline (in-ledger, active, same
 * currency) is shared by every supported kind. Values are synthetic.
 */
class OrdinaryVersionRevalidationTest {
    private val ledgerId = LedgerId("ledger-revalidation")
    private val otherLedgerId = LedgerId("ledger-revalidation-other")
    private val cny = CurrencyUnit("CNY", 2)

    private val bankA = AccountId("asset-bank-a")
    private val bankB = AccountId("asset-bank-b")
    private val otherLedgerBank = AccountId("asset-other-ledger")
    private val liabilityAccount = AccountId("asset-liability")
    private val expensePosting = AccountId("expense-fee-posting")
    private val incomePosting = AccountId("income-salary-posting")
    private val feeParent = CategoryId("category-fee-parent")
    private val feeLeaf = CategoryId("category-fee-leaf")
    private val salaryParent = CategoryId("category-salary-parent")
    private val salaryLeaf = CategoryId("category-salary-leaf")

    private fun catalog(
        accounts: List<Account> = defaultAccounts(),
        categories: List<Category> = defaultCategories(),
    ): LedgerCatalog =
        assertIs<DomainResult.Success<LedgerCatalog>>(
            LedgerCatalog.create(accounts = accounts, categories = categories),
        ).value

    private fun defaultAccounts(): List<Account> =
        listOf(
            Account(bankA, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
            Account(bankB, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
            Account(otherLedgerBank, otherLedgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
            Account(liabilityAccount, ledgerId, AccountKind.LIABILITY, cny, ownedByUser = true, realAccount = true),
            Account(expensePosting, ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
            Account(incomePosting, ledgerId, AccountKind.INCOME, cny, ownedByUser = false, realAccount = false),
        )

    private fun defaultCategories(): List<Category> =
        listOf(
            Category(feeParent, ledgerId, null, null, active = true),
            Category(feeLeaf, ledgerId, feeParent, expensePosting, active = true),
            Category(salaryParent, ledgerId, null, null, active = true, kind = CategoryKind.INCOME),
            Category(salaryLeaf, ledgerId, salaryParent, incomePosting, active = true, kind = CategoryKind.INCOME),
        )

    private fun posting(
        id: String,
        accountId: AccountId,
        minorUnits: Long,
    ): Posting = Posting(PostingId(id), accountId, Money.ofMinor(minorUnits, cny))

    /** The stored three-leg shape a `fee > 0` transfer's version carries (frozen leg order). */
    private fun threeLegTransferPostings(
        source: AccountId = bankA,
        destination: AccountId = bankB,
        creditMinor: Long = 10_000L,
        feeMinor: Long = 200L,
        feeAccount: AccountId = expensePosting,
    ): List<Posting> =
        listOf(
            posting("p-out", source, -(creditMinor + feeMinor)),
            posting("p-in", destination, creditMinor),
            posting("p-fee", feeAccount, feeMinor),
        )

    /** The stored two-leg shape a `fee == 0` transfer's version carries. */
    private fun twoLegTransferPostings(
        source: AccountId = bankA,
        destination: AccountId = bankB,
        creditMinor: Long = 10_000L,
    ): List<Posting> =
        listOf(
            posting("p-out", source, -creditMinor),
            posting("p-in", destination, creditMinor),
        )

    private fun revalidate(
        kind: TransactionKind,
        postings: List<Posting>,
        catalog: LedgerCatalog = catalog(),
    ): P705FailureCode? =
        revalidateRestoreVersionReferences(
            catalog = catalog,
            ledgerId = ledgerId,
            kind = kind,
            postings = postings,
        )

    // ----------------------------------------------------------- transfer branch

    @Test
    fun twoLegTransferWithoutACategoryIsAdmissible() {
        assertEquals(null, revalidate(TransactionKind.ACCOUNT_TRANSFER, twoLegTransferPostings()))
    }

    @Test
    fun threeLegTransferWithAnActiveLeafFeeCategoryIsAdmissible() {
        assertEquals(null, revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings()))
    }

    @Test
    fun renamedButActiveEndpointsAndFeeCategoryStayAdmissible() {
        val renamed =
            catalog(
                accounts =
                    defaultAccounts().map {
                        when (it.id) {
                            bankA -> it.copy(name = "银行A（新名）")
                            else -> it
                        }
                    },
                categories =
                    defaultCategories().map {
                        when (it.id) {
                            feeLeaf -> it.copy(name = "手续费-新名")
                            else -> it
                        }
                    },
            )
        assertEquals(null, revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(), renamed))
    }

    @Test
    fun aDeactivatedEndpointIsACatalogRejection() {
        val deactivated =
            catalog(accounts = defaultAccounts().map { if (it.id == bankB) it.copy(active = false) else it })
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(), deactivated),
        )
    }

    @Test
    fun aDeactivatedFeeCategoryIsACatalogRejection() {
        val deactivated =
            catalog(categories = defaultCategories().map { if (it.id == feeLeaf) it.copy(active = false) else it })
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(), deactivated),
        )
    }

    @Test
    fun aCrossLedgerEndpointIsACatalogRejection() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(source = otherLedgerBank)),
        )
    }

    @Test
    fun aNonAssetRealEndpointIsACatalogRejection() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(source = liabilityAccount)),
        )
    }

    @Test
    fun aFeeLegWithoutAResolvableCategoryIsACatalogRejection() {
        // The fee posting account exists, but no category maps to it anymore: the reference the
        // stored version relies on is gone from the catalog.
        val withoutFeeCategory = catalog(categories = defaultCategories().filter { it.id != feeLeaf })
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(TransactionKind.ACCOUNT_TRANSFER, threeLegTransferPostings(), withoutFeeCategory),
        )
    }

    @Test
    fun aStoredShapeNoFactoryCouldProduceIsTheConstraintBackstop() {
        // Three real-account legs: no fee leg to identify, not a factory shape.
        assertEquals(
            P705FailureCode.P705_CONSTRAINT_VIOLATION,
            revalidate(
                TransactionKind.ACCOUNT_TRANSFER,
                listOf(
                    posting("p-out", bankA, -10_200L),
                    posting("p-in", bankB, 10_000L),
                    posting("p-extra", liabilityAccount, 200L),
                ),
            ),
        )
        // Two principals with the same sign: no negative source leg to map.
        assertEquals(
            P705FailureCode.P705_CONSTRAINT_VIOLATION,
            revalidate(
                TransactionKind.ACCOUNT_TRANSFER,
                listOf(posting("p-out", bankA, 10_000L), posting("p-in", bankB, 10_000L)),
            ),
        )
    }

    @Test
    fun anUnbalancedStoredTransferShapeIsAFieldRejection() {
        // |PRINCIPAL_OUT| != destinationCredit + fee: the reverse-derived command fails the
        // factories' balance rule, pinning that the command mapping really feeds the planner.
        assertEquals(
            P705FailureCode.P705_FIELD_NOT_SUPPORTED,
            revalidate(
                TransactionKind.ACCOUNT_TRANSFER,
                listOf(
                    posting("p-out", bankA, -10_000L),
                    posting("p-in", bankB, 10_000L),
                    posting("p-fee", expensePosting, 200L),
                ),
            ),
        )
    }

    @Test
    fun aSameEndpointTwoLegShapeIsACatalogRejection() {
        // Both principal legs on one account: the reverse-derived command has
        // source == destination, which the creation factories' distinct-accounts rule
        // rejects - the catalog-reference code, not the constraint backstop.
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(
                TransactionKind.ACCOUNT_TRANSFER,
                listOf(posting("p-out", bankA, -10_000L), posting("p-in", bankA, 10_000L)),
            ),
        )
    }

    // ---------------------------------------------------------- ordinary branch

    @Test
    fun ordinaryExpenseAndIncomeRowsStayAdmissible() {
        assertEquals(
            null,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", bankA, -10_000L)),
            ),
        )
        assertEquals(
            null,
            revalidate(
                TransactionKind.INCOME,
                listOf(posting("p-fund", bankA, 10_000L), posting("p-cat", incomePosting, -10_000L)),
            ),
        )
    }

    @Test
    fun ordinaryRowsKeepTheFirstSliceRejectionCodes() {
        val catalogCode = P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
        // A posting account missing from the catalog.
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", AccountId("asset-ghost"), -10_000L)),
            ),
        )
        // A deactivated funding account.
        val deactivatedFund =
            catalog(accounts = defaultAccounts().map { if (it.id == bankA) it.copy(active = false) else it })
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", bankA, -10_000L)),
                deactivatedFund,
            ),
        )
        // No posting account carries a category of this ledger (the shape that used to reject
        // transfers before the transfer-aware branch existed).
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-out", bankA, -10_000L), posting("p-in", bankB, 10_000L)),
            ),
        )
        // A category of the wrong kind for the transaction.
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", incomePosting, 10_000L), posting("p-fund", bankA, -10_000L)),
            ),
        )
        // A parent-less (non-leaf) category.
        val leafless =
            catalog(
                categories =
                    defaultCategories().map { if (it.id == feeLeaf) it.copy(parentId = null, postingAccountId = expensePosting) else it },
            )
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", bankA, -10_000L)),
                leafless,
            ),
        )
        // A deactivated category.
        val deactivatedCategory =
            catalog(categories = defaultCategories().map { if (it.id == feeLeaf) it.copy(active = false) else it })
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", bankA, -10_000L)),
                deactivatedCategory,
            ),
        )
        // A funding leg that is an asset the user does not own (the `ownedByUser` conjunct of the
        // non-category-leg rule; a `LIABILITY` leg is no longer a rejection for an expense, see
        // `expenseAdmitsAMixedOrPureCreditLiabilityLeg`).
        val unownedAsset =
            Account(
                AccountId("asset-unowned"),
                ledgerId,
                AccountKind.ASSET,
                cny,
                ownedByUser = false,
                realAccount = true,
            )
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-fund", unownedAsset.id, -10_000L)),
                catalog(accounts = defaultAccounts() + unownedAsset),
            ),
        )
    }

    @Test
    fun expenseAdmitsAMixedOrPureCreditLiabilityLeg() {
        // The mixed import shape: category leg plus an asset leg plus a borrowed credit leg.
        assertEquals(
            null,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(
                    posting("p-cat", expensePosting, 10_000L),
                    posting("p-asset", bankA, -6_000L),
                    posting("p-credit", liabilityAccount, -4_000L),
                ),
            ),
        )
        // The pure-credit import shape: category leg plus the borrowed credit leg only.
        assertEquals(
            null,
            revalidate(
                TransactionKind.EXPENSE,
                listOf(posting("p-cat", expensePosting, 10_000L), posting("p-credit", liabilityAccount, -10_000L)),
            ),
        )
    }

    @Test
    fun incomeStillRejectsALiabilityLeg() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidate(
                TransactionKind.INCOME,
                listOf(posting("p-fund", liabilityAccount, 10_000L), posting("p-cat", incomePosting, -10_000L)),
            ),
        )
    }

    @Test
    fun creditRepaymentAdmitsItsTwoLegShape() {
        assertEquals(
            null,
            revalidate(
                TransactionKind.CREDIT_REPAYMENT,
                listOf(posting("p-out", bankA, -10_000L), posting("p-credit", liabilityAccount, 10_000L)),
            ),
        )
    }

    @Test
    fun creditRepaymentStillChecksTheAccountBaseline() {
        val catalogCode = P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE
        val legs = listOf(posting("p-out", bankA, -10_000L), posting("p-credit", liabilityAccount, 10_000L))
        // A deactivated leg.
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.CREDIT_REPAYMENT,
                legs,
                catalog(accounts = defaultAccounts().map { if (it.id == liabilityAccount) it.copy(active = false) else it }),
            ),
        )
        // A cross-ledger leg.
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.CREDIT_REPAYMENT,
                listOf(posting("p-out", otherLedgerBank, -10_000L), posting("p-credit", liabilityAccount, 10_000L)),
            ),
        )
        // A leg whose account currency differs from the leg's own amount currency.
        val usd = CurrencyUnit("USD", 2)
        val usdLiability =
            Account(AccountId("liability-usd"), ledgerId, AccountKind.LIABILITY, usd, ownedByUser = true, realAccount = true)
        assertEquals(
            catalogCode,
            revalidate(
                TransactionKind.CREDIT_REPAYMENT,
                listOf(posting("p-out", bankA, -10_000L), posting("p-credit", usdLiability.id, 10_000L)),
                catalog(accounts = defaultAccounts() + usdLiability),
            ),
        )
    }

    @Test
    fun unsupportedKindsKeepTheKindGateRejection() {
        // The restore matrix stops at REFUND_RECEIPT: later-slice kinds stay typed rejections.
        assertEquals(
            P705FailureCode.P705_KIND_NOT_SUPPORTED,
            revalidate(TransactionKind.LEND, twoLegTransferPostings()),
        )
        assertEquals(
            P705FailureCode.P705_KIND_NOT_SUPPORTED,
            revalidate(TransactionKind.STORED_VALUE_SPEND, twoLegTransferPostings()),
        )
    }

    @Test
    fun theRestoreMatrixAdmitsExactlyTheFiveImportKinds() {
        // D-372 batch 9: whole-session undo refuses a member whose kind can never be restored, so the
        // admitted set is pinned here as the same five kinds the import writers create. Every other
        // kind — LEND/COLLECT included — stays outside the restore gate.
        val importKinds =
            setOf(
                TransactionKind.EXPENSE,
                TransactionKind.INCOME,
                TransactionKind.ACCOUNT_TRANSFER,
                TransactionKind.CREDIT_REPAYMENT,
                TransactionKind.REFUND_RECEIPT,
            )
        assertEquals(
            importKinds,
            TransactionKind.entries.filter { isP705RestoreSupportedKind(it) }.toSet(),
        )
        assertEquals(
            TransactionKind.entries.toSet() - importKinds,
            TransactionKind.entries.filterNot { isP705RestoreSupportedKind(it) }.toSet(),
        )
        assertFalse(isP705RestoreSupportedKind(TransactionKind.LEND))
        assertFalse(isP705RestoreSupportedKind(TransactionKind.COLLECT))
    }

    // ----------------------------------------------------------- refund branch (D-372 batch 5)

    private val originalTransaction = TransactionId("tx-refund-original")

    /** The mirrored refund shape the writers store: one positive arrival and one negative category leg. */
    private fun refundPostings(
        arrival: AccountId = liabilityAccount,
        categoryLeg: AccountId = expensePosting,
        amountMinor: Long = 3_000L,
    ): List<Posting> =
        listOf(
            posting("p-arrival", arrival, amountMinor),
            posting("p-category", categoryLeg, -amountMinor),
        )

    private fun refundEvidence(
        capMinor: Long = 10_000L,
        remainingMinor: Long = 10_000L,
        inheritedCategoryId: CategoryId = feeLeaf,
    ): RefundRestoreEvidenceResult =
        RefundRestoreEvidenceResult.Available(
            originalTransactionId = originalTransaction,
            inheritedCategoryId = inheritedCategoryId,
            structuralCap = Money.ofMinor(capMinor, cny),
            remainingCapacity = Money.ofMinor(remainingMinor, cny),
        )

    private fun revalidateRefund(
        postings: List<Posting>,
        refundRestore: RefundRestoreEvidenceResult?,
        catalog: LedgerCatalog = catalog(),
    ): P705FailureCode? =
        revalidateRestoreVersionReferences(
            catalog = catalog,
            ledgerId = ledgerId,
            kind = TransactionKind.REFUND_RECEIPT,
            postings = postings,
            refundRestore = refundRestore,
        )

    @Test
    fun refundRestoreWithoutEvidenceFailsClosedInsteadOfBeingAdmittedByKind() {
        // D-372 batch 5 opened REFUND_RECEIPT in the restore matrix: the kind gate alone no longer rejects it,
        // so a refund evaluated without its reverse evidence must reject as an inadmissible reference.
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(refundPostings(), refundRestore = null),
        )
    }

    @Test
    fun refundRestoreAdmitsTheMirroredShapeWithinTheRemainingCapacity() {
        assertEquals(null, revalidateRefund(refundPostings(), refundEvidence()))
    }

    @Test
    fun refundRestorePropagatesTheEvidenceRejectionCode() {
        assertEquals(
            P705FailureCode.P705_FIELD_NOT_SUPPORTED,
            revalidateRefund(
                refundPostings(),
                RefundRestoreEvidenceResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
            ),
        )
    }

    @Test
    fun refundRestoreRejectsAnAmountAboveTheRemainingCapacity() {
        // The voided refund is outside the effective total, so capacity answers "what is left" and the
        // judgment has to compare the refund's own amount against it.
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(refundPostings(), refundEvidence(capMinor = 10_000L, remainingMinor = 2_000L)),
        )
    }

    @Test
    fun refundRestoreRejectsANegativeLegThatIsNotTheInheritedCategoryAccount() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(refundPostings(categoryLeg = bankA), refundEvidence()),
        )
    }

    @Test
    fun refundRestoreRejectsALegCurrencyThatDiffersFromTheStructuralCap() {
        val usd = CurrencyUnit("USD", 2)
        val usdExpense = AccountId("expense-usd-posting")
        val usdParent = CategoryId("category-usd-parent")
        val usdLeaf = CategoryId("category-usd-leaf")
        val usdExpenseAccount =
            Account(usdExpense, ledgerId, AccountKind.EXPENSE, usd, ownedByUser = false, realAccount = false)
        // The inherited category names the USD account, so the currency comparison is the only
        // judgment that can reject: a structural cap read in CNY must never equal a USD leg.
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(
                listOf(
                    posting("p-arrival", liabilityAccount, 3_000L),
                    Posting(PostingId("p-category"), usdExpense, Money.ofMinor(-3_000L, usd)),
                ),
                refundEvidence(inheritedCategoryId = usdLeaf),
                catalog(
                    accounts = defaultAccounts() + usdExpenseAccount,
                    categories =
                        defaultCategories() +
                            Category(usdParent, ledgerId, null, null, active = true) +
                            Category(usdLeaf, ledgerId, usdParent, usdExpense, active = true),
                ),
            ),
        )
    }

    @Test
    fun refundRestoreRejectsMoreThanOneNegativeLeg() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(
                listOf(
                    posting("p-arrival", liabilityAccount, 6_000L),
                    posting("p-category", expensePosting, -3_000L),
                    posting("p-mirror", bankA, -3_000L),
                ),
                refundEvidence(),
            ),
        )
    }

    @Test
    fun refundRestoreRejectsAnInheritedCategoryTheCurrentCatalogDeactivated() {
        assertEquals(
            P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
            revalidateRefund(
                refundPostings(),
                refundEvidence(),
                catalog(
                    categories =
                        defaultCategories().map {
                            if (it.id == feeLeaf) it.copy(active = false) else it
                        },
                ),
            ),
        )
    }
}
