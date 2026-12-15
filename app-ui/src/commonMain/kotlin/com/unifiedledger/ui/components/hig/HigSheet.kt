package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.HigModalBackHandler
import com.unifiedledger.ui.miuix.MIUIX_SHEET_CORNER
import com.unifiedledger.ui.theme.HigMotion
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Sheet 的顶圆角。名字与语义沿用 §9.14 的几何常量，取值改读组件库的二级 Sheet 圆角
 * （[MIUIX_SHEET_CORNER]），与搜索/日历等轻二级面保持同一条边。
 */
internal val HIG_SHEET_TOP_RADIUS: Dp = MIUIX_SHEET_CORNER

/** Medium 变体：四角同为组件库圆角，靠内缩与「无抓手、高度随内容」区分于 Large。 */
internal val HIG_SHEET_MEDIUM_TOP_RADIUS: Dp = MIUIX_SHEET_CORNER
internal val HIG_SHEET_MEDIUM_BOTTOM_RADIUS: Dp = MIUIX_SHEET_CORNER

/** §9.14 Medium 变体：四周内缩 6（几何差异之一，保留）. */
internal val HIG_SHEET_MEDIUM_INSET: Dp = 6.dp

/** §9.14 底 padding 44. */
internal val HIG_SHEET_BOTTOM_PADDING: Dp = 44.dp

/** 组件库语言的 Sheet 顶栏高度（原 §6.3 的 52 在本批换成 56）。 */
internal val HIG_SHEET_BAR_HEIGHT: Dp = 56.dp

/** 顶栏左右 padding 16. */
internal val HIG_SHEET_BAR_HORIZONTAL_PADDING: Dp = 16.dp

/** 抓取条圆角 2. */
internal val HIG_SHEET_GRABBER_RADIUS: Dp = 2.dp

/** 抓取条高 4、宽 10% 屏宽、40% 的次级色（组件库二级 Sheet 的同款抓手）. */
internal val HIG_SHEET_GRABBER_HEIGHT: Dp = 4.dp
internal const val HIG_SHEET_GRABBER_WIDTH_FRACTION: Float = 0.1f
internal const val HIG_SHEET_GRABBER_ALPHA: Float = 0.4f

/** 抓取条的顶部间距 5. */
internal val HIG_SHEET_GRABBER_TOP: Dp = 5.dp

/** 抓取条本身的总高：顶部间距 5 + 条高 4. */
internal val HIG_SHEET_GRABBER_TOTAL: Dp = HIG_SHEET_GRABBER_TOP + HIG_SHEET_GRABBER_HEIGHT

/** 正文的顶部内缩：整条顶栏的高度，正文从它下面开始（本批不让内容穿到栏下）. */
internal val HIG_SHEET_CONTENT_TOP_INSET: Dp = HIG_SHEET_GRABBER_TOTAL + HIG_SHEET_BAR_HEIGHT
internal val HIG_SHEET_MEDIUM_CONTENT_TOP_INSET: Dp = HIG_SHEET_BAR_HEIGHT

/** §7.2 Sheet 底的实色混合：主 Sheet、第二层 Sheet. */
internal const val HIG_SHEET_FILL_ALPHA: Float = 0.82f
internal const val HIG_SHEET_FILL_ALPHA_DARK: Float = 0.80f
internal const val HIG_SHEET_MEDIUM_FILL_ALPHA: Float = 0.94f

/** §9.14 scrim `rgba(0,0,0,.42)`. */
internal const val HIG_SHEET_SCRIM_ALPHA: Float = 0.42f

/** §9.14 父视图 `scale(.93) translateY(8dp)`（几何常量保留，宿主不再缩放父视图）. */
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
    /** 全宽贴底、顶圆角、底 padding 44、抓取条 + 56 顶栏. */
    Large,

    /** 四周内缩 6、四角圆角、无抓手、高度随内容；账户选择与脏关闭确认共用. */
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
 * with the second-layer Medium variant at the spec's 94% mix.
 *
 * 本批起 Sheet 面改画组件库的 `surfaceContainer`，这里保留的是 §7.2 的纯取值投影（测试与规格读数
 * 仍以它为准），容器不再把任何玻璃材质叠在它上面。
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

/**
 * 组件库语言的抓手：4dp 高、10% 宽、圆角 2、`onSurfaceVariantSummary` 40%。
 * Large 面恒画这条抓手；「这次能不能拖」由调用方决定（脏草稿只关掉手势，不改面的形状）。
 */
@Composable
private fun HigSheetGrabber() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = HIG_SHEET_GRABBER_TOP),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(HIG_SHEET_GRABBER_WIDTH_FRACTION)
                    .height(HIG_SHEET_GRABBER_HEIGHT)
                    .clip(RoundedCornerShape(HIG_SHEET_GRABBER_RADIUS))
                    .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = HIG_SHEET_GRABBER_ALPHA)),
        )
    }
}

