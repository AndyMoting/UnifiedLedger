package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.RECYCLE_BIN_EMPTY_TEXT
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.recycleBinFailureText
import com.unifiedledger.ui.recycleBinRestoreAdmissible
import com.unifiedledger.ui.recycleBinRowText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_RECYCLE_BIN_TITLE: String = "回收站"

/** The P8 body's two inline row prefixes, verbatim (the visible lines keep their own labels). */
internal const val HIG_RECYCLE_REASON_PREFIX: String = "原因："
internal const val HIG_RECYCLE_VOID_TIME_PREFIX: String = "作废时间："

/** The P8 body's own restore action word (the row's `TextButton(恢复)`). */
internal const val HIG_RECYCLE_RESTORE_ACTION: String = "恢复"

/** 页尾留白：最后一张卡片不贴底。 */
private val HIG_RECYCLE_BIN_BOTTOM_GAP = 24.dp

/** 卡片内一行的内边距（与账户页、导入页同一处行节奏）。 */
private val HIG_RECYCLE_BIN_ROW_HORIZONTAL = 16.dp
private val HIG_RECYCLE_BIN_ROW_VERTICAL = 12.dp

/**
 * The visible lines of one bin row, in the P8 body's own order and wording: the transaction identity,
 * the void reason, the void time, the dependency explanation and the frozen restore admissibility — plus
 * the SAME announced sentence the P8 row carries ([com.unifiedledger.application.RecycleBinRowText]).
 *
 * Pure, so the row contract is asserted without a composition; the P8 body's own
 * `recycleBinRowText(row).contentDescription` remains the one announcement source (V-21 keeps the reason
 * off any log).
 */
internal data class HigRecycleBinRowLines(
    val title: String,
    val reasonLine: String,
    val voidTimeLine: String,
    val dependenciesLine: String,
    val restoreStatusLine: String,
    val contentDescription: String,
)

/** Builds [HigRecycleBinRowLines] from the P8 body's own row projection (no second reading of the row). */
internal fun higRecycleBinRowLines(row: RecycleBinRow): HigRecycleBinRowLines {
    val text = recycleBinRowText(row)
    return HigRecycleBinRowLines(
        title = text.title,
        reasonLine = HIG_RECYCLE_REASON_PREFIX + text.reason,
        voidTimeLine = HIG_RECYCLE_VOID_TIME_PREFIX + text.voidTime,
        dependenciesLine = text.dependencies,
        restoreStatusLine = text.restoreStatus,
        contentDescription = text.contentDescription,
    )
}

/**
 * The actions one bin row offers. The P8 body offers exactly ONE action and only for an admissible row
 * ([recycleBinRestoreAdmissible] — an inadmissible row states its typed rejection instead of a dead
 * key), so this projection returns that same single action or nothing. A 彻底删除 action does not exist
 * anywhere in the existing surface and is NOT added here (D-S4-3-6: 只承载既有动作，不新增).
 */
internal fun higRecycleBinRowActions(row: RecycleBinRow): List<String> = higRecycleBinActionsFor(admissible = recycleBinRestoreAdmissible(row))

/** The action list as a function of the ONE admissibility fact (pure, so the rule is asserted directly). */
internal fun higRecycleBinActionsFor(admissible: Boolean): List<String> = if (admissible) listOf(HIG_RECYCLE_RESTORE_ACTION) else emptyList()

/**
 * The §10.7 recycle bin: the typed read failure keeps its own copy, an empty SUCCESS states the frozen
 * empty sentence, and every row keeps its reason, void time, dependency explanation and restore
 * admissibility in the query's frozen order (never re-sorted), with the existing 恢复 action.
 *
 * 2026-12-12 外观迁移（D-375）：页头换成内容里的「‹ 返回」加大标题，行改成新族的一张卡片加行间隔；
 * 行的五个可见态仍是一个合并的朗读节点（P8 C04 的形状），「恢复」是那个节点之外的文字键，所以动作
 * 仍是它自己的目标。回收站不渲染任何金额，所以这一面没有掩码位点（D-S4-3-5 只对五个带金额的屏）。
 */
@Composable
internal fun HigRecycleBinScreen(
    state: P503AppState.RecycleBin,
    onOpenRestore: (TransactionId) -> Unit,
    onClose: (() -> Unit)?,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。
        if (onClose != null) {
            MiuixBackLink(label = HIG_SMALL_PAGE_BACK, onClick = onClose)
        }
        HigLargeTitle(title = HIG_RECYCLE_BIN_TITLE)
        val failure = recycleBinFailureText(state.rows)
        if (failure != null) {
            // The P8 body's typed read failure: error ink, no live region (unchanged urgency).
            MiuixPageLine(text = failure, color = MiuixTheme.colorScheme.error)
            return@Column
        }
        val rows = (state.rows as RecycleBinResult.Success).rows
        if (rows.isEmpty()) {
            MiuixPageLine(text = RECYCLE_BIN_EMPTY_TEXT)
            return@Column
        }
        MiuixCardGroup {
            rows.forEachIndexed { index, row ->
                if (index > 0) MiuixRowDivider()
                HigRecycleBinRow(row = row, onOpenRestore = onOpenRestore)
            }
        }
        Spacer(Modifier.height(HIG_RECYCLE_BIN_BOTTOM_GAP))
    }
}

/**
 * One bin row: the P8 body's five lines in one merged semantics node (its own sentence), then the row's
 * one existing action — rendered only when the read admits it, so an inadmissible row keeps stating its
 * typed rejection instead of a dead key.
 */
@Composable
private fun HigRecycleBinRow(
    row: RecycleBinRow,
    onOpenRestore: (TransactionId) -> Unit,
) {
    val lines = higRecycleBinRowLines(row)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_RECYCLE_BIN_ROW_HORIZONTAL, vertical = HIG_RECYCLE_BIN_ROW_VERTICAL),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = lines.contentDescription },
        ) {
            Text(text = lines.title, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
            Text(text = lines.reasonLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(text = lines.voidTimeLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(text = lines.dependenciesLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(text = lines.restoreStatusLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        higRecycleBinRowActions(row).forEach { label ->
            MiuixTextKey(
                text = label,
                onClick = { onOpenRestore(row.voided.transactionId) },
            )
        }
    }
}
