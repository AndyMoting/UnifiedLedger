package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.UiTokens
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import com.unifiedledger.ui.theme.higTokens
import com.unifiedledger.ui.theme.p8DarkPalette
import com.unifiedledger.ui.theme.p8LightPalette
import com.unifiedledger.ui.theme.p8Tokens
import com.unifiedledger.ui.theme.uiTokensFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * S1 design-family vectors (spec §3.2, ask items 4/5/11): the design family defaults to P8, the
 * dispatch is pure, and the four `(presentation profile, design family)` combinations stay
 * orthogonal — the profile decides what is said (D-369), the family decides how it looks, and the
 * Android profile alone never switches the tokens.
 */
class DesignFamilyTest {
    private val cny = CurrencyUnit("CNY", 2)

    @Test
    fun theDesignFamilyKeepsTheP8Default() {
        assertEquals(UiDesignFamily.P8, UiDesignFamily.entries.first())
        assertEquals(2, UiDesignFamily.entries.size)
        assertEquals(listOf("P8", "HIG"), UiDesignFamily.entries.map { it.name })
        assertEquals(UiPresentationProfile.LEGACY, UiPresentationProfile.entries.first())
    }

    @Test
    fun theDispatchSelectsTheAdapterOfTheDesignFamily() {
        assertEquals(
            p8Tokens(p8DarkPalette(), dark = true),
            uiTokensFor(UiDesignFamily.P8, dark = true),
        )
        assertEquals(
            p8Tokens(p8LightPalette(), dark = false),
            uiTokensFor(UiDesignFamily.P8, dark = false),
        )
        assertEquals(
            higTokens(dark = true),
            uiTokensFor(UiDesignFamily.HIG, dark = true),
        )
        assertEquals(
            higTokens(dark = false, level = HigGlassLevel.Fully),
            uiTokensFor(UiDesignFamily.HIG, dark = false, level = HigGlassLevel.Fully),
        )
        // The family is what discriminates: a P8 build and a HIG build never share a token set.
        assertNotEquals(
            uiTokensFor(UiDesignFamily.P8, dark = false),
            uiTokensFor(UiDesignFamily.HIG, dark = false),
        )
    }

    @Test
    fun theFourApprovedCombinationsStayOrthogonal() {
        val combinations =
            UiPresentationProfile.entries.flatMap { profile ->
                UiDesignFamily.entries.map { family -> profile to family }
            }
        assertEquals(4, combinations.size)
        combinations.forEach { (profile, family) ->
            assertEquals(familyTokens(family), tokensForPair(profile, family))
        }
        // Android alone runs the HIG family; the desktop root and every test default keep P8, so the
        // Android profile with the P8 family still renders the frozen P8 tokens and values.
        assertEquals(
            p8Tokens(p8DarkPalette(), dark = true),
            tokensForPair(UiPresentationProfile.ANDROID, UiDesignFamily.P8),
        )
        assertEquals(
            higTokens(dark = true),
            tokensForPair(UiPresentationProfile.ANDROID, UiDesignFamily.HIG),
        )
        // The display contract follows the profile, never the design family (D-369 stays its home).
        assertEquals(
            "35.50 CNY",
            presentationAmountForProfile(3_550L, cny, UiPresentationProfile.ANDROID),
        )
        assertEquals(
            "35.50",
            presentationAmountForProfile(3_550L, cny, UiPresentationProfile.LEGACY),
        )
    }

    /**
     * The production dispatch reads the design family only; the presentation profile is a
     * display-contract flag (D-369). Reading both inputs here keeps the four approved combinations —
     * Android `(ANDROID, HIG)`, desktop and test defaults `(LEGACY, P8)` — explicit in one place.
     */
    private fun tokensForPair(
        profile: UiPresentationProfile,
        designFamily: UiDesignFamily,
    ): UiTokens {
        assertTrue(profile in UiPresentationProfile.entries)
        return uiTokensFor(designFamily, dark = true)
    }

    private fun familyTokens(designFamily: UiDesignFamily): UiTokens =
        when (designFamily) {
            UiDesignFamily.P8 -> p8Tokens(p8DarkPalette(), dark = true)
            UiDesignFamily.HIG -> higTokens(dark = true)
        }
}
