package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import com.unifiedledger.ui.components.hig.HigActionMenu
import com.unifiedledger.ui.components.hig.HigActionMenuItem
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.recycleBinFailureText
import com.unifiedledger.ui.recycleBinRestoreAdmissible
import com.unifiedledger.ui.recycleBinRowText
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_RECYCLE_BIN_TITLE: String = "回收站"

/** The P8 body's two inline row prefixes, verbatim (the visible lines keep their own labels). */
internal const val HIG_RECYCLE_REASON_PREFIX: String = "原因："
internal const val HIG_RECYCLE_VOID_TIME_PREFIX: String = "作废时间："

/** The P8 body's own restore action word (the row's `TextButton(恢复)`). */
internal const val HIG_RECYCLE_RESTORE_ACTION: String = "恢复"

/** The §9.21 menu's title over a bin row: the transaction the actions belong to (its existing title). */
internal const val HIG_RECYCLE_MENU_TITLE_PREFIX: String = "操作 · "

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
 * The actions the §9.21 menu offers on one bin row. The P8 body offers exactly ONE action and only for
 * an admissible row ([recycleBinRestoreAdmissible] — an inadmissible row states its typed rejection
 * instead of a dead key), so this projection returns that same single action or nothing. A 彻底删除
 * action does not exist anywhere in the existing surface and is NOT added here (D-S4-3-6: 只承载既有
 * 动作，不新增).
 */
internal fun higRecycleBinRowActions(row: RecycleBinRow): List<String> = higRecycleBinActionsFor(admissible = recycleBinRestoreAdmissible(row))

/** The action list as a function of the ONE admissibility fact (pure, so the rule is asserted directly). */
internal fun higRecycleBinActionsFor(admissible: Boolean): List<String> = if (admissible) listOf(HIG_RECYCLE_RESTORE_ACTION) else emptyList()

/**
 * The §10.7 HIG face of the recycle bin: the typed read failure keeps its own copy, an empty SUCCESS
 * states the frozen empty sentence through the §9.22 empty state, and every row keeps its reason, void
 * time, dependency explanation and restore admissibility in the query's frozen order (never re-sorted),
 * with the existing 恢复 action carried by the new §9.21 row menu.
 *
 * A row's copy is one merged announcable node (the P8 C04 shape) and the menu sits OUTSIDE that node, so
 * the action stays its own target. The bin renders no amount, so this face has no mask site (D-S4-3-5
 * applies to the five amount-bearing screens).
 */
@Composable
internal fun HigRecycleBinScreen(
    state: P503AppState.RecycleBin,
    onOpenRestore: (TransactionId) -> Unit,
    onClose: (() -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        HigSmallPageHeader(title = HIG_RECYCLE_BIN_TITLE, onBack = onClose)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = tokens.spacing.s24),
        ) {
            val failure = recycleBinFailureText(state.rows)
            if (failure != null) {
                Text(
                    text = failure,
                    style = tokens.type.footnote,
                    color = tokens.negativeInk,
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                )
                return@Column
            }
            val rows = (state.rows as RecycleBinResult.Success).rows
            if (rows.isEmpty()) {
                HigEmptyState(title = RECYCLE_BIN_EMPTY_TEXT, body = "")
                return@Column
            }
            HigGroupedList(flush = true) {
                rows.forEachIndexed { index, row ->
                    HigRecycleBinRow(row = row, onOpenRestore = onOpenRestore)
                    if (index < rows.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = tokens.separator,
                            modifier = Modifier.padding(start = tokens.spacing.s16),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One bin row: the P8 body's five lines in one merged semantics node (its own sentence), then the row's
 * §9.21 menu when the read admits the action.
 */
@Composable
private fun HigRecycleBinRow(
    row: RecycleBinRow,
    onOpenRestore: (TransactionId) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val lines = higRecycleBinRowLines(row)
    val actions = higRecycleBinRowActions(row)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = lines.contentDescription },
        ) {
            Text(text = lines.title, style = tokens.type.body, color = tokens.label)
            Text(text = lines.reasonLine, style = tokens.type.footnote, color = tokens.label2)
            Text(text = lines.voidTimeLine, style = tokens.type.footnote, color = tokens.label2)
            Text(text = lines.dependenciesLine, style = tokens.type.footnote, color = tokens.label2)
            Text(text = lines.restoreStatusLine, style = tokens.type.footnote, color = tokens.label2)
        }
        HigActionMenu(
            items =
                actions.map { label ->
                    HigActionMenuItem(
                        label = label,
                        onClick = { onOpenRestore(row.voided.transactionId) },
                    )
                },
            title = HIG_RECYCLE_MENU_TITLE_PREFIX + lines.title,
        )
    }
}
