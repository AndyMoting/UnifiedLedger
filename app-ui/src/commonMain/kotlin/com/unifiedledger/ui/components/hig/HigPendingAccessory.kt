package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 底部 accessory：高 44、圆角 22、左 16、右 88、底 101、padding `0 14`. */
private val HIG_ACCESSORY_HEIGHT = 44.dp
private val HIG_ACCESSORY_RADIUS = 22.dp
private val HIG_ACCESSORY_START_MARGIN = 16.dp
private val HIG_ACCESSORY_END_MARGIN = 88.dp
private val HIG_ACCESSORY_BOTTOM_MARGIN = 101.dp
private val HIG_ACCESSORY_HORIZONTAL_PADDING = 14.dp

/** §9.4 的 `i-info` 17 与右侧「查看」600 字重. */
private val HIG_ACCESSORY_ICON = 17.dp
private val HIG_ACCESSORY_ACTION_WEIGHT = FontWeight.SemiBold

/** §9.4 的查看文案（既有核对队列入口文案同源）. */
internal const val HIG_ACCESSORY_ACTION_LABEL: String = "查看"

/**
 * The §9.4 bottom accessory: the count of transactions still awaiting reconciliation, as one 44dp
 * rounded bar hanging above the Tab bar. Shape: 44 high, radius 22, inset 16 from the start and 88
 * from the end (it must clear the FAB), 101 from the bottom, `0 14` padding, an `i-info` glyph at 17
 * and the §9.4 `N 笔待核对` copy with the `查看` action in `tintInk` 600.
 *
 * Visibility is the CALLER's decision (D-S2-9): the shell passes the Miuix shell
 * so `null` and `0` render nothing at all — the "opacity 0" equivalent of §9.4 is not painting the bar.
 * The count's real source is the reconciliation queue's read surface (S3); this slice ships the
 * component and the shell's null-safe slot only, so no fabricated count can ever reach it.
 *
 * Surface: the flat token face (`grouped2` fill, 1dp `separatorOpaque` hairline). §9.4 calls the
 * accessory a glass mount, but §7.4's authoritative mount list has exactly four and does not include
 * it, and D-S2-7 mounts glass at the toolbar and the Tab bar only in this slice, so the accessory is
 * registered rather than pre-built as a half-wired fifth mount point.
 */
@Composable
fun HigPendingAccessory(
    count: Int,
    modifier: Modifier = Modifier,
    bottomMargin: Dp = HIG_ACCESSORY_BOTTOM_MARGIN,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_ACCESSORY_RADIUS)
    val label = higPendingAccessoryText(count)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = HIG_ACCESSORY_START_MARGIN,
                    end = HIG_ACCESSORY_END_MARGIN,
                    bottom = bottomMargin,
                ).height(HIG_ACCESSORY_HEIGHT)
                .background(tokens.grouped2, shape)
                .border(1.dp, tokens.separatorOpaque, shape)
                .padding(horizontal = HIG_ACCESSORY_HORIZONTAL_PADDING)
                .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = HigIcons.info,
            contentDescription = null,
            tint = tokens.label2,
            modifier = Modifier.size(HIG_ACCESSORY_ICON),
        )
        Box(Modifier.size(tokens.spacing.s8))
        Text(
            text = label,
            style = tokens.type.footnote,
            color = tokens.label,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = HIG_ACCESSORY_ACTION_LABEL,
            style = tokens.type.footnote.copy(fontWeight = HIG_ACCESSORY_ACTION_WEIGHT),
            color = tokens.tintInk,
            maxLines = 1,
        )
    }
}

/** §9.4 的 `N 笔待核对` 文案（可见文本与朗读同源）. */
internal fun higPendingAccessoryText(count: Int): String = "$count 笔待核对"
