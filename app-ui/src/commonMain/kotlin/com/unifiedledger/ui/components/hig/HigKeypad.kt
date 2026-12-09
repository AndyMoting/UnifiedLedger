package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 数字键盘：3 列、gap 8、padding `12 16 0`、键高 46、圆角 12. */
internal val HIG_KEYPAD_GAP = 8.dp
internal val HIG_KEYPAD_HORIZONTAL_PADDING = 16.dp
internal val HIG_KEYPAD_TOP_PADDING = 12.dp
internal val HIG_KEYPAD_KEY_HEIGHT = 46.dp
internal val HIG_KEYPAD_KEY_RADIUS = 12.dp

/** §9.22 数字 `20/600`. */
internal const val HIG_KEYPAD_DIGIT_SIZE_SP = 20
internal val HIG_KEYPAD_DIGIT_WEIGHT: FontWeight = FontWeight.SemiBold

/** §9.22 退格用 22dp 图标. */
internal val HIG_KEYPAD_ICON_SIZE = 22.dp

/** §9.20 图标描边 1.8、round cap/join. */
internal const val HIG_KEYPAD_ICON_STROKE_DP = 1.8f

/** §8.1 按压反馈 `scale(.96)`；规格未给时长，取 120ms 与标准曲线。 */
internal const val HIG_KEYPAD_PRESS_SCALE = 0.96f
internal const val HIG_KEYPAD_PRESS_MS = 120

/** §9.22 退格键的朗读文案（该节的原词；图标本身没有可见文字，描述与语义同源）. */
internal const val HIG_KEYPAD_BACKSPACE_DESCRIPTION = "退格"

/** §9.22 小数点键的可见字符与朗读文案相同. */
internal const val HIG_KEYPAD_DECIMAL_LABEL: String = "."

/** §9.22 键序：三列 `1-9` 之后是 `.` / `0` / `退格`. */
internal val HIG_KEYPAD_DIGIT_ROWS: List<List<Char>> =
    listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
    )

/**
 * The §9.22 numeric keypad the HIG entry sheet types amounts with (D-S3-3): three equal columns of
 * `fill3` 46dp keys with a 12dp radius, gap 8 and the sheet's `12 16 0` padding, digits in the `20/600`
 * role, a self-drawn 22dp backspace glyph and a decimal point.
 *
 * Pressing a key paints `fill2` and drops the key to `.96` over 120ms (§8.1's press feedback; the spec
 * gives the value, not the duration). Each key's announcement is its own visible label — `退格` for the
 * glyph-only key (§9.22's own word) — so the semantics tree carries no extra copy.
 *
 * The keypad never touches the draft: it reports one character at a time and the sheet's amount
 * accumulator owns the typed shape, which the existing amount validation then gates (D-S3-3).
 */
@Composable
internal fun HigKeypad(
    onDigit: (Char) -> Unit,
    onDecimalPoint: () -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = HIG_KEYPAD_HORIZONTAL_PADDING,
                    end = HIG_KEYPAD_HORIZONTAL_PADDING,
                    top = HIG_KEYPAD_TOP_PADDING,
                ),
        verticalArrangement = Arrangement.spacedBy(HIG_KEYPAD_GAP),
    ) {
        HIG_KEYPAD_DIGIT_ROWS.forEach { digits ->
            Row(horizontalArrangement = Arrangement.spacedBy(HIG_KEYPAD_GAP)) {
                digits.forEach { digit ->
                    HigKeypadKey(
                        label = digit.toString(),
                        onPress = { onDigit(digit) },
                        modifier = Modifier.weight(1f),
                        glyph = null,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(HIG_KEYPAD_GAP)) {
            HigKeypadKey(
                label = HIG_KEYPAD_DECIMAL_LABEL,
                onPress = onDecimalPoint,
                modifier = Modifier.weight(1f),
                glyph = null,
            )
            HigKeypadKey(
                label = "0",
                onPress = { onDigit('0') },
                modifier = Modifier.weight(1f),
                glyph = null,
            )
            HigKeypadKey(
                label = HIG_KEYPAD_BACKSPACE_DESCRIPTION,
                onPress = onBackspace,
                modifier = Modifier.weight(1f),
                glyph = HigKeypadGlyph.Backspace,
            )
        }
    }
}

/** The two things a key can paint: its visible label, or a self-drawn glyph instead of one. */
private enum class HigKeypadGlyph { Backspace, }

/**
 * The one key shape: `fill3` rounded rect, a 20/600 label (or the backspace glyph in `label`),
 * `fill2` + `.96` while pressed.
 */
@Composable
private fun HigKeypadKey(
    label: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: HigKeypadGlyph?,
) {
    val tokens = LocalUiTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) HIG_KEYPAD_PRESS_SCALE else 1f,
        animationSpec = tween(durationMillis = HIG_KEYPAD_PRESS_MS, easing = HigMotion.standard),
        label = "higKeypadPress",
    )
    Box(
        modifier =
            modifier
                .height(HIG_KEYPAD_KEY_HEIGHT)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(RoundedCornerShape(HIG_KEYPAD_KEY_RADIUS))
                .background(if (pressed) tokens.fill2 else tokens.fill3)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onPress,
                ).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        when (glyph) {
            HigKeypadGlyph.Backspace -> HigBackspaceGlyph(tint = tokens.label)
            null ->
                Text(
                    text = label,
                    style =
                        tokens.type.body.copy(
                            fontSize = HIG_KEYPAD_DIGIT_SIZE_SP.sp,
                            fontWeight = HIG_KEYPAD_DIGIT_WEIGHT,
                        ),
                    color = tokens.label,
                    maxLines = 1,
                )
        }
    }
}

/**
 * §9.22/§9.20: the backspace glyph, self-drawn in a 22dp box at the 1.8dp stroke with round cap and
 * join — the icon set carries no `delete` symbol and §9.20 freezes the set, so the one remaining glyph
 * is drawn here instead of adding a member to it.
 */
@Composable
private fun HigBackspaceGlyph(tint: Color) {
    Canvas(Modifier.size(HIG_KEYPAD_ICON_SIZE)) {
        val stroke = HIG_KEYPAD_ICON_STROKE_DP.dp.toPx()
        val width = size.width
        val height = size.height
        val body =
            Path().apply {
                moveTo(width * 0.06f, height * 0.5f)
                lineTo(width * 0.34f, height * 0.16f)
                lineTo(width * 0.94f, height * 0.16f)
                lineTo(width * 0.94f, height * 0.84f)
                lineTo(width * 0.34f, height * 0.84f)
                close()
            }
        drawPath(
            path = body,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = tint,
            start = Offset(width * 0.50f, height * 0.36f),
            end = Offset(width * 0.74f, height * 0.64f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(width * 0.74f, height * 0.36f),
            end = Offset(width * 0.50f, height * 0.64f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
