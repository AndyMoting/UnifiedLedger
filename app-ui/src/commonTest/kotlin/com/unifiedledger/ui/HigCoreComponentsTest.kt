package com.unifiedledger.ui

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_ARROW_MS
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_BODY_MS
import com.unifiedledger.ui.components.hig.HIG_LOADING_BAR_COUNT
import com.unifiedledger.ui.components.hig.HIG_LOADING_BAR_MIN_SCALE
import com.unifiedledger.ui.components.hig.HIG_LOADING_BAR_PERIOD_MS
import com.unifiedledger.ui.components.hig.HIG_LOADING_BAR_STAGGER_MS
import com.unifiedledger.ui.components.hig.HIG_LOADING_CIRCLE_SIZE
import com.unifiedledger.ui.components.hig.HIG_LOADING_CIRCLE_STROKE
import com.unifiedledger.ui.components.hig.HIG_LOADING_SHIMMER_MS
import com.unifiedledger.ui.components.hig.HIG_LOADING_SKELETON_LINE_HEIGHT
import com.unifiedledger.ui.components.hig.HIG_LOADING_SKELETON_LINE_RADIUS
import com.unifiedledger.ui.components.hig.HIG_LOADING_SPIN_MS
import com.unifiedledger.ui.components.hig.HigBannerAnnouncement
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.higBannerAnnouncement
import com.unifiedledger.ui.components.hig.higBannerContentDescription
import com.unifiedledger.ui.components.hig.higBannerFill
import com.unifiedledger.ui.components.hig.higBannerIcon
import com.unifiedledger.ui.components.hig.higBannerInk
import com.unifiedledger.ui.components.hig.higDisclosureArrowRotation
import com.unifiedledger.ui.components.hig.higEmptyStateDescription
import com.unifiedledger.ui.components.hig.higEmptyStateHasAction
import com.unifiedledger.ui.components.hig.higKvRowDescription
import com.unifiedledger.ui.components.hig.higKvRowMinHeight
import com.unifiedledger.ui.components.hig.higKvRowValueStyle
import com.unifiedledger.ui.components.hig.higLoadingBarDelays
import com.unifiedledger.ui.components.hig.higLoadingBarPhase
import com.unifiedledger.ui.components.hig.higLoadingBarScale
import com.unifiedledger.ui.components.hig.higLoadingCyclePosition
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.UiSizes
import com.unifiedledger.ui.theme.higTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * G1's components that this batch OWNS (spec §9.6/§9.19/§9.21/§9.22): `HigLoading`, `HigBanner`,
 * `HigEmptyState`, `HigDisclosure` and `HigKvRow`. §9.17 is NOT re-implemented here — the S3-3
 * `HigCheckRow` already is the single-choice row, so S4 reuses it (r1 P2-3) and its geometry stays with
 * that component. Every projection below is a decision the component makes before it composes anything:
 * the §9.19 cycle/phase ladder, the four banner ink/fill/role projections, the empty state's action
 * availability, the disclosure's rotation and the key-value row's style and announcement.
 *
 * These are pure so they run in `commonTest` with no composition, no device and no clock; the token
 * instance every projection is asserted against is the HIG adapter itself, so the numbers below are
 * the ones the product paints.
 */
class HigCoreComponentsTest {
    private val tokens = higTokens(dark = false)
    private val tolerance = 1e-6f

    // ---- §9.17 单选行 ----
    // The §9.17 single-choice row is the S3-3 `HigCheckRow` (`ui/components/hig/HigCheckRow.kt`); it
    // landed and is already consumed by the reconciliation screen, so S4 reuses it instead of shipping
    // a second §9.17 implementation (r1 P2-3). Its geometry lives with that component.

    // ---- §9.19 HigLoading ----

    @Test
    fun theThreeLoadingStatesExist() {
        assertEquals(3, HigLoadingStyle.entries.size)
    }

