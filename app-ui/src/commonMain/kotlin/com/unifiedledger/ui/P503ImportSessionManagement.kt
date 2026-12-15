package com.unifiedledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionListPage
import com.unifiedledger.application.ImportSessionManagementPort
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.hig.screens.HigImportSessionPanel
import com.unifiedledger.ui.hig.screens.HigImportSessionScopeBanner
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.coroutines.CancellationException

/*
 * D-372 batch 5: the import-session management entry — the ONE shared surface
 * Android and desktop render from `app-ui/commonMain`, so both products read the same authoritative
 * rows through the same facade port.
 *
 * The entry reads two things and nothing else: one keyset page of `import_session` merged with the
 * header-less source groups ([ImportSessionManagementPort.loadSessionPage]), and one opened session
 * ([ImportSessionManagementPort.loadSessionDetail]). Neither read is inferred: a session without a
 * header reports its format, physical-row total and creation time as unknown, and the opened view
 * distinguishes what the ledger already holds (a creation confirmation) from what still awaits the
 * user's explicit authorization.
 *
 * Every value here is display or a typed intent. Nothing on this surface persists a selection, a
 * mapping or a draft, and nothing here authorizes a write: reopening a session re-reads the
 * authority, and any posting still needs the existing explicit batch grant.
 */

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
 * [requestId] is the round token: every NEW read round (opening the panel, 刷新会话) bumps it, and a
 * page landing for another round is absorbed, so a slow page can never land in a later round's list.
 * [detailRequestId] does the same for the opened session's authoritative counts.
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
 *
 * Only [READY] (a real scope, a non-empty member set, zero blocks) admits the explicit
 * confirmation. [BLOCKED] and [FAILED] are terminal for that round and re-read the preview for a
 * new attempt; [UNKNOWN] keeps the frozen request so the user's 「重新核对」 replays the SAME
 * request instead of silently opening a second authorization.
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

/** The typed outcome of one preview read; [Unavailable] is a failed read, never "no members". */
sealed interface ImportSessionUndoPreviewLoad {
    data class Result(
        val preview: ImportSessionUndoPreviewResult,
    ) : ImportSessionUndoPreviewLoad

    data object Unavailable : ImportSessionUndoPreviewLoad
}

/**
 * The typed outcome of one commit. [Unknown] means the outcome could not be read (the commit
 * threw): nothing is claimed about the ledger, so the SAME request is recheckable. [NotRun] means
 * the lease was never acquired or the use case was not invoked (the block did not run); a first
 * attempt is still fresh, while a recheck keeps its frozen request and stays UNKNOWN.
 */
sealed interface ImportSessionUndoCommitLoad {
    data class Result(
        val result: ImportSessionUndoResult,
    ) : ImportSessionUndoCommitLoad

    data object Unknown : ImportSessionUndoCommitLoad

    data object NotRun : ImportSessionUndoCommitLoad
}

/**
 * The `leased` thunk's whole execute -> [ImportSessionUndoCommitLoad] mapping, extracted from
 * `P503App` so the product rule is JVM-testable without a facade: a generation that does not
 * admit the frozen request, or an unwired use case, never runs the block
 * ([ImportSessionUndoCommitLoad.NotRun]); a throwing commit is an honest
 * [ImportSessionUndoCommitLoad.Unknown] — nothing is claimed about the ledger — and a cancellation
 * is rethrown untouched so structured cancellation keeps working, never presented as Unknown.
 */
