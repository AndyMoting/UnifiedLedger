package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassBackdropSource
import com.unifiedledger.ui.theme.glass.HigGlassMaterial
import com.unifiedledger.ui.theme.glass.HigGlassSurface
import com.unifiedledger.ui.theme.glass.HigGlassSurfaceKind
import com.unifiedledger.ui.theme.glass.rememberHigGlassBackdrop

/** §9.14 的大号 Sheet 顶圆角 38. */
internal val HIG_SHEET_TOP_RADIUS: Dp = 38.dp

/** §9.14 Medium 变体：圆角 `34 34 58 58`. */
internal val HIG_SHEET_MEDIUM_TOP_RADIUS: Dp = 34.dp
internal val HIG_SHEET_MEDIUM_BOTTOM_RADIUS: Dp = 58.dp

/** §9.14 Medium 变体：四周内缩 6. */
internal val HIG_SHEET_MEDIUM_INSET: Dp = 6.dp

/** §9.14 底 padding 44. */
internal val HIG_SHEET_BOTTOM_PADDING: Dp = 44.dp

/** §6.3 Sheet 顶栏 52. */
internal val HIG_SHEET_BAR_HEIGHT: Dp = 52.dp

/** §6.3 顶栏左右 padding 16. */
internal val HIG_SHEET_BAR_HORIZONTAL_PADDING: Dp = 16.dp

/** §7.3 挂载点参数：主 Sheet bezel 16（柔和材质的折射高度取 `min(16, 顶圆角)`）. */
internal val HIG_SHEET_BEZEL: Dp = 16.dp

/** 抓取条本身的总高：顶部间距 5 + 条高 4（§6.3）。 */
internal val HIG_SHEET_GRABBER_TOTAL: Dp = 9.dp

/** 正文的顶部内缩：整条顶栏的高度，正文从它下面开始（本批不让内容穿到栏下）. */
internal val HIG_SHEET_CONTENT_TOP_INSET: Dp = HIG_SHEET_GRABBER_TOTAL + HIG_SHEET_BAR_HEIGHT
internal val HIG_SHEET_MEDIUM_CONTENT_TOP_INSET: Dp = HIG_SHEET_BAR_HEIGHT

/** §7.2 Sheet 底的实色混合：主 Sheet、第二层 Sheet. */
internal const val HIG_SHEET_FILL_ALPHA: Float = 0.82f
internal const val HIG_SHEET_FILL_ALPHA_DARK: Float = 0.80f
internal const val HIG_SHEET_MEDIUM_FILL_ALPHA: Float = 0.94f

/** §9.14 scrim `rgba(0,0,0,.42)`. */
internal const val HIG_SHEET_SCRIM_ALPHA: Float = 0.42f

/** §9.14 父视图 `scale(.93) translateY(8dp)`. */
internal const val HIG_SHEET_PARENT_SCALE: Float = 0.93f
internal val HIG_SHEET_PARENT_TRANSLATE_Y: Dp = 8.dp

/** §9.14 `dy > 4` 才算拖动. */
internal const val HIG_SHEET_DRAG_START_DP: Float = 4f

/** §9.14 下拉关闭阈值 `dy > 110dp`. */
internal const val HIG_SHEET_DISMISS_DP: Float = 110f

/** §9.14 速度阈值 `> 0.6 px/ms`. */
internal const val HIG_SHEET_DISMISS_VELOCITY_PX_PER_MS: Float = 0.6f

/** §9.14 scrim 的基色（规格只给不透明度，此处借纯黑）. */
internal val HIG_SHEET_SCRIM_INK: Color = Color.Black

/** §7.2 Sheet 底的浅色基数. */
private val HIG_SHEET_FILL_LIGHT: Color = Color(0xFFFFFFFF)

/** §7.2 Sheet 底的深色基数. */
private val HIG_SHEET_FILL_DARK: Color = Color(0xFF1A1A1A)

/** The two §9.14 geometries: the full-height sheet and the inset Medium variant (§9.15). */
internal enum class HigSheetVariant {
    /** 全宽贴底、顶圆角 38、底 padding 44、抓取条 + 52 顶栏. */
    Large,

    /** 四周内缩 6、圆角 `34 34 58 58`；账户选择与脏关闭确认共用. */
    Medium,
}

