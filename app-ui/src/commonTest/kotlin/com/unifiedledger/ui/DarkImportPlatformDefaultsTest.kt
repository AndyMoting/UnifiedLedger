package com.unifiedledger.ui

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.darkApplyPlatformImportFallbacks
import com.unifiedledger.ui.shell.darkSameMinuteSameAmountTransferCandidateIds
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportPlatformDefaultsTest : DarkImportTestSupport() {
    @Test
    fun wechatUnlinkedIncomePrefersWechatBalanceAndFallsBackToPreferredDefault() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val accountsWithWechat =
            listOf(
                DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
            )
        val accountsWithoutWechat =
            listOf(
                DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
            )
        val expenseCategories = listOf(DarkImportCategoryOption(otherLeafId, "其他支出"))
        val incomeCategories = listOf(DarkImportCategoryOption(salaryLeafId, "工资"))
        val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
        val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")

        val withPreferred =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow, expenseRow),
                drafts = emptyMap(),
                accounts = accountsWithWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId, otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = bankId,
            )
        assertEquals(bankId, withPreferred.getValue(incomeRow.candidateId).fundingAccountId)
        assertEquals(bankId, withPreferred.getValue(expenseRow.candidateId).fundingAccountId)

        val withoutPreferred =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow),
                drafts = emptyMap(),
                accounts = accountsWithWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = null,
            )
        assertEquals(wechatBalanceId, withoutPreferred.getValue(incomeRow.candidateId).fundingAccountId)

        val withoutWechat =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow),
                drafts = emptyMap(),
                accounts = accountsWithoutWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = bankId,
            )
        assertEquals(bankId, withoutWechat.getValue(incomeRow.candidateId).fundingAccountId)
    }

    @Test
    fun gatewayWechatPrefillsUnlinkedIncomeToWechatBalanceButNotOrdinaryExpense() =
        runBlocking {
            val world = newWorld()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow, expenseRow)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val withPreferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            val preferredItems = withPreferred.session.items.associateBy { it.candidateId.value }
            assertEquals(bankId, preferredItems.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
            assertEquals(bankId, preferredItems.getValue("cand-wechat-out").defaultDecision.fundingAccountId)

            val withoutPreferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", null),
                )
            val defaultItems = withoutPreferred.session.items.associateBy { it.candidateId.value }
            assertEquals(wechatBalanceId, defaultItems.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
        }

    @Test
    fun gatewayWechatKeepsExplicitPaymentMethodAndSkipsNonWechatFormats() =
        runBlocking {
            val world = newWorld()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val linkedIncome = row("cand-linked-in", direction = "in", counterparty = "红包收入", accountLinkKey = "wechat")
            world.readPort.rows = listOf(linkedIncome)
            world.accountLinkRead.mappings = mapOf("wechat" to cashId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val linkedLoaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertEquals(
                cashId,
                linkedLoaded.session.items
                    .single { it.candidateId.value == "cand-linked-in" }
                    .defaultDecision
                    .fundingAccountId,
            )

            val alipayIncome =
                row(
                    "cand-alipay-in",
                    direction = "in",
                    counterparty = "红包收入",
                    accountLinkKey = "/",
                    sessionFormatId = "alipay-csv",
                )
            world.readPort.rows = listOf(alipayIncome)
            world.accountLinkRead.mappings = emptyMap()
            val alipayLoaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "alipay-csv", bankId),
                )
            assertEquals(
                bankId,
                alipayLoaded.session.items
                    .single { it.candidateId.value == "cand-alipay-in" }
                    .defaultDecision
                    .fundingAccountId,
            )
        }

    @Test
    fun gatewayWechatFallsBackToSelectedDefaultWhenWechatBalanceInactive() =
        runBlocking {
            val world = newWorld()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = false)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )

            assertEquals(
                bankId,
                loaded.session.items
                    .single()
                    .defaultDecision.fundingAccountId,
            )
            assertTrue(loaded.session.accounts.any { it.accountId == wechatBalanceId && !it.active })
        }

    @Test
    fun wechatQianbaoTransferPrefillsQianbaoAndExplicitlyLinkedLegs() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-qianbao")
        val accounts =
            listOf(
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
                DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
            )
        val expenseCategories = listOf(DarkImportCategoryOption(otherLeafId, "其他支出"))
        val outUnlinked =
            row(
                "cand-qb-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            )
        val inUnlinked =
            row(
                "cand-qb-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "/",
            )
        val outLinked =
            row(
                "cand-qb-bank-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val inPaymentText =
            row(
                "cand-qb-payment-in",
                candidateKind = "transfer_flow",
                direction = "in",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(paymentMethodText = "零钱通", accountLinkKey = "/"))

        val drafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outUnlinked, inUnlinked, outLinked, inPaymentText),
                drafts = emptyMap(),
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId),
            )

        val outDecision = drafts.getValue(outUnlinked.candidateId)
        assertNull(outDecision.fromAccountId)
        assertEquals(qianbaoId, outDecision.toAccountId)
        val inDecision = drafts.getValue(inUnlinked.candidateId)
        assertEquals(qianbaoId, inDecision.fromAccountId)
        assertNull(inDecision.toAccountId)
        val outLinkedDecision = drafts.getValue(outLinked.candidateId)
        assertEquals(bankId, outLinkedDecision.fromAccountId)
        assertEquals(qianbaoId, outLinkedDecision.toAccountId)
        val inPaymentDecision = drafts.getValue(inPaymentText.candidateId)
        assertEquals(qianbaoId, inPaymentDecision.fromAccountId)
        assertNull(inPaymentDecision.toAccountId)
    }

    @Test
    fun wechatQianbaoUnlinkedBankTransferDoesNotFallBackToWechatBalance() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-qianbao")
        val accounts =
            listOf(
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
                DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
            )
        val bankFundedOut =
            row(
                "cand-qb-bank-unlinked-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(itemText = "零钱通", paymentMethodText = "/", accountLinkKey = "/"))
        val bankFundedIn =
            row(
                "cand-qb-bank-unlinked-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(itemText = "零钱通", paymentMethodText = "/", accountLinkKey = "/"))

        val drafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(bankFundedOut, bankFundedIn),
                drafts = emptyMap(),
                accounts = accounts,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
            )

        val outDecision = drafts.getValue(bankFundedOut.candidateId)
        assertNull(outDecision.fromAccountId, "an unlinked 零钱通 row must not be silently funded from 微信零钱")
        assertEquals(qianbaoId, outDecision.toAccountId)
        val inDecision = drafts.getValue(bankFundedIn.candidateId)
        assertEquals(qianbaoId, inDecision.fromAccountId)
        assertNull(inDecision.toAccountId, "an unlinked 零钱通 outflow must not be silently landed in 微信零钱")
    }

    @Test
    fun wechatQianbaoTransferAllowsPartialPrefillAndMappedQianbaoAccount() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-mapped-qianbao")
        val accountsWithoutQianbao =
            listOf(
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
            )
        val accountsWithMappedQianbao =
            accountsWithoutQianbao +
                DarkImportAccountOption(qianbaoId, "示例理财", AccountKind.ASSET, active = true)
        val outLinked =
            row(
                "cand-qb-bank-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val inLinked =
            row(
                "cand-qb-bank-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val outUnlinked =
            row(
                "cand-qb-mapped-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            )

        val mappedDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outLinked, inLinked, outUnlinked),
                drafts = emptyMap(),
                accounts = accountsWithMappedQianbao,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId, "零钱通" to qianbaoId),
            )
        val outLinkedDecision = mappedDrafts.getValue(outLinked.candidateId)
        assertEquals(bankId, outLinkedDecision.fromAccountId)
        assertEquals(qianbaoId, outLinkedDecision.toAccountId)
        val inLinkedDecision = mappedDrafts.getValue(inLinked.candidateId)
        assertEquals(qianbaoId, inLinkedDecision.fromAccountId)
        assertEquals(bankId, inLinkedDecision.toAccountId)
        val mappedOutDecision = mappedDrafts.getValue(outUnlinked.candidateId)
        assertNull(mappedOutDecision.fromAccountId)
        assertEquals(qianbaoId, mappedOutDecision.toAccountId)

        val partialDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outLinked, inLinked),
                drafts = emptyMap(),
                accounts = accountsWithoutQianbao,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId),
            )
        val partialOut = partialDrafts.getValue(outLinked.candidateId)
        assertEquals(bankId, partialOut.fromAccountId)
        assertNull(partialOut.toAccountId)
        val partialIn = partialDrafts.getValue(inLinked.candidateId)
        assertNull(partialIn.fromAccountId)
        assertEquals(bankId, partialIn.toAccountId)

        val sameLegGuardDraft =
            ImportDecisionDraft(
                fromAccountId = qianbaoId,
                toAccountId = null,
            )
        val guardedDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outUnlinked),
                drafts = mapOf(outUnlinked.candidateId to sameLegGuardDraft),
                accounts = accountsWithoutQianbao + DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("零钱通" to qianbaoId),
            )
        val guardedDecision = guardedDrafts.getValue(outUnlinked.candidateId)
        assertEquals(qianbaoId, guardedDecision.fromAccountId)
        assertNull(guardedDecision.toAccountId)
    }

    @Test
    fun sameMinuteSameAmountTransferCandidateIdsGroupsMatchingTransferRowsOnly() {
        val base = row("cand-t1", candidateKind = "transfer_flow", amountMinor = 5_000L)
        val first = base.copy(occurredAt = "2026-12-16T10:00:10+08:00")
        val second =
            base.copy(
                candidateId = ImportCandidateId("cand-t2"),
                occurredAt = "2026-12-16T02:00:49Z",
                contentHash = "sha256:cand-t2",
            )
        val nextMinute =
            base.copy(
                candidateId = ImportCandidateId("cand-t3"),
                occurredAt = "2026-12-16T02:01:00Z",
                contentHash = "sha256:cand-t3",
            )
        val otherAmount =
            base.copy(
                candidateId = ImportCandidateId("cand-t4"),
                amountMinor = 5_001L,
                contentHash = "sha256:cand-t4",
            )
        val otherCurrency =
            base.copy(
                candidateId = ImportCandidateId("cand-t5"),
                currencyCode = "USD",
                contentHash = "sha256:cand-t5",
            )
        val missingLeg =
            base.copy(
                candidateId = ImportCandidateId("cand-t6"),
                candidateKind = "transfer_flow_missing_leg",
                contentHash = "sha256:cand-t6",
            )
        val ordinary =
            base.copy(
                candidateId = ImportCandidateId("cand-o1"),
                candidateKind = "ordinary_flow",
                contentHash = "sha256:cand-o1",
            )
        val badTime =
            base.copy(
                candidateId = ImportCandidateId("cand-t7"),
                occurredAt = "not-a-time",
                contentHash = "sha256:cand-t7",
            )
        val badTimeSecond =
            badTime.copy(
                candidateId = ImportCandidateId("cand-t8"),
                contentHash = "sha256:cand-t8",
            )

        assertEquals(
            setOf(first.candidateId, second.candidateId),
            darkSameMinuteSameAmountTransferCandidateIds(
                listOf(
                    first,
                    second,
                    nextMinute,
                    otherAmount,
                    otherCurrency,
                    missingLeg,
                    ordinary,
                    badTime,
                    badTimeSecond,
                ),
            ),
        )
        assertEquals("同分钟同金额转账，请核对是否重复", DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT)
    }

    @Test
    fun shortWechatBalanceLabelMatchesAndExplicitMerchantMemoryIsNotOverwritten() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val shortWechatId = AccountId("a-wechat-short")
            world.snapshot =
                CatalogSnapshotView(
                    catalogVersion = 5L,
                    manageableAccounts =
                        listOf(
                            com.unifiedledger.application.ManageableAccountView(bankId, "银行卡", AccountKind.ASSET, cny, true, null),
                            com.unifiedledger.application.ManageableAccountView(shortWechatId, "零钱", AccountKind.ASSET, cny, true, null),
                        ),
                    categories = emptyList(),
                )
            val principalRow =
                row(
                    id = "cand-short-principal",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 10_000L,
                    counterparty = "/",
                    itemText = "零钱提现",
                    accountLinkKey = "示例银行(0001)",
                )
            val feeRow =
                row(
                    id = "cand-explicit-memory-fee",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    amountMinor = 10L,
                    counterparty = "微信提现手续费",
                    accountLinkKey = "零钱",
                    sessionReviewMarker = "review:transfer-fee",
                )
            world.readPort.rows = listOf(principalRow, feeRow)
            world.accountLinkRead.mappings = mapOf("示例银行(0001)" to bankId)
            world.merchantMemory.categories = mapOf("微信提现手续费" to otherLeafId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    transferFeeExpenseCategoryId = CategoryId("c-fee"),
                )

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            val byId = loaded.session.items.associateBy { it.candidateId.value }
            assertEquals(shortWechatId, byId.getValue("cand-short-principal").defaultDecision.fromAccountId)
            assertEquals(bankId, byId.getValue("cand-short-principal").defaultDecision.toAccountId)
            // Explicit merchant memory choosing otherLeafId must not be overwritten by fallback fee category.
            assertEquals(otherLeafId, byId.getValue("cand-explicit-memory-fee").defaultDecision.categoryId)
        }
}
