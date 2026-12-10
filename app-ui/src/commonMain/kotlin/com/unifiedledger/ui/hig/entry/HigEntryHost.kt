package com.unifiedledger.ui.hig.entry

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.unifiedledger.ui.components.hig.HIG_SHEET_PARENT_SCALE
import com.unifiedledger.ui.components.hig.HIG_SHEET_PARENT_TRANSLATE_Y
import com.unifiedledger.ui.components.hig.HigSheetScrim
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassBackdropProvider
import com.unifiedledger.ui.theme.glass.HigGlassLayer
import com.unifiedledger.ui.theme.glass.rememberHigGlassBackdrop

/**
 * G7 (spec §9.14/§10.4/§8.1): the modal host the HIG 记账 Sheet is presented in.
 *
 * Three layers, in order: the caller's parent view (still visible context — this batch is the existing
 * P8 overview body with the carried snapshot), the `.42` scrim, and the sheet itself in [content]. The
 * parent is drawn at `scale(.93) translateY(8dp)` and takes no pointer input while the sheet is up: the
 * scrim is the hit barrier, so a tap on the gap between the sheet and the screen edge never reaches a
 * control behind it (the same shape `HigTransitionHost` uses for a pushed page).
 *
 * **Parentless variant (D-S4-1-3 r1; registered §9.14 residual).** A draft started from the HIG result
 * face replaces that face instead of being pushed over an overview, so the host has NO parent page to
 * shrink — §9.14's `.93` parent view has nothing to render. Rather than inventing a fake page, the
 * [parent] slot stays empty (`null` = no invented surface), the §7.2 page base is painted as the
 * background the scrim dims, and the sheet keeps its own safe-area handling (`HigSheet` applies the
 * navigation-bar inset and the §9.14 44 bottom padding), so the parentless sheet sits exactly where
 * the parented one does and never crashes on the missing layer.
 *
 * **Glass (F1/F6).** The host is where "what is behind the sheet" becomes a real sample: the parent and
 * the scrim register as one layer ([HigGlassLayer]) and the handle is published with
 * [HigGlassBackdropProvider] for everything above it. The sheet body's §7.2 filter (`HigSheetFillSurface`)
 * samples that layer, so the body blurs the page rather than flat-colouring itself. Nothing here is a
 * §7.4 mount point — the mounts are the surfaces that frame their content.
 *
 * **Modal entrance (§8.1).** The sheet slot slides in from `translateY(100%)` over
 * [HigMotion.MODAL_MS] with the standard curve; the sheet's own container plays the matching exit before
 * it runs the caller's close path (`HigSheet`). The parent's displacement during a predictive gesture
 * stays a registered residual: `commonMain` cannot make the platform route Back to the sheet first.
 */
@Composable
internal fun HigEntryHost(
    modifier: Modifier = Modifier,
    parent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val tokens = LocalUiTokens.current
    val translateYPx = with(density) { HIG_SHEET_PARENT_TRANSLATE_Y.toPx() }
    val backdrop = rememberHigGlassBackdrop()
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = HigMotion.MODAL_MS, easing = HigMotion.standard),
        )
    }
    Box(modifier.fillMaxSize()) {
        HigGlassBackdropProvider(backdrop = backdrop) {
            // The layer: the page behind the sheet INCLUDING its scrim, so the sheet body's blur shows
            // the dimmed page (a layer without the scrim would make the sheet look brighter than the
            // page it covers).
            HigGlassLayer(backdrop = backdrop, modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                    if (parent != null) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = HIG_SHEET_PARENT_SCALE
                                        scaleY = HIG_SHEET_PARENT_SCALE
                                        translationY = translateYPx
                                    },
                        ) {
                            parent()
                        }
                    } else {
                        // Parentless variant: the §7.2 page base stands in for the page the sheet
                        // replaced. It is a single flat token surface — no invented controls, no
                        // fabricated overview — and it is exactly what the scrim dims.
                        Box(Modifier.fillMaxSize().background(tokens.grouped))
                    }
                    HigSheetScrim(Modifier.fillMaxSize())
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = (1f - entrance.value) * size.height },
                contentAlignment = Alignment.BottomCenter,
            ) {
                content()
            }
        }
    }
}
