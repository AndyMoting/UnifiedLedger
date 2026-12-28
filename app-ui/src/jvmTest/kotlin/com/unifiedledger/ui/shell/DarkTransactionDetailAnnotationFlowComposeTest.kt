package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.ExactDecimalRate
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DarkTransactionDetailAnnotationFlowComposeTest {
    private val transactionId = TransactionId("tx-annotation-flow")
    private val versionId = TransactionVersionId("v-1")
    private val cny = CurrencyUnit("CNY", 2)
    private val originalInfo =
        OriginalAmountInfo(
            originalAmount = Money.ofMinor(1_000L, CurrencyUnit("USD", 2)),
            sourceReportedSettlementAmount = Money.ofMinor(7_200L, cny),
            channel = "channel-a",
            quotedRate = ExactDecimalRate.parse("7.2"),
            quotedRateDirection = "1 USD = 7.2 CNY",
            source = OriginalAmountSource.USER_ENTERED,
            note = "travel",
            referenceId = "ref-a",
        )

    @Test
    fun detailOriginalAmountRowOpensAnnotationEditorAndSavesOriginalMetadata() {
        val annotation =
            DarkTransactionAnnotation(
                transactionId = transactionId,
                tagIds = emptySet(),
                merchantId = null,
                annotationRevision = 1L,
                currentVersionId = versionId,
                retainedTagIds = emptySet(),
                retainedMerchantId = null,
                originalAmountInfo = originalInfo,
            )
        val tagGateway = FakeDarkTagMerchantGateway()
        tagGateway.seedAnnotation(annotation)
        val detail =
            DarkTransactionDetailData(
                transactionId = transactionId,
                kind = TransactionKind.EXPENSE,
                kindLabel = "支出",
                legs = listOf(DarkDetailLeg("银行卡", "餐饮", Money.ofMinor(-1_234L, cny))),
                occurredAtText = "2026-03-06 10:00",
                statisticsAtText = "2026-03-06 10:00",
                creationEntryLabel = "手动记账",
                note = "午饭",
                canVoid = false,
                currentVersionId = versionId,
                originalAmountInfo = originalInfo,
            )
        val readGateway = DetailGateway(detail)
        var saved = false
        val scene =
            ImageComposeScene(
                width = 380,
                height = 720,
                density = Density(1f),
                coroutineContext = Dispatchers.Unconfined,
            ) {
                AnnotationFlowHost(
                    readGateway = readGateway,
                    tagGateway = tagGateway,
                    onSaved = { saved = true },
                )
            }
        try {
            settle(scene)
            assertNotNull(scene.findText("原币附注"), "detail must expose the original-amount annotation row")
            assertNotNull(scene.findText("已填写"), "detail must mark the existing original-amount annotation as filled")
            scene.clickText("原币附注")
            settle(scene)
            assertNotNull(scene.findText("确认修改"), "the annotation editor must be reachable from the detail row")
            scene.clickText("确认修改")
            settle(scene)

            val request = tagGateway.updateRequests.single()
            assertEquals(transactionId, request.transactionId)
            assertEquals(originalInfo, request.originalAmountInfo)
            assertTrue(saved, "a successful save must notify the caller to clear the editor overlay")
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun AnnotationFlowHost(
        readGateway: DarkLedgerReadGateway,
        tagGateway: FakeDarkTagMerchantGateway,
        onSaved: () -> Unit,
    ) {
        var editing by remember { mutableStateOf<TransactionId?>(null) }
        DarkLedgerTheme(darkTheme = true) {
            Box(Modifier.fillMaxSize()) {
                val editingId = editing
                if (editingId == null) {
                    DarkTransactionDetailSheet(
                        gateway = readGateway,
                        transactionId = transactionId,
                        onDismiss = {},
                        modifier = Modifier.fillMaxSize(),
                        tagMerchantGateway = tagGateway,
                        onEditAnnotations = { editing = it },
                    )
                } else {
                    DarkAnnotationEditSheet(
                        gateway = tagGateway,
                        transactionId = editingId,
                        onDismiss = { editing = null },
                        onSaved = {
                            onSaved()
                            editing = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    private class DetailGateway(
        private val detail: DarkTransactionDetailData,
    ) : DarkLedgerReadGateway {
        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = DarkLedgerMonthResult.Unavailable("unused")

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Loaded(emptyList(), null)

        override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult =
            if (transactionId == detail.transactionId) {
                DarkTransactionDetailResult.Loaded(detail)
            } else {
                DarkTransactionDetailResult.Unavailable("transaction not found")
            }

        override suspend fun voidTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun recheckVoid(
            requestId: RequestId,
            snapshot: TransactionVoidRequestSnapshot,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun loadAssets(): DarkAssetsResult = DarkAssetsResult.Unavailable("unused")
    }
}
