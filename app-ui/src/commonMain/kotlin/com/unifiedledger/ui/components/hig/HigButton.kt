package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiTokens

/**
 * The five §9.13 button variants. The pair each one paints is [higButtonFill]/[higButtonInk]; a
 * screen picks the variant, never a colour (§15: `tintFill` is the filled-button role and is not
 * interchangeable with the M3 `primary` readability role).
 */
enum class HigButtonVariant {
    /** 主操作：`tintFill` 底 + 白字. */
    Filled,

    /** 次操作：`tint 15%` 底 + `tintInk` 字. */
    Tinted,

    /** 中性：`fill2` 底 + `label` 字. */
    Gray,

    /** 纯文字：无底 + `tintInk` 字. */
    Plain,

    /** 破坏性：`negative 15%` 底 + `negativeInk` 字. */
    Destructive,
}

/** The three §9.13 button sizes (large 50 / medium 34 / small 28) with their own hit-area expansion. */
enum class HigButtonSize {
    /** 大 50 / 圆角 25 / padding `0 20` / `headline`. */
    Large,

    /** 中 34 / 圆角 17 / padding `0 14` / `15-20/400`；命中区外扩 5. */
    Medium,

    /** 小 28 / 圆角 14 / padding `0 10` / `13-16/400`；命中区外扩 8. */
    Small,
}

/** §9.13 禁用 `opacity .4`. */
internal const val HIG_BUTTON_DISABLED_OPACITY: Float = 0.4f

/** §9.13 小号字高 `13-16`（§5 的 `footnote` 是 13/18，故这里只在组件内覆盖行高，不动全局槽位）. */
private const val HIG_BUTTON_SMALL_FONT_SIZE_SP = 13
private const val HIG_BUTTON_SMALL_LINE_HEIGHT_SP = 16

/** §9.13 的 `tint 15%` 与 `negative 15%` 混色比例. */
internal const val HIG_BUTTON_TINTED_ALPHA: Float = 0.15f
internal const val HIG_BUTTON_DESTRUCTIVE_ALPHA: Float = 0.15f

/** §9.13 filled 变体的白字（规格值，不是 token 角色）. */
private val HIG_BUTTON_FILLED_INK: Color = Color.White

/**
 * The §9.13 button: five variants × three sizes, a hit area that is never smaller than the platform
 * minimum, and one text role per size taken from the token layer (large `headline`, medium `subhead`,
 * small `footnote` — the §5 roles whose size/line-height/weight columns are the table's `17/22/600`,
 * `15/20/400` and `13/18/400`).
 *
 * The visible capsule and the touch target are two boxes on purpose: the outer one is at least
 * [com.unifiedledger.ui.theme.UiSizes.touchLowerBound] tall, the inner one carries the painted
 * 50/34/28 surface, so a medium or small button reaches the minimum without looking like a large one
 * (§6.3: 中号外扩 5、小号外扩 8). A disabled button keeps its place and drops the WHOLE visible box to
 * `opacity .4` — the §9.13 disabled state is one layer over the capsule and its ink together (P3-10),
 * not a re-tinted label. It is inert (no click) and publishes the disabled state to accessibility
 * services, so a key that is not available announces itself as disabled instead of as a plain label.
 */
@Composable
fun HigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: HigButtonVariant = HigButtonVariant.Filled,
    size: HigButtonSize = HigButtonSize.Large,
    enabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    val visualHeight = higButtonVisualHeight(size, tokens)
    val hitHeight = maxOf(visualHeight, tokens.sizes.touchLowerBound)
    val fill = higButtonFill(tokens, variant)
    Box(
        modifier =
            modifier
                .defaultMinSize(minHeight = hitHeight)
                .then(
                    if (enabled) {
                        Modifier.clickable(onClickLabel = text, onClick = onClick)
                    } else {
                        // r1 P2-2: a disabled key publishes the disabled state too (the P8 Material
                        // button it replaces announced it); the visual box is untouched.
                        Modifier.semantics { disabled() }
                    },
                ).semantics(mergeDescendants = true) { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .alpha(if (enabled) 1f else HIG_BUTTON_DISABLED_OPACITY)
                    .clip(RoundedCornerShape(higButtonRadius(size)))
                    .then(if (fill == Color.Transparent) Modifier else Modifier.background(fill))
                    .height(visualHeight)
                    .padding(horizontal = higButtonHorizontalPadding(size)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = higButtonTextStyle(tokens, size),
                color = higButtonInk(tokens, variant),
                maxLines = 1,
            )
        }
    }
}

/** The §9.13 fill of [variant] (`Color.Transparent` for the plain variant). */
internal fun higButtonFill(
    tokens: UiTokens,
    variant: HigButtonVariant,
): Color =
    when (variant) {
        HigButtonVariant.Filled -> tokens.tintFill
        HigButtonVariant.Tinted -> tokens.tint.copy(alpha = HIG_BUTTON_TINTED_ALPHA)
        HigButtonVariant.Gray -> tokens.fill2
        HigButtonVariant.Plain -> Color.Transparent
        HigButtonVariant.Destructive -> tokens.negative.copy(alpha = HIG_BUTTON_DESTRUCTIVE_ALPHA)
    }

/** The §9.13 label colour of [variant]. */
internal fun higButtonInk(
    tokens: UiTokens,
    variant: HigButtonVariant,
): Color =
    when (variant) {
        HigButtonVariant.Filled -> HIG_BUTTON_FILLED_INK
        HigButtonVariant.Tinted, HigButtonVariant.Plain -> tokens.tintInk
        HigButtonVariant.Gray -> tokens.label
        HigButtonVariant.Destructive -> tokens.negativeInk
    }

/** §6.3 按钮高：大 50 / 中 34 / 小 28. */
internal fun higButtonVisualHeight(
    size: HigButtonSize,
    tokens: UiTokens,
): Dp =
    when (size) {
        HigButtonSize.Large -> tokens.sizes.buttonLarge
        HigButtonSize.Medium -> tokens.sizes.buttonMedium
        HigButtonSize.Small -> tokens.sizes.buttonSmall
    }

/** §9.13 圆角：大 25 / 中 17 / 小 14. */
internal fun higButtonRadius(size: HigButtonSize): Dp =
    when (size) {
        HigButtonSize.Large -> 25.dp
        HigButtonSize.Medium -> 17.dp
        HigButtonSize.Small -> 14.dp
    }

/** §9.13 左右内边距：大 `0 20` / 中 `0 14` / 小 `0 10`. */
internal fun higButtonHorizontalPadding(size: HigButtonSize): Dp =
    when (size) {
        HigButtonSize.Large -> 20.dp
        HigButtonSize.Medium -> 14.dp
        HigButtonSize.Small -> 10.dp
    }

/** §9.13 字号角色：大 `headline` / 中 `subhead` / 小 `13-16/400`（组件内覆盖行高，§5 槽位不动）. */
internal fun higButtonTextStyle(
    tokens: UiTokens,
    size: HigButtonSize,
): TextStyle =
    when (size) {
        HigButtonSize.Large -> tokens.type.headline
        HigButtonSize.Medium -> tokens.type.subhead
        HigButtonSize.Small ->
            tokens.type.footnote.copy(
                fontSize = HIG_BUTTON_SMALL_FONT_SIZE_SP.sp,
                lineHeight = HIG_BUTTON_SMALL_LINE_HEIGHT_SP.sp,
            )
    }