internal fun importSessionUndoCommitLoad(
    generationAdmits: Boolean,
    execute: (() -> ImportSessionUndoResult)?,
): ImportSessionUndoCommitLoad {
    if (!generationAdmits) return ImportSessionUndoCommitLoad.NotRun
    val commit = execute ?: return ImportSessionUndoCommitLoad.NotRun
    return try {
        ImportSessionUndoCommitLoad.Result(commit())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ImportSessionUndoCommitLoad.Unknown
    }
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
 *
 * [requestId]/[inputRef]/[scopeEpoch] are the round triple the preview was read under: the
 * landing must match all three, so a preview read for another session, or for an earlier visit to
 * the same session, can never authorize anything here. [pending] is the FROZEN authorization —
 * the exact handle, member snapshot and request id the user confirmed; a recheck reuses it
 * verbatim and never mints a second id.
 */
data class ImportSessionUndoView(
    val requestId: Long = 0,
    val inputRef: String = "",
    val scopeEpoch: Long = 0,
    val phase: ImportSessionUndoPhase = ImportSessionUndoPhase.PREVIEWING,
    val preview: ImportSessionUndoPreviewResult? = null,
    /** The preview read itself failed (typed read refused or threw) — visible, never an empty batch. */
    val previewUnavailable: Boolean = false,
    val pending: ImportSessionUndoRequest? = null,
    val failure: ImportSessionUndoFailure? = null,
    val receipt: ImportSessionUndoReceipt? = null,
    /**
     * True while the current submitting round is a 重新核对 of the frozen request. It selects the
     * NotRun semantics: a recheck that never ran stays UNKNOWN with its original pending request
     * (no new id may be minted), while a first attempt that never ran returns to READY because
     * nothing was authorized or written.
     */
    val rechecking: Boolean = false,
)

/**
 * One page read of the management list, mapped fail-loud: a throwing (or unwired) read is
 * [Unavailable], never an empty page — an empty page means "exhausted" here and would silently
 * truncate the whole session list.
 */
sealed interface ImportSessionPageLoad {
    data class Page(
        val page: ImportSessionListPage,
    ) : ImportSessionPageLoad

    data object Unavailable : ImportSessionPageLoad
}

/** The typed outcome of one opened-session read. */
sealed interface ImportSessionDetailLoad {
    data class Found(
        val detail: ImportSessionDetail,
    ) : ImportSessionDetailLoad

    /** The handle names nothing on this ledger (null from the port) — 未找到, not an empty session. */
    data object Absent : ImportSessionDetailLoad

    data object Unavailable : ImportSessionDetailLoad
}

/** Reads one bounded page of the management list inside the caller's ledger lease. */
internal fun loadImportSessionPage(
    port: ImportSessionManagementPort?,
    ledgerId: LedgerId,
    pageSize: Long,
    afterInputRef: String,
): ImportSessionPageLoad {
    val live = port ?: return ImportSessionPageLoad.Unavailable
    return try {
        ImportSessionPageLoad.Page(live.loadSessionPage(ledgerId, pageSize, afterInputRef))
    } catch (failure: Exception) {
        ImportSessionPageLoad.Unavailable
    }
}

/** Reads one opened session's authoritative counts; a missing handle stays distinct from a failure. */
internal fun loadImportSessionDetail(
    port: ImportSessionManagementPort?,
    ledgerId: LedgerId,
    inputRef: String,
): ImportSessionDetailLoad {
    val live = port ?: return ImportSessionDetailLoad.Unavailable
    return try {
        when (val detail = live.loadSessionDetail(ledgerId, inputRef)) {
            null -> ImportSessionDetailLoad.Absent
            else -> ImportSessionDetailLoad.Found(detail)
        }
    } catch (failure: Exception) {
        ImportSessionDetailLoad.Unavailable
    }
}

/** 渠道码 → 中文渠道名（绝不向用户回显原始渠道码）。 */
internal fun higImportFormatLabel(formatId: String?): String =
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
        "${higImportFormatLabel(item.formatId)} · ${importLocalTimeText(item.createdAt)} 导入",
        if (item.headerBacked) {
            val rows = item.expectedRecordCount?.toString() ?: "未知"
            "共 $rows 行 · 已入账 ${item.recordedItemCount} 笔"
        } else {
            "已知 ${item.sourceRecordCount} 行 · 已入账 0 笔"
        },
    )

