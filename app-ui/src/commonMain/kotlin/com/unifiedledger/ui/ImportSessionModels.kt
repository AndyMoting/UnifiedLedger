package com.unifiedledger.ui

import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest

// D-372 batch 5: the import-session management value models and pure display helpers. No Compose,
// no IO, no platform API.

/** Why the management entry's read is not currently showing rows. */
sealed interface ImportSessionManagementNotice {
    /** The list page read failed typed; the rows already on screen stay (读失败不篡改). */
    data object ListReadFailed : ImportSessionManagementNotice

    /** The opened session's detail read failed typed; the list rows stay, the counts do not guess. */
    data object DetailReadFailed : ImportSessionManagementNotice

    /** The handle names nothing on this ledger: 未找到, never an empty session. */
    data object NotFound : ImportSessionManagementNotice
}

/** The user-facing text of one management notice. Static per reason, no payload leaks (D06). */
internal fun importSessionManagementNoticeText(notice: ImportSessionManagementNotice): String =
    when (notice) {
        ImportSessionManagementNotice.ListReadFailed -> "读取导入会话列表失败；已显示的会话保留，请重试。"
        ImportSessionManagementNotice.DetailReadFailed -> "读取该会话的权威计数失败；请重试。"
        ImportSessionManagementNotice.NotFound -> "该会话在当前账本中不存在：没有会话表头，也没有来源行。"
    }

/**
 * The management entry's panel state, carried on [ImportReviewView]. `null` there means the panel
 * is closed — the review list is what the IMPORT surface shows.
 *
 * [requestId] is the round token: every NEW read round bumps it, and a page landing for another
 * round is absorbed. [detailRequestId] does the same for the opened session's authoritative counts.
 */
data class ImportSessionManagementView(
    val sessions: List<ImportSessionListItem> = emptyList(),
    /** The next keyset cursor; null means the merged list is exhausted (a short page). */
    val nextAfterInputRef: String? = null,
    val requestId: Long = 0,
    /** The session whose detail the host is reading (or has read); null = none opened. */
    val openedDetailInputRef: String? = null,
    val openedDetail: ImportSessionDetail? = null,
    val detailRequestId: Long = 0,
    val notice: ImportSessionManagementNotice? = null,
    /**
     * D-372 batch 5: the opened session's whole-batch undo attempt; null until the user asks for
     * one. It is dropped on every scope transition (opening another session, 切回全部), because an
     * undo authorization belongs to exactly one session handle.
     */
    val undo: ImportSessionUndoView? = null,
)

/**
 * D-372 batch 5: the state machine of one 「删除本次导入」 attempt.
 */
enum class ImportSessionUndoPhase {
    /** The preview read is in flight. */
    PREVIEWING,

    /** The preview proved an undoable batch: the explicit confirmation is offered. */
    READY,

    /** The preview found at least one block, an empty member set, or no session at all. */
    BLOCKED,

    /** The frozen request is being committed (single-flight). */
    SUBMITTING,

    /** The commit produced no readable outcome; the same frozen request may be rechecked. */
    UNKNOWN,

    /** The commit landed Created or NoChange — the batch is voided as one transaction. */
    SUCCEEDED,

    /** The commit returned a typed rejection or an identity conflict; nothing was written. */
    FAILED,
}

/** Why one undo attempt ended without a void, in the reducer's own vocabulary. */
sealed interface ImportSessionUndoFailure {
    data class Rejected(
        val code: ImportSessionUndoRejectionCode,
        val blocks: List<ImportSessionUndoBlock> = emptyList(),
    ) : ImportSessionUndoFailure

    /** The request id was already used for a different member snapshot (identity conflict). */
    data object IdentityConflict : ImportSessionUndoFailure
}

/**
 * One attempt to delete one import session as a whole.
 */
