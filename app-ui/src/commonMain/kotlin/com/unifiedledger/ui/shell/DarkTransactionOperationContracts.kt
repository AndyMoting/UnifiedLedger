package com.unifiedledger.ui.shell

import androidx.compose.ui.unit.dp
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import kotlin.random.Random

internal const val DETAIL_TOP_BAR_HEIGHT = 52
internal val DETAIL_BACK_SIZE = 36.dp
internal const val DARK_VOID_SUBMISSION_KEY = "void"
internal const val DARK_EDIT_SUBMISSION_KEY = "edit"
internal const val DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE = "暂时无法准备作废核对信息，本次未提交，请稍后重试"
internal const val DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE = "缺少核对信息，请刷新详情或重启应用后确认是否已作废"

fun darkRandomRequestId(): RequestId = RequestId("dark-${Random.nextLong().toULong().toString(16)}-${Random.nextLong().toULong().toString(16)}")

/** Supplies the confirm-time snapshot when a void call throws before the gateway can build one. */
fun interface DarkVoidRequestSnapshotProvider {
    fun requestVoidSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot?
}