/** 折叠在「技术信息」里的原始事实（解析物理行/来源行等），不进主列表文案。 */
internal fun importSessionListItemTechnicalLines(item: ImportSessionListItem): List<String> =
    buildList {
        if (item.headerBacked) {
            add("解析物理行 ${item.expectedRecordCount?.toString() ?: "未知"} · 渠道 ${higImportFormatLabel(item.formatId)}")
            add("已提交来源行 ${item.sourceRecordCount} 条")
        } else {
            add("无会话表头：格式与解析物理行总数未知，仅显示已提交来源行 ${item.sourceRecordCount} 条")
            add("未持久化的行无法恢复，本会话不声称完整")
        }
    }

/** 哪些详情行属于技术信息，默认折叠，不占主视图。 */
internal fun importSessionDetailIsTechnicalLine(line: String): Boolean =
    line.contains("解析物理行") ||
        line.contains("无法证明") ||
        line.contains("已提交来源行") ||
        line.contains("不声称") ||
        line.contains("无会话表头") ||
        line.contains("全部物理行") ||
        line.contains("未定位")

/**
 * The opened session's authoritative counts, in the order the user has to act on them.
 *
 * The 已入账 number is the count of rows whose candidate carries a creation confirmation — the only
 * evidence that the ledger holds a transaction. Every other intaken row is exactly what a restore
 * puts back in front of the user for an explicit new batch grant (D-146 Q09.3/Q10.2): reopening the
 * session confirms nothing and authorizes nothing. A row that never became a posting (parser
 * rejection, intake failure, no-funds skip) is counted on its own line, so it can never be read as
 * recorded or as awaiting authorization.
 *
 * The header-less case ([ImportSessionDetail.Aggregated]) claims no total at all: it lists the rows
 * a source plus its receipt proves and says that the physical-row total is unknown.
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
        add("格式 ${higImportFormatLabel(recovery.formatId)}")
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
 * D-372 batch 7: the authoritative recorded count, naming the voided part when the
 * whole-batch undo has voided any of it. The creation confirmation stays the base count — it is
 * the only evidence that the ledger ever held the transaction — and the effective-state count is
 * appended only while something is voided, so an untouched session keeps its original line.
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
 * not proven to be the owner's). Reopening the session authorizes nothing for them: the
 * confirmation gate refuses a proxy payer until the funding-burden evidence is supplied, so the
 * panel says so instead of letting a reopen look like an eventual auto-posting. Counted purely
 * from the stored review marker, never from a selection or a confirmation, so the notice cannot
 * claim more rows than the session recorded.
 */
internal fun importSessionProxyPaymentCount(recovery: ImportSessionRecovery): Int = recovery.items.count { item -> item.reviewMarker?.contains("third-party-payment") == true }

/**
 * D-372 batch 5 / SR-02: whether the opened session offers the whole-batch 「删除本次导入」 entry at
 * all. Only a session that HAS a header can be voided as a batch: a header-less pick
 * ([ImportSessionDetail.Aggregated]) names rows a source plus its receipt prove, not the member set
 * the batch would void, and a detail still being read (`null`) has proven nothing yet. Offering the
 * button there would run a pre-check that can only answer "session not found", contradicting the
 * fact that the session exists — the UI says why it withholds the action instead.
 */
internal fun importSessionUndoOffered(detail: ImportSessionDetail?): Boolean = detail is ImportSessionDetail.Recorded

/**
 * The one honest line that replaces the undo entry for a header-less pick, or null when an undo
 * would be meaningful (a headed session, or a detail still being read). It claims nothing about
 * member counts: the known facts above are display only.
 */
internal fun importSessionUndoWithheldNotice(detail: ImportSessionDetail?): String? =
    if (detail is ImportSessionDetail.Aggregated) {
        "无会话表头，无法确定整批撤销的成员集合；上列已知事实仅作展示，不能整批撤销。"
    } else {
        null
    }