    @Test
    fun theBarStateIsThreeBarsStaggeredByAHundredAndSixtyMilliseconds() {
        assertEquals(3, HIG_LOADING_BAR_COUNT)
        assertEquals(160, HIG_LOADING_BAR_STAGGER_MS)
        assertEquals(1000, HIG_LOADING_BAR_PERIOD_MS)
        assertEquals(listOf(0, 160, 320), higLoadingBarDelays())
        // The ladder is pure in its inputs, so a caller can shorten the stagger without a second copy.
        assertEquals(listOf(0, 100, 200), higLoadingBarDelays(count = 3, staggerMs = 100))
    }

    @Test
    fun theThreeBarsShareOnePeriodWithFixedPhaseOffsets() {
        // r1 P2-4 (spec §9.19): the three bars ride ONE 1s cycle whose only difference is a fixed phase
        // offset — not three independent specs whose periods stretch by the stagger.
        assertEquals(0f, higLoadingBarPhase(0), tolerance)
        assertEquals(0.16f, higLoadingBarPhase(160), tolerance)
        assertEquals(0.32f, higLoadingBarPhase(320), tolerance)
        // One full period later the same bar is back at the same phase: every bar's period is 1000ms.
        assertEquals(higLoadingBarPhase(160), higLoadingBarPhase(160 + HIG_LOADING_BAR_PERIOD_MS), tolerance)
        assertEquals(higLoadingBarPhase(160), higLoadingBarPhase(160 - HIG_LOADING_BAR_PERIOD_MS), tolerance)
        // A phase shift is a position inside the same cycle, never outside it.
        assertEquals(0.84f, higLoadingCyclePosition(-0.16f), tolerance)
        assertEquals(0.16f, higLoadingCyclePosition(1.16f), tolerance)
        // Bar 1 and bar 2 are 160ms apart at EVERY cycle position (the drift the r1 review caught is gone).
        listOf(0f, 0.1f, 0.37f, 0.8f).forEach { period ->
            val first = higLoadingCyclePosition(period - higLoadingBarPhase(0))
            val second = higLoadingCyclePosition(period - higLoadingBarPhase(160))
            assertEquals(160f / HIG_LOADING_BAR_PERIOD_MS, higLoadingCyclePosition(first - second), tolerance)
        }
    }

    @Test
    fun theBarScaleRunsBetweenFiftyFivePercentAndFull() {
        assertEquals(HIG_LOADING_BAR_MIN_SCALE, higLoadingBarScale(0f), tolerance)
        assertEquals(1f, higLoadingBarScale(0.5f), tolerance)
        assertEquals(HIG_LOADING_BAR_MIN_SCALE, higLoadingBarScale(1f), tolerance)
        // Clamped at both ends: an over-driven progress still paints a legal bar.
        assertEquals(HIG_LOADING_BAR_MIN_SCALE, higLoadingBarScale(-2f), tolerance)
        assertEquals(HIG_LOADING_BAR_MIN_SCALE, higLoadingBarScale(9f), tolerance)
    }

    @Test
    fun theCircleAndSkeletonKeepTheSpecGeometry() {
        assertEquals(18.dp, HIG_LOADING_CIRCLE_SIZE)
        assertEquals(2.dp, HIG_LOADING_CIRCLE_STROKE)
        assertEquals(800, HIG_LOADING_SPIN_MS)
        assertEquals(12.dp, HIG_LOADING_SKELETON_LINE_HEIGHT)
        assertEquals(6.dp, HIG_LOADING_SKELETON_LINE_RADIUS)
        assertEquals(1400, HIG_LOADING_SHIMMER_MS)
    }

    // ---- §9.21 HigBanner ----

    @Test
    fun theFourBannerKindsTakeTheirOwnInk() {
        assertEquals(tokens.tintInk, higBannerInk(tokens, HigBannerKind.Info))
        assertEquals(tokens.warningInk, higBannerInk(tokens, HigBannerKind.Warn))
        assertEquals(tokens.negativeInk, higBannerInk(tokens, HigBannerKind.Error))
        assertEquals(tokens.positiveInk, higBannerInk(tokens, HigBannerKind.Success))
    }

    @Test
    fun theBannerFillIsTheNinePercentMixOverTheGroupedCard() {
        HigBannerKind.entries.forEach { kind ->
            assertEquals(
                lerp(tokens.grouped2, higBannerInk(tokens, kind), 0.09f),
                higBannerFill(tokens, kind),
                "the $kind fill is the §9.21 9% mix",
            )
        }
    }

