package com.unifiedledger.ui

import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportParseStage
import com.unifiedledger.ui.shell.DarkImportProgress
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkPreviewAmountTone
import com.unifiedledger.ui.shell.FakeDarkImportGateway
import com.unifiedledger.ui.shell.MAX_DARK_PREVIEW_CHIPS
import com.unifiedledger.ui.shell.darkPreviewSemanticChips
import com.unifiedledger.ui.shell.darkRefundOptionLabel
import com.unifiedledger.ui.shell.formatDarkImportPreviewSubtitle
import com.unifiedledger.ui.shell.formatDarkImportProgressText
import com.unifiedledger.ui.shell.formatDarkPreviewSignedAmount
import com.unifiedledger.ui.shell.importProgress
import com.unifiedledger.ui.shell.resolveDarkPreviewAmountTone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportFlowTest : DarkMineTestFixtures() {
    @Test
    fun refundMaskKeepsCategoryAndTimeButHidesRemainingAmount() {
        val label = "分类 2 · 子类 · 123.45 · 08:30"
        assertEquals(label, darkRefundOptionLabel(label, false))
        assertEquals("分类 2 · 子类 · •••• · 08:30", darkRefundOptionLabel(label, true))
        assertEquals("••••", darkRefundOptionLabel("123.45", true))
    }

    @Test
    fun parseStagesExposeFourChineseLabelsAndOneBasedSteps() {
        assertEquals(
            listOf("读取账单文件", "解析账单明细", "匹配去重与状态", "准备导入预览"),
            DarkImportParseStage.entries.map { it.label },
        )
        assertEquals(listOf(1, 2, 3, 4), DarkImportParseStage.entries.map { it.stepIndex })
        assertEquals(List(4) { 4 }, DarkImportParseStage.entries.map { it.totalSteps })
        assertEquals("2/4", DarkImportProgress(DarkImportParseStage.PARSING_ROWS).stepText)
        assertEquals(2, MAX_DARK_PREVIEW_CHIPS)
    }

    @Test
    fun progressTextFormatsStageWithAndWithoutCounts() {
        assertEquals(
            "1/4 读取账单文件",
            formatDarkImportProgressText(DarkImportProgress(DarkImportParseStage.READING_FILE)),
        )
        assertEquals(
            "2/4 解析账单明细（120/500）",
            formatDarkImportProgressText(
                DarkImportProgress(DarkImportParseStage.PARSING_ROWS, processedCount = 120, totalCount = 500),
            ),
        )
        assertEquals(
            "2/4 解析账单明细（已处理 120 条）",
            formatDarkImportProgressText(
                DarkImportProgress(DarkImportParseStage.PARSING_ROWS, processedCount = 120),
            ),
        )
        assertEquals(
            "3/4 匹配去重与状态（共 500 条）",
            formatDarkImportProgressText(
                DarkImportProgress(DarkImportParseStage.MATCHING_DUPLICATES, totalCount = 500),
            ),
        )
        // A zero total is indeterminate, so the count suffix is omitted rather than showing 0/0.
        assertEquals(
            "4/4 准备导入预览",
            formatDarkImportProgressText(
                DarkImportProgress(DarkImportParseStage.PREPARING_PREVIEW, processedCount = 0, totalCount = 0),
            ),
        )
    }

    @Test
    fun fakeGatewayReportsEveryStageInOrder() {
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val seen = mutableListOf<DarkImportProgress>()
            val result = gateway.intakePickedFile(format, pickedFile()) { seen += it }
            assertEquals(DarkImportParseStage.entries.toList(), seen.map { it.stage })
            assertIs<DarkImportIntakeResult.Unavailable>(result)
        }
    }

    @Test
    fun coordinatorShowsLiveProgressAndClearsItAfterCompletion() =
        runBlocking {
            val parsingReached = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                object : FakeDarkImportGateway() {
                    override fun availableFormats(): List<DarkImportFormatOption> =
                        listOf(DarkImportFormatOption(format, "微信账单（XLSX）", available = true))

                    override fun launchFilePick(format: ImportFormatId): Boolean = true
                }
            gateway.intakeResult = DarkImportIntakeResult.Unavailable("解析失败")
            gateway.intakeStageProbe = { progress ->
                if (progress.stage == DarkImportParseStage.PARSING_ROWS) {
                    parsingReached.complete(Unit)
                    release.await()
                }
            }
            val controller = DarkMineController(gateway)
            controller.load()
            assertTrue(controller.beginPick(format))

            val job = launch { controller.handlePickResult(ImportFilePickResult.Picked(pickedFile())) }
            parsingReached.await()
            assertTrue(controller.importing)
            assertEquals(DarkImportParseStage.PARSING_ROWS, controller.importProgress?.stage)
            assertEquals("2/4", controller.importProgress?.stepText)

            release.complete(Unit)
            job.join()
            assertFalse(controller.importing)
            assertNull(controller.importProgress)
            assertEquals("解析失败", controller.importMessage)
        }

    @Test
    fun coordinatorClearsProgressWhenIntakeThrows() =
        runBlocking {
            val gateway =
                object : FakeDarkImportGateway() {
                    override fun availableFormats(): List<DarkImportFormatOption> =
                        listOf(DarkImportFormatOption(format, "微信账单（XLSX）", available = true))

                    override fun launchFilePick(format: ImportFormatId): Boolean = true

                    override suspend fun intakePickedFile(
                        format: ImportFormatId,
                        file: PickedImportFile,
                    ): DarkImportIntakeResult = throw IllegalStateException("boom")
                }
            val controller = DarkMineController(gateway)
            controller.load()
            assertTrue(controller.beginPick(format))
            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))

            assertFalse(controller.importing)
            assertNull(controller.importProgress)
            assertEquals("导入失败，请稍后再试", controller.importMessage)
        }

    @Test
    fun previewSubtitleKeepsDateAccountAndCategoryAndDropsNoise() {
        val full =
            formatDarkImportPreviewSubtitle(
                timeText = " 2026-03-15   10:00 ",
                accountText = "默认支付账户",
                categoryText = "早餐",
                channelText = "零钱",
            )
        assertEquals("早餐 · 默认支付账户 · 零钱 · 2026-03-15 10:00", full)

        val deduplicated =
            formatDarkImportPreviewSubtitle(
                timeText = "2026-03-15 10:00",
                accountText = "默认支付账户",
                categoryText = "默认支付账户",
            )
        assertEquals("默认支付账户 · 2026-03-15 10:00", deduplicated)

        val denoised =
            formatDarkImportPreviewSubtitle(
                timeText = "2026-03-15 10:00",
                accountText = "未选账户",
                categoryText = "未选分类",
                channelText = "方向未知",
            )
        assertEquals("2026-03-15 10:00", denoised)
    }

    @Test
    fun previewSubtitleFromCandidateUsesResolvedFactsOnly() {
        val candidate = item()
        val page = pendingPage(candidate)
        val resolvedDecision =
            DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId)
        val resolved =
            formatDarkImportPreviewSubtitle(
                item = candidate,
                decision = resolvedDecision,
                accounts = page.accounts,
                expenseCategories = page.expenseCategories,
                incomeCategories = page.incomeCategories,
            )
        assertEquals("餐饮 · 现金 · 2026-03-15 10:00", resolved)

        val unresolved =
            formatDarkImportPreviewSubtitle(
                item = candidate,
                decision = DarkImportConfirmDecision(),
                accounts = page.accounts,
                expenseCategories = page.expenseCategories,
                incomeCategories = page.incomeCategories,
            )
        assertEquals("2026-03-15 10:00", unresolved)
    }

    @Test
    fun previewSemanticChipsStayConciseAndKeepConciseStatusLabels() {
        val duplicateAndHint =
            darkPreviewSemanticChips(
                duplicateStatusLabel = "疑似重复——待审核",
                status = DarkImportCandidateStatus.CONFIRMABLE,
                statusLabel = "可确认",
                sameMinuteTransferHint = true,
            )
        assertEquals(listOf("疑似重复——待审核", "同分钟同额"), duplicateAndHint.map { it.text })

        val incomplete =
            darkPreviewSemanticChips(
                status = DarkImportCandidateStatus.INCOMPLETE,
                statusLabel = "信息不足，不可直接确认",
            )
        assertEquals(listOf("信息不足，不可直接确认"), incomplete.map { it.text })

        val capped =
            darkPreviewSemanticChips(
                duplicateStatusLabel = "疑似重复——待审核",
                needsRoutePreAppend = true,
                status = DarkImportCandidateStatus.INCOMPLETE,
                statusLabel = "信息不足，不可直接确认",
                sameMinuteTransferHint = true,
                ready = false,
            )
        assertEquals(MAX_DARK_PREVIEW_CHIPS, capped.size)
        assertEquals(listOf("疑似重复——待审核", "默认入普通收支"), capped.map { it.text })
    }

    @Test
    fun signedPreviewAmountPrefixesIncomeAndExpenseAndKeepsTransfersUnsigned() {
        assertEquals("+0.30 CNY", formatDarkPreviewSignedAmount("0.30 CNY", "in", usesIncomeCategory = false))
        assertEquals("+12.00 CNY", formatDarkPreviewSignedAmount("12.00 CNY", null, usesIncomeCategory = true))
        assertEquals("-0.97 CNY", formatDarkPreviewSignedAmount("0.97 CNY", "out", usesIncomeCategory = false))
        assertEquals("5.00 CNY", formatDarkPreviewSignedAmount("5.00 CNY", null, usesIncomeCategory = false))
        // Already-signed amounts stay idempotent (including the Unicode minus sign).
        assertEquals("+0.30 CNY", formatDarkPreviewSignedAmount("+0.30 CNY", "in", usesIncomeCategory = false))
        assertEquals("-0.97 CNY", formatDarkPreviewSignedAmount("-0.97 CNY", "out", usesIncomeCategory = false))
        assertEquals("−0.97 CNY", formatDarkPreviewSignedAmount("−0.97 CNY", "in", usesIncomeCategory = true))
        // Non-numeric placeholders are never decorated.
        assertEquals("金额未解", formatDarkPreviewSignedAmount("金额未解", "out", usesIncomeCategory = false))
    }

    @Test
    fun previewAmountToneResolvesIncomeExpenseAndNeutral() {
        assertEquals(DarkPreviewAmountTone.INCOME, resolveDarkPreviewAmountTone("in", usesIncomeCategory = false))
        assertEquals(DarkPreviewAmountTone.INCOME, resolveDarkPreviewAmountTone(null, usesIncomeCategory = true))
        assertEquals(DarkPreviewAmountTone.EXPENSE, resolveDarkPreviewAmountTone("out", usesIncomeCategory = false))
        assertEquals(DarkPreviewAmountTone.NEUTRAL, resolveDarkPreviewAmountTone(null, usesIncomeCategory = false))
    }

    @Test
    fun previewSubtitleDropsChannelContainedInAccountLabel() {
        val collapsed =
            formatDarkImportPreviewSubtitle(
                timeText = "2026-03-15 10:00",
                accountText = "微信零钱",
                channelText = "零钱",
            )
        assertEquals("微信零钱 · 2026-03-15 10:00", collapsed)
        assertFalse(collapsed.contains("微信零钱 · 零钱"))

        // Reverse containment (the account label is inside the raw channel) also collapses.
        val reverseContainment =
            formatDarkImportPreviewSubtitle(
                timeText = "2026-03-15 10:00",
                accountText = "零钱",
                channelText = "微信零钱",
            )
        assertEquals("零钱 · 2026-03-15 10:00", reverseContainment)

        // Case-insensitive equality collapses the redundant channel.
        val caseInsensitive =
            formatDarkImportPreviewSubtitle(
                timeText = "2026-03-15 10:00",
                accountText = "Alipay",
                channelText = "alipay",
            )
        assertEquals("Alipay · 2026-03-15 10:00", caseInsensitive)
    }
}