/** The one line above the filtered review list: which session is open, and how to leave it. */
internal fun importSessionScopeText(inputRef: String): String = "已筛选到所选导入会话：清单只显示该会话的候选，直到「切回全部」。"

/**
 * The ONE admission gate of the explicit whole-batch confirmation, shared by the host and the
 * panel so a click can never reach a write the preview did not prove.
 *
 * All three conditions must hold: the preview is [ImportSessionUndoPreviewResult.Available] for the
 * OPENED handle ([openedInputRef] — a "real scope", never "whatever list happens to be visible"), the
 * member set is non-empty, and the preview lists ZERO blocks. A blocked, empty, not-found or
 * failed preview therefore offers no confirmation at all — the reason lines are the only output.
 */
internal fun importSessionUndoAuthorizationAllowed(
    undo: ImportSessionUndoView?,
    openedInputRef: String?,
): Boolean {
    if (undo == null || openedInputRef == null) return false
    if (undo.phase != ImportSessionUndoPhase.READY) return false
    if (undo.inputRef != openedInputRef) return false
    val preview = undo.preview as? ImportSessionUndoPreviewResult.Available ?: return false
    if (preview.scopeId != openedInputRef) return false
    return preview.members.isNotEmpty() && preview.blocks.isEmpty()
}

/** The member count the preview froze for authorization; null when the preview holds none. */
internal fun importSessionUndoMemberCount(undo: ImportSessionUndoView): Int? = (undo.preview as? ImportSessionUndoPreviewResult.Available)?.members?.size

/**
 * D-372 batch 5: whether one undo read/commit may execute on, or present its outcome from, the
 * graph generation the user clicked under. The runtime generation is the graph identity, not the
 * ledger id: a reopened runtime (same ledger) is a NEW generation and a DIFFERENT database
 * connection. An intent captured on generation A therefore must never execute on B (it would void
 * against whatever database B opened) and must never present B's outcome as A's result.
 */
internal fun importSessionUndoGenerationAdmits(
    intentGeneration: Generation,
    actualGeneration: Generation,
): Boolean = intentGeneration == actualGeneration

/**
 * The pre-landing re-check the host runs on the main hop before it dispatches a commit outcome:
 * the frozen [request] must STILL be this round's pending authorization, on the same opened handle
 * and the same scope epoch. A landing that fails this check is dropped — a write may have landed,
 * but its outcome cannot be presented as another visit's (the reducer re-checks independently).
 */
internal fun importSessionUndoCommitLandingAdmits(
    undo: ImportSessionUndoView?,
    request: ImportSessionUndoRequest,
    openedInputRef: String?,
    currentScopeEpoch: Long,
): Boolean {
    if (undo == null || openedInputRef == null) return false
    if (undo.phase != ImportSessionUndoPhase.SUBMITTING) return false
    if (undo.inputRef != openedInputRef || request.inputRef != openedInputRef) return false
    if (undo.scopeEpoch != currentScopeEpoch) return false
    return undo.pending == request
}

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

/**
 * The opened session's undo area: what the preview proved, every block it found, and the ONE
 * action the phase allows.
 *
 * A blocked/failed round offers 重新预检 (a new preview round); an unknown outcome offers 重新核对
 * (the SAME frozen request, never a second authorization); only a READY round with a real scope,
 * a non-empty member set and zero blocks renders the explicit confirmation.
 */