data class ImportSessionUndoView(
    val requestId: Long = 0,
    val inputRef: String = "",
    val scopeEpoch: Long = 0,
    val phase: ImportSessionUndoPhase = ImportSessionUndoPhase.PREVIEWING,
    val preview: ImportSessionUndoPreviewResult? = null,
    /** The preview read itself failed — visible, never an empty batch. */
    val previewUnavailable: Boolean = false,
    val pending: ImportSessionUndoRequest? = null,
    val failure: ImportSessionUndoFailure? = null,
    val receipt: ImportSessionUndoReceipt? = null,
    /**
     * True while the current submitting round is a 重新核对 of the frozen request. It selects the
     * NotRun semantics: a recheck that never ran stays UNKNOWN with its original pending request.
     */
    val rechecking: Boolean = false,
)

/** 渠道码 → 中文渠道名（绝不向用户回显原始渠道码）。 */
internal fun importSessionFormatLabel(formatId: String?): String =
    when (formatId) {
        "wechat-xlsx" -> "微信账单"
        "alipay-csv" -> "支付宝账单"
        "cmb-csv" -> "招商银行账单"
        "ccb-xls" -> "建设银行账单"
        "self-entry-xlsx" -> "自填模板"
        else -> "账单"
    }

/**
 * The display lines of one management-list row: two concise consumer lines, never the session
 * handle/UUID or a raw ISO timestamp.
 */
internal fun importSessionListItemLines(item: ImportSessionListItem): List<String> =
    listOf(
        "${importSessionFormatLabel(item.formatId)} · ${importLocalTimeText(item.createdAt)} 导入",
        if (item.headerBacked) {
            val rows = item.expectedRecordCount?.toString() ?: "未知"
            "共 $rows 行 · 已入账 ${item.recordedItemCount} 笔"
        } else {
            "已知 ${item.sourceRecordCount} 行 · 已入账 0 笔"
        },
    )

/**
 * The opened session's authoritative counts, in the order the user has to act on them.
 */
internal fun importSessionDetailLines(detail: ImportSessionDetail): List<String> =
    when (detail) {
        is ImportSessionDetail.Recorded -> recordedSessionDetailLines(detail.recovery)
        is ImportSessionDetail.Aggregated ->
            buildList {
                add("已打开会话（无会话表头）")
                add("已知行 ${detail.items.size} 条：由来源行与其回执证明")
                add("无法证明 ${detail.unprovenRows.size} 条：来源存在，回执不能证明提交")
                add("解析物理行总数未知：本视图只显示已知事实，不声称完整")
            }
    }

private fun recordedSessionDetailLines(recovery: ImportSessionRecovery): List<String> =
    buildList {
        add("格式 ${importSessionFormatLabel(recovery.formatId)}")
        add(importSessionConfirmedCountLine(recovery))
        add("待明确授权 ${recovery.awaitingAuthorizationCount} 条：重开不会自动入账，须再次明确授权")
        val proxyPaymentCount = importSessionProxyPaymentCount(recovery)
        if (proxyPaymentCount > 0) {
            add(
                "亲友代付 $proxyPaymentCount 条：资金承担人未证明为本人，确认门会拒绝；" +
                    "重开会话不会自动入账，须补资金承担证据后逐条决定。",
            )
        }
        val neverAuthorizable = recovery.items.count { it.disposition != ImportSessionItemDisposition.INTAKEN }
        add("不会入账 $neverAuthorizable 条（解析拒绝 / 导入失败 / 无资金跳过）")
        add("无法证明 ${recovery.unprovenRows.size} 条：来源存在，回执不能证明提交")
        if (recovery.expectedRecordCount == null) {
            add("解析物理行总数未知（旧会话表头）：本会话不声称完整")
        } else {
            add("解析物理行 ${recovery.expectedRecordCount} 条 · 已知 ${recovery.knownCount} 条")
            add(
                if (recovery.isTerminal) {
                    "全部物理行已知或可证明"
                } else {
                    "未定位 ${recovery.unlocatedRecordCount} 条：本会话不能证明已覆盖全部物理行"
                },
            )
        }
        add("已入账与待授权的判定只读权威事实：本面板不持久化勾选、映射或草稿")
    }