/**
 * The §9.14 sheet container, moved to the component library's language.
 *
 * Composition: a real-colour surface clipped to the variant's shape, whose top strip is the 56dp
 * three-column bar (plus the 4dp grabber on the Large variant) and whose body is the caller's content.
 * No repo-side glass material is mounted any more: the sheet face is the themed `surfaceContainer`, the bar
 * sits on it, and no flowing rim light is painted at all — the component library's runtime rim shader
 * renders opaque black on the device this batch was checked on.
 *
 * **Drag and transition (§8.1/§9.14).** A vertical drag on the bar moves the sheet; a release past
 * `dy > 110dp` or `> 0.6 px/ms` (after the `dy > 4dp` drag start) dismisses. The dismiss and every other
 * close path first slide the sheet back down over [HigMotion.MODAL_MS] and only then run the caller's
 * callback, so the §8.1 modal exits instead of vanishing; `null` [onDragDismiss] leaves the sheet
 * undraggable (the entry sheet relies on that while its draft is dirty).
 *
 * [variant] selects the Medium geometry of §9.15 (inset 6, all-four 28 corners, no grabber, height
 * follows the content); the Large geometry fills the height its caller gives it, which is how the entry
 * sheet's scrolling body and fixed keypad get a bounded height.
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
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val shape: Shape =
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
    val exit = remember { Animatable(0f) }
    val velocityTracker = remember { VelocityTracker() }
    // §8.1 modal exit: slide out first, then run the existing close path (the event is unchanged).
    val closeAfterExit: (() -> Unit) -> Unit = { action ->
        scope.launch {
            exit.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = HigMotion.MODAL_MS, easing = HigMotion.standard),
            )
            action()
        }
    }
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
                        if (dismissed) {
                            val close = onDragDismiss
                            if (close != null) closeAfterExit(close)
                        }
                    },
                )
            }
        }
    val bodyModifier =
        when (variant) {
            HigSheetVariant.Large -> Modifier.fillMaxSize()
            HigSheetVariant.Medium -> Modifier.fillMaxWidth()
        }
    // The cancel path animates out first (see [closeAfterExit]); the null case stays a null action so
    // the bar renders no dead button.
    val cancelRequest: (() -> Unit)? =
        if (onCancel == null) {
            null
        } else {
            val action = onCancel
            { closeAfterExit(action) }
        }
    // A1: 系统返回键优先关闭最顶层 Sheet（选择器/完成弹窗），不改变下面的向导步骤、选择集或草稿。
    HigModalBackHandler(enabled = cancelRequest != null) { cancelRequest?.invoke() }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (variant == HigSheetVariant.Medium) Modifier.padding(HIG_SHEET_MEDIUM_INSET) else Modifier)
                .graphicsLayer {
                    translationY = dragOffset + exit.value * size.height
                }.clip(shape)
                .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Box(bodyModifier) {
            Box(Modifier.padding(top = contentTopInset).navigationBarsPadding()) {
                content()
            }
            Column(modifier = Modifier.fillMaxWidth().then(dragModifier)) {
                // 抓手只在拖得动的面（Large）上画：Medium 的面关得掉但不带抓手（§9.15/组件库一致）。
                if (variant == HigSheetVariant.Large) {
                    HigSheetGrabber()
                }
                HigSheetTopBar(
                    title = title,
                    cancelLabel = cancelLabel,
                    onCancel = cancelRequest,
                    confirm = confirm,
                )
            }
        }
    }
}

/**
 * 组件库语言的顶栏 56 三列：左「取消」是 `body2` + `primary` 的文字键，中标题 `title3`，右「继续」
 * 是主色 `Button`（禁用态用组件库自带的 disabled 主色）。
 * A `null` action leaves its column empty, so a caller never renders a dead button.
 */
@Composable
private fun HigSheetTopBar(
    title: String,
    cancelLabel: String,
    onCancel: (() -> Unit)?,
    confirm: HigSheetConfirm?,
) {
    val cancelAction = onCancel
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(HIG_SHEET_BAR_HEIGHT)
                .padding(horizontal = HIG_SHEET_BAR_HORIZONTAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(HIG_SHEET_BAR_HEIGHT)
                    .then(
                        cancelAction?.let { action ->
                            Modifier.clickable(role = Role.Button, onClick = action)
                        } ?: Modifier,
                    ).padding(end = HIG_SHEET_BAR_HORIZONTAL_PADDING),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (cancelAction != null) {
                Text(
                    text = cancelLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
        Box(Modifier.weight(2f), contentAlignment = Alignment.Center) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = title },
            )
        }
        Box(Modifier.weight(1f).height(HIG_SHEET_BAR_HEIGHT), contentAlignment = Alignment.CenterEnd) {
            if (confirm != null) {
                Button(
                    onClick = confirm.onClick,
                    enabled = confirm.enabled,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = confirm.label)
                }
            }
        }
    }
}

/**
 * §9.14 scrim：`rgba(0,0,0,.42)`，同时是点击屏障 —— it claims the pointer event and never consumes it,
 * so a tap on the gap between the sheet and the screen edge stops there instead of reaching the parent
 * view that is still composed underneath.
 */
@Composable
internal fun HigSheetScrim(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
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