internal fun importSessionUndoLines(undo: ImportSessionUndoView): List<String> =
    buildList {
        add("删除本次导入（整批逻辑作废，零物理删除）")
        when (val preview = undo.preview) {
            is ImportSessionUndoPreviewResult.Available -> {
                add("本次导入共 ${preview.members.size} 条正式账目")
                if (preview.blocks.isEmpty()) {
                    if (preview.members.isEmpty()) {
                        add("没有可撤销的正式账目：本会话没有正式入账成员。")
                    } else {
                        add("预检未发现阻塞：整批作废这 ${preview.members.size} 条账目后不可逐条撤回。")
                    }
                } else {
                    add("阻塞 ${preview.blocks.size} 项（整批零写入）：")
                    preview.blocks.forEach { block -> add("· " + importSessionUndoBlockText(block)) }
                }
            }
            ImportSessionUndoPreviewResult.NothingToUndo -> add("本次导入没有可撤销的正式账目。")
            is ImportSessionUndoPreviewResult.SessionNotFound -> add("该会话在当前账本中不存在，无法撤销。")
            null ->
                if (undo.previewUnavailable) {
                    add("撤销预检读取失败：未获得成员与阻塞原因，请重试。")
                } else {
                    add("正在预检本次导入的撤销范围……")
                }
        }
        when (undo.phase) {
            ImportSessionUndoPhase.PREVIEWING -> add("正在读取整批撤销预检……")
            ImportSessionUndoPhase.READY -> add("预检通过：需要你明确确认后才提交整批撤销。")
            ImportSessionUndoPhase.BLOCKED -> add("整批撤销不可用：上列任一阻塞都会使全批零写入。")
            ImportSessionUndoPhase.SUBMITTING -> add("正在提交整批撤销：不会自动重试。")
            ImportSessionUndoPhase.UNKNOWN ->
                add("撤销结果未知：请「重新核对」，使用同一请求与同一成员快照，不会再生成第二个请求 ID。")
            ImportSessionUndoPhase.SUCCEEDED -> {
                val voided = undo.receipt?.voidedTransactionIds?.size
                add("已撤销本次导入${voided?.let { " $it 条账目" }.orEmpty()}。")
            }
            ImportSessionUndoPhase.FAILED -> undo.failure?.let { add(importSessionUndoFailureText(it)) }
        }
    }

/** The callbacks the composition supplies for the opened session's undo; null = unwired. */
class ImportSessionUndoWiring(
    /** Starts one NEW preview round for the opened handle. */
    val begin: (String) -> Unit,
    /** Commits the frozen authorization (the only path that can write). */
    val confirm: () -> Unit,
    /** Rechecks an UNKNOWN outcome with the SAME frozen request. */
    val recheck: () -> Unit,
)

/**
 * The callbacks the composition supplies. A null instance in [P503ImportScreen] means the
 * management read is unwired, and the surface then renders neither the entry nor a dead button
 * (the no-dead-affordance convention every optional import port follows).
 */
class ImportSessionManagementWiring(
    val open: () -> Unit,
    val close: () -> Unit,
    val refresh: () -> Unit,
    val loadMore: () -> Unit,
    val openSession: (String) -> Unit,
    val returnToAll: () -> Unit,
    val retryDetail: (String) -> Unit,
    /**
     * D-372 batch 5: the opened session's whole-batch undo. Null when the composition wired no
     * undo preview/commit pair, in which case no undo affordance is rendered at all.
     */
    val undo: ImportSessionUndoWiring? = null,
)

/**
 * The management panel: the opened session's authoritative counts (or just the list when none is
 * opened), the bounded session rows, and one visible retry for a failed read.
 */
