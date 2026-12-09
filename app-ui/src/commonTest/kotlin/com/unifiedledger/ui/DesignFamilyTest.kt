package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.higTokens
import com.unifiedledger.ui.theme.p8DarkPalette
import com.unifiedledger.ui.theme.p8LightPalette
import com.unifiedledger.ui.theme.p8Tokens
import com.unifiedledger.ui.theme.uiTokensFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * S1 design-family vectors (spec §3.2, D-374 决定 1/8): the design family defaults to P8, the dispatch is
 * pure, and the two axes stay orthogonal.
 *
 * `UiPresentationProfile` is deliberately NOT a parameter of `uiTokensFor` — the profile decides what is
 * said (D-369) and the design family decides how it looks — so the §14.1 「四种 (profile, 设计族) 组合」
 * reduce to these four explicit construction assertions (two appearances × two families) plus that
 * compile-time signature fact: no profile can change a token, and no family can change a string.
 */
class DesignFamilyTest {
    private val cny = CurrencyUnit("CNY", 2)

    @Test
    fun theDesignFamilyIsDeclaredWithP8First() {
        // Declaration order only. The default-value contract lives where it can be read as code:
        // `P503App.kt`'s `uiDesignFamily: UiDesignFamily = UiDesignFamily.P8` and
        // `LocalUiDesignFamily`'s P8 default — a commonTest cannot read a CompositionLocal default, so
        // this test deliberately claims nothing about it.
        assertEquals(UiDesignFamily.P8, UiDesignFamily.entries.first())
        assertEquals(2, UiDesignFamily.entries.size)
        assertEquals(listOf("P8", "HIG"), UiDesignFamily.entries.map { it.name })
        assertEquals(UiPresentationProfile.LEGACY, UiPresentationProfile.entries.first())
    }

    @Test
    fun theFourApprovedCombinationsSelectOneAdapterPerAppearance() {
        // Android = (ANDROID, HIG); the desktop root and every test default = (LEGACY, P8). The profile
        // is not an input of uiTokensFor, so each (profile, family) pair renders the family's tokens for
        // that appearance; these four assertions are the whole combination matrix.
        assertEquals(p8Tokens(p8DarkPalette(), dark = true), uiTokensFor(UiDesignFamily.P8, dark = true))
        assertEquals(p8Tokens(p8LightPalette(), dark = false), uiTokensFor(UiDesignFamily.P8, dark = false))
        assertEquals(higTokens(dark = true), uiTokensFor(UiDesignFamily.HIG, dark = true))
        assertEquals(higTokens(dark = false), uiTokensFor(UiDesignFamily.HIG, dark = false))
        // A P8 build and a HIG build never share a token set.
        assertNotEquals(
            uiTokensFor(UiDesignFamily.P8, dark = false),
            uiTokensFor(UiDesignFamily.HIG, dark = false),
        )
    }

    @Test
    fun theDisplayContractFollowsTheProfileOnly() {
        // D-369: the same tokens render both contracts, so the profile can never switch a token and the
        // family can never switch a string.
        assertEquals("35.50 CNY", presentationAmountForProfile(3_550L, cny, UiPresentationProfile.ANDROID))
        assertEquals("35.50", presentationAmountForProfile(3_550L, cny, UiPresentationProfile.LEGACY))
    }
}
