package com.unifiedledger.ui

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.HIG_CHOICE_ROW_SELECTED_FILL_ALPHA
import com.unifiedledger.ui.components.hig.HIG_CHOICE_ROW_SELECTED_STROKE_ALPHA
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_ARROW_MS
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_BODY_MS
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_COLLAPSED
import com.unifiedledger.ui.components.hig.HIG_DISCLOSURE_EXPANDED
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
import com.unifiedledger.ui.components.hig.higChoiceRowMinHeight
import com.unifiedledger.ui.components.hig.higDisclosureArrowRotation
import com.unifiedledger.ui.components.hig.higDisclosureDescription
import com.unifiedledger.ui.components.hig.higEmptyStateDescription
import com.unifiedledger.ui.components.hig.higEmptyStateHasAction
import com.unifiedledger.ui.components.hig.higKvRowDescription
import com.unifiedledger.ui.components.hig.higKvRowMinHeight
import com.unifiedledger.ui.components.hig.higKvRowValueStyle
import com.unifiedledger.ui.components.hig.higLoadingBarDelays
import com.unifiedledger.ui.components.hig.higLoadingBarScale
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.UiSizes
import com.unifiedledger.ui.theme.higTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * G1's six shared HIG components (spec §9.6/§9.17/§9.19/§9.21/§9.22): every decision each component
 * makes before it composes anything — the hit-height projection, the §9.19 timing ladder, the four
 * banner ink/fill/role projections, the empty state's action availability, the disclosure's rotation
 * and announcement, the key-value row's style and announcement.
 *
 * These are pure so they run in `commonTest` with no composition, no device and no clock; the token
 * instance every projection is asserted against is the HIG adapter itself, so the numbers below are
 * the ones the product paints.
 */
class HigCoreComponentsTest {
    private val tokens = higTokens(dark = false)
    private val tolerance = 1e-6f

    // ---- §9.17 HigChoiceRow ----

    @Test
    fun theChoiceRowHitHeightNeverFallsBelowTheSpecMinimum() {
        // §9.17's painted minimum is 44; the platform touch floor is 44 by default and 48 on Android.
        assertEquals(44.dp, higChoiceRowMinHeight(UiSizes()))
        assertEquals(48.dp, higChoiceRowMinHeight(UiSizes(touchLowerBound = 48.dp)))
        assertEquals(52.dp, higChoiceRowMinHeight(UiSizes(touchLowerBound = 52.dp)))
    }

    @Test
    fun theChoiceRowSelectedMixIsTheSpecTwelveAndFortyFive() {
        assertEquals(0.12f, HIG_CHOICE_ROW_SELECTED_FILL_ALPHA)
        assertEquals(0.45f, HIG_CHOICE_ROW_SELECTED_STROKE_ALPHA)
    }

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

    @Test
    fun theDisclosureAnnouncementStatesTheOpenFact() {
        assertEquals("技术信息，$HIG_DISCLOSURE_COLLAPSED", higDisclosureDescription("技术信息", expanded = false))
        assertEquals("技术信息，$HIG_DISCLOSURE_EXPANDED", higDisclosureDescription("技术信息", expanded = true))
        // The disclosure is collapsed by default: the §9.21 default is the component's own default.
        assertFalse(HIG_DISCLOSURE_COLLAPSED == HIG_DISCLOSURE_EXPANDED)
    }

    // ---- §9.6 HigKvRow ----

    @Test
    fun theKvRowKeepsTheSpecThirtySixMinimum() {
        assertEquals(36.dp, higKvRowMinHeight())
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