    @Test
    fun warningsAndErrorsAreAlertWhileInfoAndSuccessAreStatus() {
        assertEquals(2, HigBannerAnnouncement.entries.size)
        assertEquals(HigBannerAnnouncement.Alert, higBannerAnnouncement(HigBannerKind.Error))
        assertEquals(HigBannerAnnouncement.Alert, higBannerAnnouncement(HigBannerKind.Warn))
        assertEquals(HigBannerAnnouncement.Status, higBannerAnnouncement(HigBannerKind.Info))
        assertEquals(HigBannerAnnouncement.Status, higBannerAnnouncement(HigBannerKind.Success))
    }

    @Test
    fun eachBannerKindKeepsItsOwnExistingIcon() {
        assertTrue(higBannerIcon(HigBannerKind.Info) === HigIcons.info)
        assertTrue(higBannerIcon(HigBannerKind.Warn) === HigIcons.warn)
        assertTrue(higBannerIcon(HigBannerKind.Error) === HigIcons.x)
        assertTrue(higBannerIcon(HigBannerKind.Success) === HigIcons.check)
    }

    @Test
    fun theBannerAnnouncementIsTheSameSentenceItPaints() {
        assertEquals("保存失败：请重试", higBannerContentDescription("保存失败：", "请重试"))
        assertEquals("请重试", higBannerContentDescription(null, "请重试"))
        assertEquals("请重试", higBannerContentDescription("", "请重试"))
    }

    // ---- §9.22 HigEmptyState ----

    @Test
    fun theEmptyStateAnnouncementJoinsTitleAndBody() {
        assertEquals("还没有账目，记一笔开始", higEmptyStateDescription("还没有账目", "记一笔开始"))
        assertEquals("还没有账目", higEmptyStateDescription("还没有账目", " "))
    }

    @Test
    fun theEmptyStateOnlyOffersAKeyWithALabel() {
        assertFalse(higEmptyStateHasAction(null))
        assertFalse(higEmptyStateHasAction(""))
        assertFalse(higEmptyStateHasAction("   "))
        assertTrue(higEmptyStateHasAction("重试"))
    }

    // ---- §9.21 HigDisclosure ----

    @Test
    fun theDisclosureArrowRotatesExactlyHalfATurn() {
        assertEquals(0f, higDisclosureArrowRotation(expanded = false))
        assertEquals(180f, higDisclosureArrowRotation(expanded = true))
        assertEquals(280, HIG_DISCLOSURE_ARROW_MS)
        assertEquals(320, HIG_DISCLOSURE_BODY_MS)
    }

    // ---- §9.6 HigKvRow ----

    @Test
    fun theKvRowKeepsTheSpecThirtySixLineAndRaisesAClickTargetToTheTouchFloor() {
        // §9.21 gives the static line 36; a row that became a touch target must reach §13's floor.
        assertEquals(36.dp, higKvRowMinHeight(clickable = false, sizes = UiSizes()))
        assertEquals(44.dp, higKvRowMinHeight(clickable = true, sizes = UiSizes()))
        assertEquals(48.dp, higKvRowMinHeight(clickable = true, sizes = UiSizes(touchLowerBound = 48.dp)))
        // A denser floor can never shrink the static line either.
        assertEquals(36.dp, higKvRowMinHeight(clickable = false, sizes = UiSizes(touchLowerBound = 48.dp)))
    }

    @Test
    fun theKvRowAnnouncementIsLabelThenValue() {
        assertEquals("请求 ID：abc", higKvRowDescription("请求 ID", "abc"))
        assertEquals("请求 ID", higKvRowDescription("请求 ID", " "))
    }

    @Test
    fun theMonoValueUsesTheTechnologyAreaColumn() {
        val mono = higKvRowValueStyle(tokens, mono = true)
        assertEquals("tnum", mono.fontFeatureSettings)
        assertEquals(tokens.type.footnote.fontSize, mono.fontSize)
        assertEquals(tokens.type.footnote.lineHeight, mono.lineHeight)
        assertEquals(tokens.type.body, higKvRowValueStyle(tokens, mono = false))
    }
}
