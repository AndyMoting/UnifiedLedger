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
import com.unifiedledger.application.ImportSessionListPage
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionManagementPort
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.domain.LedgerId

/*
 * D-372 batch 5 (task-19 continuation): the import-session management entry — the ONE shared surface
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

/**
 * The display lines of one management-list row. A headed session shows what the header recorded; a
 * header-less pick shows only the source rows that exist and says outright that its format and
 * physical-row total are unknown, so the row is never read as a complete session.
 */
internal fun importSessionListItemLines(item: ImportSessionListItem): List<String> =
    buildList {
        add("会话 ${item.inputRef}")
        if (item.headerBacked) {
            add(
                "格式 ${item.formatId ?: "未知"} · 解析物理行 ${item.expectedRecordCount?.toString() ?: "未知"} · " +
                    "创建于 ${item.createdAt ?: "未知"}",
            )
            add("已存会话行 ${item.recordedItemCount} 条 · 已提交来源行 ${item.sourceRecordCount} 条")
        } else {
            add("无会话表头：格式与解析物理行总数未知，仅显示已提交来源行 ${item.sourceRecordCount} 条")
            add("未持久化的行无法恢复，本会话不声称完整")
        }
    }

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
                add("已打开会话 ${detail.inputRef}（无会话表头）")
                add("已知行 ${detail.items.size} 条：由来源行与其回执证明")
                add("无法证明 ${detail.unprovenRows.size} 条：来源存在，回执不能证明提交")
                add("解析物理行总数未知：本视图只显示已知事实，不声称完整")
            }
    }

private fun recordedSessionDetailLines(recovery: ImportSessionRecovery): List<String> =
    buildList {
        add("已打开会话 ${recovery.inputRef} · 格式 ${recovery.formatId}")
        add("已入账 ${recovery.confirmedCount} 条（依据权威确认记录）")
        add("待明确授权 ${recovery.awaitingAuthorizationCount} 条：重开不会自动入账，须再次明确授权")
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

/** The one line above the filtered review list: which session is open, and how to leave it. */
internal fun importSessionScopeText(inputRef: String): String =
    "已筛选会话 $inputRef：清单只显示该会话的候选，直到「切回全部」。"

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

/** The filtered-list banner: the open session plus its one explicit exit (切回全部). */
@Composable
internal fun ImportSessionScopeBanner(
    inputRef: String,
    onReturnToAll: () -> Unit,
) {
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