@Composable
internal fun ImportSessionManagementPanel(
    management: ImportSessionManagementView,
    wiring: ImportSessionManagementWiring,
) {
    // D-S4-4-1 (spec §10.7): the family dispatches inside the panel, so the P8 body below stays
    // byte-identical and the desktop root and every existing test keep their current output.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportSessionPanel(management, wiring)
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("导入会话", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = wiring.refresh) { Text("刷新会话") }
            TextButton(onClick = wiring.close) { Text("收起") }
        }
        management.notice?.let { notice ->
            Text(
                importSessionManagementNoticeText(notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            // The failure's retry re-runs the very read that failed: the list round, or the opened
            // session's counts. Nothing else is offered, so a failure never looks like an end.
            val retryTarget = management.openedDetailInputRef
            TextButton(
                onClick = { if (retryTarget != null) wiring.retryDetail(retryTarget) else wiring.refresh() },
            ) {
                Text("重试")
            }
        }
        val openedHandle = management.openedDetailInputRef
        val openedDetail = management.openedDetail
        if (openedHandle != null) {
            if (openedDetail != null) {
                importSessionDetailLines(openedDetail).forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text("正在读取会话 $openedHandle 的权威计数……", style = MaterialTheme.typography.bodySmall)
            }
            // D-372 batch 5 / SR-02: the whole-batch undo, rendered only when the composition
            // wired the preview/commit pair (no dead affordance otherwise) AND the opened session
            // has a header: a header-less pick names no member set to void, so it gets one honest
            // line instead of a button whose pre-check could only answer "not found".
            wiring.undo?.let { undoWiring ->
                if (importSessionUndoOffered(openedDetail)) {
                    ImportSessionUndoArea(management, openedHandle, undoWiring)
                } else {
                    importSessionUndoWithheldNotice(openedDetail)?.let { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (management.sessions.isEmpty()) {
            if (management.notice == null) {
                Text("当前账本还没有可恢复的导入会话", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            management.sessions.forEach { item ->
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { wiring.openSession(item.inputRef) }
                            .padding(vertical = 4.dp),
                ) {
                    importSessionListItemLines(item).forEachIndexed { index, line ->
                        Text(
                            line,
                            style =
                                if (index == 0) {
                                    MaterialTheme.typography.titleSmall
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                        )
                    }
                    Text("打开该会话（清单按该会话筛选）", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (management.nextAfterInputRef != null) {
            TextButton(onClick = wiring.loadMore) { Text("加载更多会话") }
        }
    }
    HorizontalDivider()
}

/**
 * The opened session's undo area: the preview's member count and EVERY block, then the one action
 * the phase allows (delete / confirm / recheck / new preview). The confirmation button is driven by
 * [importSessionUndoAuthorizationAllowed] — the same gate the host checks — so a blocked, empty,
 * unpreviewed or stale round literally cannot render it.
 */
@Composable
private fun ImportSessionUndoArea(
    management: ImportSessionManagementView,
    openedHandle: String,
    wiring: ImportSessionUndoWiring,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val undo = management.undo
        if (undo == null) {
            TextButton(onClick = { wiring.begin(openedHandle) }) { Text("删除本次导入") }
            return@Column
        }
        importSessionUndoLines(undo).forEachIndexed { index, line ->
            Text(
                line,
                style =
                    if (index == 0) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
            )
        }
        when (undo.phase) {
            ImportSessionUndoPhase.PREVIEWING, ImportSessionUndoPhase.SUBMITTING, ImportSessionUndoPhase.SUCCEEDED -> Unit
            ImportSessionUndoPhase.READY -> {
                if (importSessionUndoAuthorizationAllowed(undo, openedHandle)) {
                    val count = importSessionUndoMemberCount(undo) ?: 0
                    TextButton(onClick = wiring.confirm) { Text("确认删除本次导入（$count 条账目）") }
                }
            }
            ImportSessionUndoPhase.UNKNOWN -> TextButton(onClick = wiring.recheck) { Text("重新核对") }
            ImportSessionUndoPhase.BLOCKED, ImportSessionUndoPhase.FAILED ->
                TextButton(onClick = { wiring.begin(openedHandle) }) { Text("重新预检") }
        }
    }
}

/** The filtered-list banner: the open session plus its one explicit exit (切回全部). */
@Composable
internal fun ImportSessionScopeBanner(
    inputRef: String,
    onReturnToAll: () -> Unit,
) {
    // D-S4-4-1 (spec §10.7): the family dispatches inside the banner; the P8 body below stays
    // byte-identical, so the filtered-list scope keeps the same copy and the same exit in both.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportSessionScopeBanner(inputRef, onReturnToAll)
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(
            importSessionScopeText(inputRef),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onReturnToAll) { Text("切回全部") }
    }
}
