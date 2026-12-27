package com.unifiedledger.ui.shell

import androidx.compose.ui.graphics.Color
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.readableInk
import ui.feice.mochi.effect.glass.MochiGlassContent

/** Approximate composited tone of a Warm Paper glass surface used for contrast validation. */
internal fun quietGlassSurfaceTone(dark: Boolean): Color = if (dark) Color(0xFF24231F) else Color(0xFFFAF9F5)

/**
 * Glass chrome is only allowed on the iOS preset and only when an active backdrop has been
 * recorded by an ancestor. Every other combination falls back to the solid Mochi control.
 */
internal fun shouldUseGlassSurface(
    preset: UiStylePreset,
    hasBackdrop: Boolean,
): Boolean = isIosLiquidGlassEnabled(preset) && hasBackdrop

/** Primary glass ink validated to WCAG AA against the composited glass surface tone. */
internal fun quietGlassLabelTint(
    dark: Boolean,
    ink: Color,
    surface: Color = quietGlassSurfaceTone(dark),
): Color = readableInk(MochiGlassContent.label(dark), ink, listOf(surface))

/** Secondary glass ink validated to WCAG AA against the composited glass surface tone. */
internal fun quietGlassSecondaryTint(
    dark: Boolean,
    ink2: Color,
    surface: Color = quietGlassSurfaceTone(dark),
): Color = readableInk(MochiGlassContent.secondary(dark), ink2, listOf(surface))

/** Accent ink for tinted glass labels validated to WCAG AA against the glass surface tone. */
internal fun quietGlassAccentTint(
    accent: Color,
    dark: Boolean,
    ink: Color,
    surface: Color = quietGlassSurfaceTone(dark),
): Color = readableInk(MochiGlassContent.accent(accent, dark), ink, listOf(surface))

/**
 * Icon tint for glass controls: prominent buttons use a luminance-adaptive glyph that stays
 * readable on both dark and light glass, while regular controls use the adaptive primary glass ink
 * validated against the surface tone.
 */
internal fun quietGlassIconTint(
    dark: Boolean,
    prominent: Boolean,
    ink: Color,
    surface: Color = quietGlassSurfaceTone(dark),
): Color =
    if (prominent) {
        val preferred = if (dark) Color.White else ink
        readableInk(preferred, ink, listOf(surface))
    } else {
        quietGlassLabelTint(dark = dark, ink = ink, surface = surface)
    }