/** §9.14 顶栏右列的主按钮：filled 小号，禁用由调用方决定. */
internal data class HigSheetConfirm(
    val label: String,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

/**
 * The §7.2 Sheet fill at one appearance: `rgba(255,255,255,.82)` light / `rgba(26,26,26,.80)` dark,
 * with the second-layer Medium variant at the spec's 94% mix. Pure, so the surface and the tests read
 * one decision. The Sheet's own blur and saturation (§7.2 `12px × blurScale` + `saturate(180%)`) are
 * NOT painted here: §7.4 sanctions exactly four glass mounts and a sheet body that blurred itself
 * would be a fifth (D-S3-8), so the body is the flat fill and the sanctioned glass is the top bar.
 */
internal fun higSheetFill(
    dark: Boolean,
    variant: HigSheetVariant = HigSheetVariant.Large,
): Color {
    val base = if (dark) HIG_SHEET_FILL_DARK else HIG_SHEET_FILL_LIGHT
    val alpha =
        when (variant) {
            HigSheetVariant.Large -> if (dark) HIG_SHEET_FILL_ALPHA_DARK else HIG_SHEET_FILL_ALPHA
            HigSheetVariant.Medium -> HIG_SHEET_MEDIUM_FILL_ALPHA
        }
    return base.copy(alpha = alpha)
}

/** The drag distance of [dragPx] in dp at [density] px per dp; a non-positive density reads as zero. */
internal fun higSheetDragDistanceDp(
    dragPx: Float,
    density: Float,
): Float = if (density <= 0f) 0f else dragPx / density

/** §9.14 `dy > 4` 才算拖动：below the threshold the gesture is a tap on the bar, not a dismiss. */
internal fun higSheetIsDrag(
    dragPx: Float,
    density: Float,
): Boolean = higSheetDragDistanceDp(dragPx, density) > HIG_SHEET_DRAG_START_DP

/** §9.14 下拉关闭：`dy > 110dp` 或速度 `> 0.6 px/ms` 触发关闭. */
internal fun higSheetDismissByDrag(
    dragPx: Float,
    velocityPxPerMs: Float,
    density: Float,
): Boolean = higSheetDragDistanceDp(dragPx, density) > HIG_SHEET_DISMISS_DP || velocityPxPerMs > HIG_SHEET_DISMISS_VELOCITY_PX_PER_MS

/** §9.14 抓取条：58×4、圆角 2、`fill1`、顶部间距 5. */
@Composable
private fun HigSheetGrabber() {
    val tokens = LocalUiTokens.current
    Box(Modifier.fillMaxWidth().padding(top = tokens.sizes.grabberTop), contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier
                    .width(tokens.sizes.grabberWidth)
                    .height(tokens.sizes.grabberHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tokens.fill1),
        )
    }
}

/**
 * The §9.14 sheet container — the third of §7.4's four glass mounts (D-S3-8).
 *
 * Composition: a surface of the §7.2 sheet fill clipped to the variant's shape, whose top strip is the
 * mount itself ([HigSheetGrabber] plus the 52dp three-column bar) and whose body is the caller's
 * content. The bar is a [HigGlassSurface] of the `Soft` material at the sheet's bezel (16), with
 * `minCornerRadius` clamped to the variant's TOP radius (38 large / 34 medium), so the refraction
 * height never exceeds the corner it sits in.
 *
 * **Sampling (§7.3/D-306).** The [HigGlassBackdropSource] wraps the sheet's own body — its fill and
 * the content — and the bar is composed as its SIBLING above it, so a bar can never sample its own
 * labels. The content starts below the bar ([HIG_SHEET_CONTENT_TOP_INSET]); letting it scroll under
 * the bar is the same refinement S2 registered for the shell's top bar and is not attempted here.
 *
 * **Drag to dismiss (§9.14).** [onDragDismiss] arms the gesture: a vertical drag on the bar moves the
 * sheet, and a release past `dy > 110dp` or `> 0.6 px/ms` dismisses. `dy ≤ 4dp` is not a drag, so a
 * tap on the bar is never a dismiss. `null` leaves the sheet undraggable — a caller that must not lose
 * typed content simply passes nothing.
 *
 * [variant] selects the Medium geometry of §9.15 (inset 6, `34 34 58 58`, no grabber, height follows
 * the content); the Large geometry fills the height its caller gives it, which is how the entry sheet's
 * scrolling body and fixed keypad get a bounded height.
 */
