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
import com.unifiedledger.ui.components.hig.HigSheetScrim
import com.unifiedledger.ui.theme.HigMotion
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * G7 (spec §9.14/§10.4/§8.1): the modal host the HIG 记账 Sheet is presented in.
 *
 * Three layers, in order: the caller's parent view (the page the sheet opens over), the `.42` scrim,
 * and the sheet itself in [content]. The parent stays at its own size — the component library's sheet
 * language dims the page instead of shrinking it — and takes no pointer input while the sheet is up:
 * the scrim is the hit barrier, so a tap on the gap between the sheet and the screen edge never reaches
 * a control behind it (the same shape `HigTransitionHost` uses for a pushed page).
 *
 * **Parentless variant (D-S4-1-3 r1; registered §9.14 residual).** A draft started from the HIG result
 * face replaces that face instead of being pushed over an overview, so the host has NO parent page to
 * dim — §9.14's parent slot has nothing to render. Rather than inventing a fake page, the [parent] slot
 * stays empty (`null` = no invented surface), the themed page base (`surface`) is painted as the
 * background the scrim dims, and the sheet keeps its own safe-area handling (`HigSheet` applies the
 * navigation-bar inset and the §9.14 44 bottom padding), so the parentless sheet sits exactly where the
 * parented one does and never crashes on the missing layer.
 *
 * **Entrance (§8.1, component library language).** The sheet slot slides in from `translateY(100%)`
 * over [HigMotion.MODAL_MS] with the standard curve while the scrim fades from 0 to `.42`: the parent
 * page darkens under a moving sheet instead of the sheet appearing over a pre-dimmed page. The sheet's
 * own container plays the matching exit before it runs the caller's close path (`HigSheet`). The
 * parent's displacement during a predictive gesture stays a registered residual: `commonMain` cannot
 * make the platform route Back to the sheet first.
 */
@Composable
internal fun HigEntryHost(
    modifier: Modifier = Modifier,
    parent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = HigMotion.MODAL_MS, easing = HigMotion.standard),
        )
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (parent != null) {
                parent()
            } else {
                // Parentless variant: the component library's page base stands in for the page the
                // sheet replaced. It is a single flat themed surface — no invented controls, no
                // fabricated overview — and it is exactly what the scrim dims.
                Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = entrance.value },
            ) {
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
