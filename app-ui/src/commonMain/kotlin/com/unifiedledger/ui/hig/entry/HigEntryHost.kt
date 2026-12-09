package com.unifiedledger.ui.hig.entry

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.unifiedledger.ui.components.hig.HIG_SHEET_PARENT_SCALE
import com.unifiedledger.ui.components.hig.HIG_SHEET_PARENT_TRANSLATE_Y
import com.unifiedledger.ui.components.hig.HigSheetScrim

/**
 * G7 (spec §9.14/§10.4/§8.1): the modal host the HIG 记账 Sheet is presented in.
 *
 * Three layers, in order: the caller's parent view (still visible context — this batch is the existing
 * P8 overview body with the carried snapshot), the `.42` scrim, and the sheet itself in [content]. The
 * parent is drawn at `scale(.93) translateY(8dp)` and takes no pointer input while the sheet is up: the
 * scrim is the hit barrier, so a tap on the gap between the sheet and the screen edge never reaches a
 * control behind it (the same shape `HigTransitionHost` uses for a pushed page).
 *
 * The parent keeps its own state across the sheet's lifetime because it is composed once, at one call
 * site, for as long as the host lives — closing the sheet restores the parent's position and scroll by
 * the existing mechanism, not by a re-read (G7).
 */
@Composable
internal fun HigEntryHost(
    modifier: Modifier = Modifier,
    parent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val translateYPx = with(density) { HIG_SHEET_PARENT_TRANSLATE_Y.toPx() }
    Box(modifier.fillMaxSize()) {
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
        }
        HigSheetScrim(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            content()
        }
    }
}
