package com.unifiedledger.application

import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class TransferFlowDynamicAccountResolverTest {
    private val ledgerId = LedgerId("ledger")
    private val defaultAccount = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)
    private val bankAccount = AccountId("asset-bank")
    private val alipayAccount = AccountId("asset-alipay")
    private val wechatAccount = AccountId("asset-wechat")

    @Test
    fun dynamicFactoryResolvesNonDefaultAccountsForBothDirections() {
        val catalog = fixtureCatalog()
        val factory = TransferFlowFormalFactory.dynamic(catalog)

        val nonDefaultAccounts = listOf(bankAccount, alipayAccount, wechatAccount)
        nonDefaultAccounts.forEachIndexed { index, observed ->
            val other = nonDefaultAccounts[(index + 1) % nonDefaultAccounts.size]
            val outInput = transferInput(observed, other, direction = "out")
            assertEquals(observed, resolveObservedTransferAccountId(outInput, catalog))
            val outCommit =
                assertIs<DomainResult.Success<ImportFormalCommit>>(
                    factory.create(outInput, ids("dynamic-out-$index")),
                ).value
            val outPostings =
                outCommit.transaction.postingSets
                    .single()
                    .postings
            assertEquals(listOf(observed, other), outPostings.map { it.accountId })
            assertEquals(listOf(-1000L, 1000L), outPostings.map { it.amount.minorUnits })

            val inInput = transferInput(other, observed, direction = "in")
            assertEquals(observed, resolveObservedTransferAccountId(inInput, catalog))
            val inCommit =
                assertIs<DomainResult.Success<ImportFormalCommit>>(
                    factory.create(inInput, ids("dynamic-in-$index")),
                ).value
            val inPostings =
                inCommit.transaction.postingSets
                    .single()
                    .postings
            assertEquals(listOf(other, observed), inPostings.map { it.accountId })
            assertEquals(listOf(-1000L, 1000L), inPostings.map { it.amount.minorUnits })
        }
    }

    @Test
    fun wrongDirectionAgainstExplicitlyResolvedAccountFailsClosed() {
        val catalog = fixtureCatalog()
        // Explicit resolver pins the non-default bank account as the observed account.
        val factory = TransferFlowFormalFactory(catalog) { bankAccount }

        // Direction "out" requires the observed account on the FROM leg, but bank is the TO leg.
        val outWrong =
            assertIs<DomainResult.Failure>(
                factory.create(
                    transferInput(defaultAccount, bankAccount, direction = "out"),
                    ids("explicit-out-wrong"),
                ),
            )
        assertEquals(DomainViolation.InvalidOrdinaryIncome, outWrong.violation)

        // Direction "in" requires the observed account on the TO leg, but bank is the FROM leg.
        val inWrong =
            assertIs<DomainResult.Failure>(
                factory.create(
                    transferInput(bankAccount, defaultAccount, direction = "in"),
                    ids("explicit-in-wrong"),
                ),
            )
        assertEquals(DomainViolation.InvalidOrdinaryIncome, inWrong.violation)

        // The matching directions still succeed on the same resolved account.
        assertIs<DomainResult.Success<ImportFormalCommit>>(
            factory.create(
                transferInput(bankAccount, defaultAccount, direction = "out"),
                ids("explicit-out-ok"),
            ),
        )
        assertIs<DomainResult.Success<ImportFormalCommit>>(
            factory.create(
                transferInput(defaultAccount, bankAccount, direction = "in"),
                ids("explicit-in-ok"),
            ),
        )
    }

    @Test
    fun unresolvedOrAmbiguousObservedAccountFailsClosedWithZeroWrite() {
        val catalog = fixtureCatalog()
        val factory = TransferFlowFormalFactory.dynamic(catalog)

        fun assertRejected(
            label: String,
            input: ImportCandidateFormalizationInput,
        ) {
            assertNull(resolveObservedTransferAccountId(input, catalog), "resolver must return null for $label")
            val result = factory.create(input, ids(label))
            assertEquals(
                DomainViolation.InvalidOrdinaryIncome,
                assertIs<DomainResult.Failure>(result).violation,
                "direction gate must reject $label with zero write",
            )
        }

        // Unknown direction token cannot identify the observed leg.
        assertRejected(
            "unknown-direction",
            ImportCandidateFormalizationInput(
                ledgerId,
                resolved(direction = "/"),
                ImportConfirmDecisionFields.TransferFlow(bankAccount, defaultAccount),
            ),
        )

        // Observed TO leg (direction "in") is missing from the catalog.
        assertRejected(
            "missing-observed-account",
            transferInput(bankAccount, AccountId("asset-missing"), direction = "in"),
        )

        // Observed FROM leg (direction "out") is a non-asset liability account.
        assertRejected(
            "non-asset-observed-leg",
            ImportCandidateFormalizationInput(
                ledgerId,
                resolved(direction = "out"),
                ImportConfirmDecisionFields.TransferFlow(AccountId("liability-card"), defaultAccount),
            ),
        )

        // Observed FROM leg (direction "out") is a non-real asset account.
        assertRejected(
            "non-real-observed-leg",
            transferInput(AccountId("asset-nonreal"), defaultAccount, direction = "out"),
        )

        // Identical FROM/TO legs cannot resolve an observed account unambiguously.
        assertRejected(
            "identical-legs",
            transferInput(defaultAccount, defaultAccount, direction = "out"),
        )

        // Non-transfer decision fields carry no observed transfer account.
        assertRejected(
            "non-transfer-fields",
            ImportCandidateFormalizationInput(
                ledgerId,
                resolved(direction = "out"),
                ImportConfirmDecisionFields.OrdinaryFlow(CategoryId("category-food"), defaultAccount),
            ),
        )
    }

    @Test
    fun explicitResolverReturningNullFailsClosedWithoutFallingBackToDefault() {
        val catalog = fixtureCatalog()
        val factory = TransferFlowFormalFactory(catalog) { null }
        val result =
            factory.create(
                // Even though the default account is present and on the right leg, the resolver
                // returning null must reject; the factory never falls back to a default.
                transferInput(defaultAccount, bankAccount, direction = "out"),
                ids("null-resolver"),
            )
        assertEquals(
            DomainViolation.InvalidOrdinaryIncome,
            assertIs<DomainResult.Failure>(result).violation,
        )
    }

    @Test
    fun legacyTwoArgumentConstructorPreservesFixedObservedBehavior() {
        val catalog = fixtureCatalog()
        // Legacy fixed-observed constructor still observes exactly the supplied account.
        val factory = TransferFlowFormalFactory(catalog, bankAccount)

        val outOk =
            assertIs<DomainResult.Success<ImportFormalCommit>>(
                factory.create(
                    transferInput(bankAccount, alipayAccount, direction = "out"),
                    ids("legacy-out-ok"),
                ),
            ).value
        assertEquals(
            listOf(bankAccount, alipayAccount),
            outOk.transaction.postingSets
                .single()
                .postings
                .map { it.accountId },
        )

        val inOk =
            assertIs<DomainResult.Success<ImportFormalCommit>>(
                factory.create(
                    transferInput(alipayAccount, bankAccount, direction = "in"),
                    ids("legacy-in-ok"),
                ),
            ).value
        assertEquals(
            listOf(alipayAccount, bankAccount),
            inOk.transaction.postingSets
                .single()
                .postings
                .map { it.accountId },
        )

        // Fixed observed account rejects the mirrored legs (exact pre-refactor behavior).
        assertEquals(
            DomainViolation.InvalidOrdinaryIncome,
            assertIs<DomainResult.Failure>(
                factory.create(
                    transferInput(alipayAccount, bankAccount, direction = "out"),
                    ids("legacy-out-wrong"),
                ),
            ).violation,
        )
        assertEquals(
            DomainViolation.InvalidOrdinaryIncome,
            assertIs<DomainResult.Failure>(
                factory.create(
                    transferInput(alipayAccount, bankAccount, direction = "/"),
                    ids("legacy-unknown-direction"),
                ),
            ).violation,
        )
    }

    private fun transferInput(
        from: AccountId,
        to: AccountId,
        direction: String,
    ): ImportCandidateFormalizationInput =
        ImportCandidateFormalizationInput(
            ledgerId,
            resolved(direction),
            ImportConfirmDecisionFields.TransferFlow(from, to),
        )

    private fun resolved(direction: String): ImportResolvedSourceFacts =
        ImportResolvedSourceFacts(
            amountMinor = 1000L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-08-23T10:00:00+08:00",
            directionToken = direction,
            statusToken = "SUCCESS",
        )

    private fun ids(prefix: String): ImportCommitIds =
        ImportCommitIds(
            confirmationId = ImportConfirmationId("confirmation-$prefix"),
            statusHistoryId = ImportStatusHistoryId("status-$prefix"),
            formalIds =
                ImportFormalIds(
                    transactionId = TransactionId("transaction-$prefix"),
                    versionId = TransactionVersionId("version-$prefix"),
                    postingSetId = PostingSetId("set-$prefix"),
                    postingIds = listOf(PostingId("posting-$prefix-0"), PostingId("posting-$prefix-1")),
                ),
        )

    private fun fixtureCatalog(): LedgerCatalog =
        assertIs<DomainResult.Success<LedgerCatalog>>(
            LedgerCatalog.create(
                accounts =
                    listOf(
                        Account(defaultAccount, ledgerId, AccountKind.ASSET, CurrencyUnit("CNY", 2), true, true),
                        Account(bankAccount, ledgerId, AccountKind.ASSET, CurrencyUnit("CNY", 2), true, true),
                        Account(alipayAccount, ledgerId, AccountKind.ASSET, CurrencyUnit("CNY", 2), true, true),
                        Account(wechatAccount, ledgerId, AccountKind.ASSET, CurrencyUnit("CNY", 2), true, true),
                        Account(AccountId("liability-card"), ledgerId, AccountKind.LIABILITY, CurrencyUnit("CNY", 2), true, true),
                        Account(AccountId("asset-nonreal"), ledgerId, AccountKind.ASSET, CurrencyUnit("CNY", 2), true, false),
                        Account(AccountId("expense"), ledgerId, AccountKind.EXPENSE, CurrencyUnit("CNY", 2), false, false),
                    ),
                categories =
                    listOf(
                        Category(CategoryId("parent-expense"), ledgerId, null, null, true, CategoryKind.EXPENSE),
                        Category(CategoryId("category-food"), ledgerId, CategoryId("parent-expense"), AccountId("expense"), true, CategoryKind.EXPENSE),
                    ),
            ),
        ).value
}
