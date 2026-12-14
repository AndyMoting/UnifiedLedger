package com.unifiedledger.ui.theme.glass

import kotlin.test.Test
import kotlin.test.assertEquals

/** One row of the §7.1 transparency table, asserted item by item rather than reflexively. */
private data class LevelRow(
    val level: HigGlassLevel,
    val alpha: Float,
    val blurScale: Float,
    val isSolid: Boolean,
    val chromaticAberration: Boolean,
)

/**
 * S1 glass vectors, now only the transparency table (spec
 * `docs/specs/archive/2026-12-09-android-hig-visual-system-design.md` §7.1, D-374 决定 5).
 *
 * **D-375 批 3（2026-12-12）：** the engine half of this suite — the three material presets, the §7.2
 * rim/gloss/shadow vectors, the dark tint override, the corner-radius clamp and the `drawBackdrop`
 * parameters — went with the engine itself, so those vectors were deleted with it. The six levels are
 * still a token value (`UiTokens.glassLevel`), so their order and payload stay pinned here.
 */
class HigGlassLevelTest {
    @Test
    fun theSixLevelsFollowTheSpecTableInOrder() {
        assertEquals(
            listOf("Ultra", "Clear", "Default", "Tinted", "Fully", "Solid"),
            HigGlassLevel.entries.map { it.name },
        )
        val table =
            listOf(
                LevelRow(HigGlassLevel.Ultra, 0.42f, 1.3f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Clear, 0.55f, 1.15f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Default, 0.70f, 1.0f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Tinted, 0.86f, 0.75f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Fully, 0.96f, 0.5f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Solid, 1.0f, 0.0f, isSolid = true, chromaticAberration = false),
            )
        assertEquals(HigGlassLevel.entries, table.map { it.level })
        table.forEach { row ->
            assertEquals(row.alpha, row.level.alpha)
            assertEquals(row.blurScale, row.level.blurScale)
            assertEquals(row.isSolid, row.level.isSolid)
            assertEquals(row.chromaticAberration, row.level.chromaticAberration)
        }
    }
}