@Composable
internal fun HigSheet(
    title: String,
    modifier: Modifier = Modifier,
    variant: HigSheetVariant = HigSheetVariant.Large,
    cancelLabel: String = "取消",
    onCancel: (() -> Unit)? = null,
    confirm: HigSheetConfirm? = null,
    onDragDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val density = LocalDensity.current.density
    val backdrop = rememberHigGlassBackdrop()
    val topRadius =
        when (variant) {
            HigSheetVariant.Large -> HIG_SHEET_TOP_RADIUS
            HigSheetVariant.Medium -> HIG_SHEET_MEDIUM_TOP_RADIUS
        }
    val shape =
        when (variant) {
            HigSheetVariant.Large ->
                RoundedCornerShape(topStart = HIG_SHEET_TOP_RADIUS, topEnd = HIG_SHEET_TOP_RADIUS)
            HigSheetVariant.Medium ->
                RoundedCornerShape(
                    topStart = HIG_SHEET_MEDIUM_TOP_RADIUS,
                    topEnd = HIG_SHEET_MEDIUM_TOP_RADIUS,
                    bottomEnd = HIG_SHEET_MEDIUM_BOTTOM_RADIUS,
                    bottomStart = HIG_SHEET_MEDIUM_BOTTOM_RADIUS,
                )
        }
    val contentTopInset =
        when (variant) {
            HigSheetVariant.Large -> HIG_SHEET_CONTENT_TOP_INSET
            HigSheetVariant.Medium -> HIG_SHEET_MEDIUM_CONTENT_TOP_INSET
        }
    var dragOffset by remember { mutableStateOf(0f) }
    val velocityTracker = remember { VelocityTracker() }
    val dragModifier =
        if (onDragDismiss == null) {
            Modifier
        } else {
            Modifier.pointerInput(onDragDismiss, density) {
                detectVerticalDragGestures(
                    onDragStart = {
                        dragOffset = 0f
                        velocityTracker.resetTracking()
                    },
                    onVerticalDrag = { change, amount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        dragOffset += amount
                    },
                    onDragCancel = { dragOffset = 0f },
                    onDragEnd = {
                        val velocityPxPerS = velocityTracker.calculateVelocity().y
                        // §9.14: `dy > 4` 才算拖动，之后 `dy > 110dp` 或速度 `> 0.6 px/ms` 触发关闭.
                        val dismissed =
                            higSheetIsDrag(dragOffset, density) &&
                                higSheetDismissByDrag(dragOffset, velocityPxPerS / 1000f, density)
                        dragOffset = 0f
                        if (dismissed) onDragDismiss?.invoke()
                    },
                )
            }
        }
    val bodyModifier =
        when (variant) {
            HigSheetVariant.Large -> Modifier.fillMaxSize()
            HigSheetVariant.Medium -> Modifier.fillMaxWidth()
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (variant == HigSheetVariant.Medium) Modifier.padding(HIG_SHEET_MEDIUM_INSET) else Modifier)
                .graphicsLayer { translationY = dragOffset }
                .clip(shape),
    ) {
        HigGlassBackdropSource(backdrop = backdrop, modifier = bodyModifier) {
            Box(bodyModifier) {
                Box(Modifier.matchParentSize().background(higSheetFill(tokens.dark, variant), shape))
                Box(Modifier.padding(top = contentTopInset)) {
                    content()
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth().then(dragModifier)) {
            HigGlassSurface(
                level = tokens.glassLevel,
                material = HigGlassMaterial.Soft,
                minCornerRadius = minOf(topRadius, HIG_SHEET_BEZEL),
                surface = HigGlassSurfaceKind.Sheet,
                shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (variant == HigSheetVariant.Large) {
                    HigSheetGrabber()
                }
                HigSheetTopBar(
                    title = title,
                    cancelLabel = cancelLabel,
                    onCancel = onCancel,
                    confirm = confirm,
                )
            }
        }
    }
}

/**
 * §9.14 顶栏 52 三列：左「取消」（plain 中号）、中标题（`headline`）、右主按钮（filled 小号）.
 * A `null` action leaves its column empty, so a caller never renders a dead button.
 */
@Composable
private fun HigSheetTopBar(
    title: String,
    cancelLabel: String,
    onCancel: (() -> Unit)?,
    confirm: HigSheetConfirm?,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(HIG_SHEET_BAR_HEIGHT)
                .padding(horizontal = HIG_SHEET_BAR_HORIZONTAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.heightIn(min = HIG_SHEET_BAR_HEIGHT).padding(end = tokens.spacing.s4), contentAlignment = Alignment.CenterStart) {
            if (onCancel != null) {
                HigButton(
                    text = cancelLabel,
                    onClick = onCancel,
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Medium,
                )
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = title,
                style = tokens.type.headline,
                color = tokens.label,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = title },
            )
        }
        Box(Modifier.heightIn(min = HIG_SHEET_BAR_HEIGHT), contentAlignment = Alignment.CenterEnd) {
            if (confirm != null) {
                HigButton(
                    text = confirm.label,
                    onClick = confirm.onClick,
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Small,
                    enabled = confirm.enabled,
                )
            }
        }
    }
}

/**
 * §9.14 scrim：`rgba(0,0,0,.42)`，同时是点击屏障 —— it claims the pointer event and never consumes it,
 * so a tap on the gap between the sheet and the screen edge stops there instead of reaching the parent
 * view that is still composed (and scaled) underneath.
 */
@Composable
internal fun HigSheetScrim(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(HIG_SHEET_SCRIM_INK.copy(alpha = HIG_SHEET_SCRIM_ALPHA))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
    )
}