/**
 * D-372 batch 7: the authoritative recorded count, naming the voided part when the whole-batch
 * undo has voided any of it.
 */
internal fun importSessionConfirmedCountLine(recovery: ImportSessionRecovery): String {
    val voided = recovery.voidedConfirmedCount
    return if (voided == 0) {
        "已入账 ${recovery.confirmedCount} 条（依据权威确认记录）"
    } else {
        "已入账 ${recovery.confirmedCount} 条（依据权威确认记录；其中 $voided 条已撤销，可从回收站恢复）"
    }
}

/**
 * D-372 batch 7: the rows the parser marked 亲友代付 (a third-party payer whose funding burden is
 * not proven to be the owner's).
 */
internal fun importSessionProxyPaymentCount(recovery: ImportSessionRecovery): Int = recovery.items.count { item -> item.reviewMarker?.contains("third-party-payment") == true }

/**
 * Every reason the whole batch cannot be undone, as one readable line each. The reason list is
 * exhaustive over [ImportSessionUndoBlockKind], so a new block kind cannot land silently without a
 * user-visible explanation.
 */
internal fun importSessionUndoBlockText(block: ImportSessionUndoBlock): String {
    val target =
        listOfNotNull(
            block.candidateId?.let { "候选 $it" },
            block.transactionId?.let { "账目 $it" },
        ).joinToString(" ")
    val reason =
        when (block.kind) {
            ImportSessionUndoBlockKind.MEMBER_NOT_CREATED -> "无法读取本次导入创建的初始版本"
            ImportSessionUndoBlockKind.LATER_VERSION -> "导入后已被后续修改版本"
            ImportSessionUndoBlockKind.ROUTE_SEQUENCE_CHANGED -> "导入后的路由已变更"
            ImportSessionUndoBlockKind.ANNOTATION_ADDED -> "导入后另存了商户或标签标注"
            ImportSessionUndoBlockKind.ALREADY_VOIDED -> "该账目已作废或已恢复"
            ImportSessionUndoBlockKind.MEMBER_EVIDENCE_UNPROVEN -> "无法证明该成员属于本次导入"
            ImportSessionUndoBlockKind.MEMBER_STATE_INCOMPLETE -> "无法读取该成员的当前正式状态"
            ImportSessionUndoBlockKind.MEMBER_KIND_NOT_RESTORABLE -> "导入记录的账目类型不可恢复，撤销后无法从回收站恢复"
            ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT -> "成员归属与其他会话或既有作废冲突"
            ImportSessionUndoBlockKind.RECONCILIATION_DEPENDENCY -> "存在有效对账证据或人工处置"
            ImportSessionUndoBlockKind.EXTERNAL_REFUND_DEPENDENCY -> "存在本批之外的关联退款"
            ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE -> "无法核对退款关系（依赖读取不可用）"
        }
    return if (target.isEmpty()) reason else "$reason：$target"
}

/** The typed failure of one attempt, as one readable line (never a bare code alone). */
internal fun importSessionUndoFailureText(failure: ImportSessionUndoFailure): String =
    when (failure) {
        is ImportSessionUndoFailure.Rejected ->
            when (failure.code) {
                ImportSessionUndoRejectionCode.SESSION_NOT_FOUND -> "撤销被拒绝：该会话在当前账本中不存在。"
                ImportSessionUndoRejectionCode.NOTHING_TO_UNDO -> "撤销被拒绝：本次导入没有可撤销的正式账目。"
                ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED ->
                    "撤销被拒绝：会话成员在预检后发生变化，整批零写入；请重新预检并再次明确授权。"
                ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES ->
                    "撤销被拒绝：存在阻塞依赖，整批零写入；请按上述原因处理后重新预检。"
                ImportSessionUndoRejectionCode.CONSTRAINT_VIOLATION ->
                    "撤销被拒绝：并发或约束冲突，整批回滚；请重新预检后再次明确授权。"
            }
        ImportSessionUndoFailure.IdentityConflict ->
            "撤销被拒绝：该请求 ID 已用于另一次不同的撤销授权。"
    }
