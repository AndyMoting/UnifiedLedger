package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.shell.ACCOUNT_CARD_PRESETS
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardFaceSource
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.CREDIT_DARKEN_FRACTION
import com.unifiedledger.ui.shell.CardFaceIcon
import com.unifiedledger.ui.shell.CardMaterialKind
import com.unifiedledger.ui.shell.MaterialSpec
import com.unifiedledger.ui.shell.accountCardBadgeGlyph
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.accountCardFaceWithTexture
import com.unifiedledger.ui.shell.accountCardMonogram
import com.unifiedledger.ui.shell.accountCardTextureLabel
import com.unifiedledger.ui.shell.autoAccountCardFace
import com.unifiedledger.ui.shell.cardFaceIconGlyph
import com.unifiedledger.ui.shell.cardFaceIconLabel
import com.unifiedledger.ui.shell.cardFaceInk
import com.unifiedledger.ui.shell.cardMaterialLabel
import com.unifiedledger.ui.shell.chooseCardInk
import com.unifiedledger.ui.shell.darkAssetPermille
import com.unifiedledger.ui.shell.darkenArgb
import com.unifiedledger.ui.shell.decodeAccountCardFace
import com.unifiedledger.ui.shell.encodeAccountCardFace
import com.unifiedledger.ui.shell.isCreditAccount
import com.unifiedledger.ui.shell.isV2AccountCardFace
import com.unifiedledger.ui.shell.isValidCardFaceAssetId
import com.unifiedledger.ui.shell.relativeLuminance
import com.unifiedledger.ui.shell.resolveAccountCardFace
import com.unifiedledger.ui.shell.resolveAccountCardFaceForScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 3 Lane 3A vectors: the 17 built-in Chinese bank/payment card-face presets, keyword
 * detection, credit darkening, contrast ink selection, lossless encode/decode (fail-closed on
 * corrupt input) and the in-memory card-face preference port.
 */
class AccountCardAppearanceTest {
    private data class PresetExpectation(
        val id: String,
        val argb: Long,
        val keywords: List<String>,
    )

    private val expectations =
        listOf(
            PresetExpectation("cmb", 0xFFC8161DL, listOf("招商银行", "招行", "CMB")),
            PresetExpectation("icbc", 0xFFC61D23L, listOf("工商银行", "工行", "ICBC")),
            PresetExpectation("ccb", 0xFF003B8FL, listOf("建设银行", "建行", "CCB")),
            PresetExpectation("abc", 0xFF007A53L, listOf("农业银行", "农行", "ABC")),
            PresetExpectation("boc", 0xFFA81B2CL, listOf("中国银行", "中行", "BOC")),
            PresetExpectation("bocom", 0xFF1C3F8CL, listOf("交通银行", "交行", "BOCOM")),
            PresetExpectation("psbc", 0xFF007B4AL, listOf("邮储银行", "邮政", "PSBC")),
            PresetExpectation("cmbc", 0xFF136F8AL, listOf("民生银行", "民生", "CMBC")),
            PresetExpectation("citic", 0xFFB81B22L, listOf("中信银行", "中信", "CITIC")),
            PresetExpectation("spdb", 0xFF173E88L, listOf("浦发银行", "浦发", "SPDB")),
            PresetExpectation("cib", 0xFF0A5BA8L, listOf("兴业银行", "兴业", "CIB")),
            PresetExpectation("pab", 0xFFEA5504L, listOf("平安银行", "平安", "PAB")),
            PresetExpectation("ceb", 0xFF6B2D8BL, listOf("光大银行", "光大", "CEB")),
            PresetExpectation("hxb", 0xFFC9282DL, listOf("华夏银行", "华夏", "HXB")),
            PresetExpectation("cgb", 0xFFC4161CL, listOf("广发银行", "广发", "CGB")),
            PresetExpectation("wechat", 0xFF07C160L, listOf("微信支付", "微信", "零钱")),
            PresetExpectation("alipay", 0xFF1677FFL, listOf("支付宝", "余额宝")),
        )

    @Test
    fun allSeventeenPresetsMatchByKeywordWithRequiredBaseColour() {
        assertEquals(17, expectations.size)
        assertEquals(17, ACCOUNT_CARD_PRESETS.size)
        for (expectation in expectations) {
            val preset = assertNotNull(ACCOUNT_CARD_PRESETS.firstOrNull { it.id == expectation.id }, expectation.id)
            assertEquals(expectation.argb, preset.primaryArgb, "base colour for ${expectation.id}")
            for (keyword in expectation.keywords) {
                val face = resolveAccountCardFace(keyword, AccountKind.ASSET)
                assertEquals(expectation.id, face.presetId, "keyword '$keyword'")
                assertEquals(expectation.argb, face.primaryArgb, "keyword '$keyword'")
                assertFalse(face.isCreditDarkened, "keyword '$keyword'")
            }
        }
    }

    @Test
    fun alipayHuabeiKeywordMatchesAlipayPresetAndIsCreditDarkened() {
        val huabei = resolveAccountCardFace("花呗", AccountKind.ASSET)
        assertEquals("alipay", huabei.presetId)
        assertTrue(huabei.isCreditDarkened)
        assertEquals(darkenArgb(0xFF1677FFL, CREDIT_DARKEN_FRACTION), huabei.primaryArgb)
    }

    @Test
    fun creditAndLiabilityAccountsAreDarkenedByTwentySixPercent() {
        val asset = resolveAccountCardFace("招商银行储蓄卡", AccountKind.ASSET)
        assertFalse(asset.isCreditDarkened)
        assertEquals(0xFFC8161DL, asset.primaryArgb)

        val card = resolveAccountCardFace("招商银行信用卡", AccountKind.ASSET)
        assertTrue(card.isCreditDarkened)
        assertEquals("cmb", card.presetId)
        assertEquals(darkenArgb(0xFFC8161DL, CREDIT_DARKEN_FRACTION), card.primaryArgb)
        assertEquals(darkenArgb(0xFF8E0E14L, CREDIT_DARKEN_FRACTION), card.secondaryArgb)
        assertTrue(card.primaryArgb < asset.primaryArgb)

        val creditFlag = resolveAccountCardFace("日常消费卡", AccountKind.LIABILITY)
        assertTrue(creditFlag.isCreditDarkened)
        assertTrue(isCreditAccount("京东白条", AccountKind.ASSET))
        assertTrue(isCreditAccount("任意名称", AccountKind.LIABILITY))
        assertFalse(isCreditAccount("现金钱包", AccountKind.ASSET))
    }

    @Test
    fun fallbackTonesFollowAccountKindAndInvestmentKeywords() {
        val asset = resolveAccountCardFace("现金钱包", AccountKind.ASSET)
        assertNull(asset.presetId)
        assertFalse(asset.isCreditDarkened)
        assertEquals(AccountCardTexture.WAVES, asset.texture)

        val investment = resolveAccountCardFace("基金账户", AccountKind.ASSET)
        assertNull(investment.presetId)
        assertNotEquals(asset.primaryArgb, investment.primaryArgb)
        assertEquals(AccountCardTexture.RAYS, investment.texture)

        val liability = resolveAccountCardFace("普通负债", AccountKind.LIABILITY)
        assertNull(liability.presetId)
        assertTrue(liability.isCreditDarkened)
        assertEquals(AccountCardTexture.LINES, liability.texture)
    }

    @Test
    fun cardInkPrefersWhiteOnSaturatedFacesAndDeepInkOnPaleFaces() {
        val white = Color(0xFFFFFFFF)
        val deepInk = Color(0xFF101828)
        assertEquals(white, chooseCardInk(0xFF000000L))
        assertEquals(white, chooseCardInk(0xFFC8161DL))
        // Alipay blue (#1677FF, L~0.206) and WeChat green (#07C160, L~0.390) must render white ink.
        assertEquals(white, chooseCardInk(0xFF1677FFL))
        assertEquals(white, chooseCardInk(0xFF07C160L))
        assertEquals(deepInk, chooseCardInk(0xFFF5F5F5L))
        assertEquals(deepInk, chooseCardInk(0xFFE8EEF5L))

        assertTrue(relativeLuminance(0xFF1677FFL) < 0.56)
        assertTrue(relativeLuminance(0xFF07C160L) < 0.56)
        assertTrue(relativeLuminance(0xFFE8EEF5L) >= 0.56)
        for (preset in ACCOUNT_CARD_PRESETS) {
            assertTrue(relativeLuminance(preset.primaryArgb) < 0.56, "${preset.id} should be a saturated face")
            assertEquals(white, chooseCardInk(preset.primaryArgb), "${preset.id} must use white ink")
        }
    }

    @Test
    fun darkenArgbPreservesAlphaAndLowersEveryChannel() {
        val darkened = darkenArgb(0xFFC8161DL, CREDIT_DARKEN_FRACTION)
        assertEquals(0xFFL, (darkened ushr 24) and 0xFFL)
        assertEquals(0xC8L, (0xFFC8161DL ushr 16) and 0xFFL)
        assertTrue(((darkened ushr 16) and 0xFFL) < 0xC8L)
        assertTrue(((darkened ushr 8) and 0xFFL) < 0x16L)
        assertTrue((darkened and 0xFFL) < 0x1DL)
        assertEquals(0xFFC8161DL, darkenArgb(0xFFC8161DL, 0f))
    }

    @Test
    fun encodeDecodeRoundTripsLosslesslyAndFailsClosedOnCorruptInput() {
        val faces =
            listOf(
                AccountCardFace(0xFFC8161DL, 0xFF8E0E14L, AccountCardTexture.RINGS, "cmb", false),
                AccountCardFace(0xFF3A4352L, 0xFF2A313CL, AccountCardTexture.NONE, null, true),
                AccountCardFace(0xFF003B8FL, 0xFF00255CL, AccountCardTexture.GRID, "ccb", false),
            ) +
                AccountCardTexture.entries.map { texture ->
                    AccountCardFace(0xFF112233L, 0xFF445566L, texture, null, false)
                }
        for (face in faces) {
            val encoded = encodeAccountCardFace(face)
            assertEquals(face, decodeAccountCardFace(encoded))
        }

        val corrupt =
            listOf(
                null,
                "",
                "garbage",
                "v1|ffc8161d|ff8e0e14|RINGS|cmb",
                "v2|ffc8161d|ff8e0e14|RINGS|cmb|0",
                "v1|ffc8161|ff8e0e14|RINGS|cmb|0",
                "v1|zzc8161d|ff8e0e14|RINGS|cmb|0",
                "v1|ffc8161d|ff8e0e14|STARS|cmb|0",
                "v1|ffc8161d|ff8e0e14|RINGS|not-a-preset|0",
                "v1|ffc8161d|ff8e0e14|RINGS|cmb|maybe",
                "v1|00c8161d|ff8e0e14|RINGS|cmb|0",
                "v1|ffc8161d|ff8e0e14|RINGS|cmb|0|extra",
            )
        for (raw in corrupt) {
            assertNull(decodeAccountCardFace(raw), "corrupt face '$raw' must fail closed")
        }
    }

    @Test
    fun textureLabelsCoverAllSevenTextures() {
        assertEquals(
            listOf("无纹理", "斜线", "圆点", "同心圆", "波浪", "网格", "射线"),
            AccountCardTexture.entries.map(::accountCardTextureLabel),
        )
        assertEquals(7, AccountCardTexture.entries.size)
    }

    @Test
    fun storedFaceOverridesAutoKeywordMatchingAndHelpersComposeCleanly() {
        val stored = AccountCardFace(0xFF112233L, 0xFF445566L, AccountCardTexture.DOTS, "ccb", false)
        val resolved = resolveAccountCardFace("招商银行", AccountKind.ASSET, encodeAccountCardFace(stored))
        assertEquals(stored, resolved)

        val recovered = resolveAccountCardFace("招商银行", AccountKind.ASSET, "garbage")
        assertEquals("cmb", recovered.presetId)

        val fromPreset =
            accountCardFaceFromPreset(
                presetId = "wechat",
                accountName = "微信支付",
                accountKind = AccountKind.LIABILITY,
                texture = AccountCardTexture.GRID,
            )
        assertNotNull(fromPreset)
        assertTrue(fromPreset.isCreditDarkened)
        assertEquals(AccountCardTexture.GRID, fromPreset.texture)
        assertEquals("wechat", fromPreset.presetId)

        assertEquals(
            resolved.copy(texture = AccountCardTexture.WAVES),
            accountCardFaceWithTexture(resolved, AccountCardTexture.WAVES),
        )
        assertNull(accountCardFaceFromPreset("missing", "招商银行", AccountKind.ASSET))
    }

    @Test
    fun inMemoryPreferencesStoreAndRemoveCardFacesWithSnapshotInvalidation() {
        val preferences = InMemoryAppearancePreferences()
        assertNull(preferences.accountCardFace("a-1"))

        val face = resolveAccountCardFace("招商银行", AccountKind.ASSET)
        val encoded = encodeAccountCardFace(face)
        val second = encodeAccountCardFace(face.copy(texture = AccountCardTexture.GRID))
        preferences.setAccountCardFace("a-1", encoded)
        assertEquals(encoded, preferences.accountCardFace("a-1"))
        assertNull(preferences.accountCardFace("a-2"))

        preferences.setAccountCardFace("a-2", second)
        assertEquals(encoded, preferences.accountCardFace("a-1"))
        assertEquals(second, preferences.accountCardFace("a-2"))

        var reads = 0
        Snapshot.observe(readObserver = { reads++ }) { preferences.accountCardFace("a-1") }
        preferences.setAccountCardFace("a-1", second)
        assertTrue(reads > 0)
        assertEquals(second, preferences.accountCardFace("a-1"))

        preferences.setAccountCardFace("a-1", null)
        assertNull(preferences.accountCardFace("a-1"))
        assertEquals(second, preferences.accountCardFace("a-2"))
        preferences.setAccountCardFace("a-2", null)
        assertNull(preferences.accountCardFace("a-2"))
    }

    @Test
    fun assetPermilleIsExactAndOverflowSafe() {
        assertEquals(500, darkAssetPermille(50L, 50L))
        assertEquals(750, darkAssetPermille(75L, 25L))
        assertEquals(714, darkAssetPermille(500_000L, 200_000L))
        assertEquals(0, darkAssetPermille(0L, 100L))
        assertEquals(0, darkAssetPermille(0L, 0L))
        assertEquals(1000, darkAssetPermille(100L, 0L))
        assertEquals(500, darkAssetPermille(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(1000, darkAssetPermille(Long.MAX_VALUE, 0L))
    }

    @Test
    fun versionedV2RoundTripsAllFieldsAndFailsClosedOnBadValues() {
        val face =
            AccountCardFace(
                primaryArgb = 0xFF2E6F63L,
                secondaryArgb = 0xFF1D4A42L,
                texture = AccountCardTexture.GRID,
                presetId = "cmb",
                isCreditDarkened = true,
                icon = CardFaceIcon.STAR,
                imageAssetId = "cf_test_asset_01",
                material = MaterialSpec(CardMaterialKind.HOLO, angleDegrees = 271, intensityPercent = 100, tintArgb = 0xFFFFCFE0L),
            )
        val encoded = encodeAccountCardFace(face)
        assertTrue(encoded.startsWith("v2|"))
        assertEquals(12, encoded.split("|").size)
        assertTrue(isV2AccountCardFace(encoded))
        assertEquals(face, decodeAccountCardFace(encoded))
        assertEquals(face.copy(imageAssetId = null), decodeAccountCardFace(encoded, allowImageAsset = false))
        for (kind in CardMaterialKind.entries) {
            for (icon in CardFaceIcon.entries) {
                val variant =
                    face.copy(
                        presetId = null,
                        icon = icon,
                        imageAssetId = if (icon == CardFaceIcon.AUTO) null else "cf_roundtrip_" + icon.ordinal.toString().padStart(2, '0'),
                        material = MaterialSpec(kind, angleDegrees = icon.ordinal * 37 % 360, intensityPercent = icon.ordinal * 10, tintArgb = 0xFFDDE8FFL),
                    )
                assertEquals(variant, decodeAccountCardFace(encodeAccountCardFace(variant)))
            }
        }
        val legacyRaw = "v1|ffc8161d|ff8e0e14|RINGS|cmb|0"
        val legacy = assertNotNull(decodeAccountCardFace(legacyRaw))
        assertEquals("cmb", legacy.presetId)
        assertEquals(AccountCardTexture.RINGS, legacy.texture)
        assertEquals(CardFaceIcon.AUTO, legacy.icon)
        assertNull(legacy.imageAssetId)
        assertEquals(MaterialSpec(), legacy.material)
        val parts = encoded.split("|")

        fun mutated(
            index: Int,
            value: String,
        ): String = parts.toMutableList().also { it[index] = value }.joinToString("|")
        val corrupt =
            listOf(
                mutated(0, "v3"),
                encoded + "|extra",
                mutated(6, "BOGUS"),
                mutated(7, "../secret.png"),
                mutated(7, "content://media/1"),
                mutated(8, "GLASS"),
                mutated(9, "360"),
                mutated(10, "101"),
                mutated(11, "00000000"),
            )
        for (raw in corrupt) {
            assertNull(decodeAccountCardFace(raw), "corrupt v2 face '$raw' must fail closed")
        }
    }

    @Test
    fun scopeResolutionIsolatesLedgersAndNeverPropagatesLegacyImagesOrOverwritesRaw() {
        val preferences = InMemoryAppearancePreferences()
        val faceA =
            AccountCardFace(
                primaryArgb = 0xFFC8161DL,
                secondaryArgb = 0xFF8E0E14L,
                texture = AccountCardTexture.RINGS,
                presetId = "cmb",
                isCreditDarkened = false,
                icon = CardFaceIcon.BANK,
                imageAssetId = "cf_ledger_a_01",
                material = MaterialSpec(CardMaterialKind.BRUSHED, 45, 80, 0xFFFFD7A3L),
            )
        val faceB =
            faceA.copy(
                primaryArgb = 0xFF003B8FL,
                secondaryArgb = 0xFF00255CL,
                presetId = "ccb",
                imageAssetId = "cf_ledger_b_02",
            )
        val encodedA = encodeAccountCardFace(faceA)
        val encodedB = encodeAccountCardFace(faceB)
        assertTrue(preferences.setAccountCardFace("ledger-a", "same-account", encodedA))
        assertTrue(preferences.setAccountCardFace("ledger-b", "same-account", encodedB))
        assertNull(preferences.accountCardFace("same-account"))
        val resolvedA =
            resolveAccountCardFaceForScope(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                scopedEncoded = preferences.accountCardFace("ledger-a", "same-account"),
                legacyEncoded = preferences.accountCardFace("same-account"),
                isImageAssetReadable = { id -> id == "cf_ledger_a_01" },
            )
        assertEquals(faceA, resolvedA.face)
        assertEquals(AccountCardFaceSource.SCOPED, resolvedA.source)
        val resolvedB =
            resolveAccountCardFaceForScope(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                scopedEncoded = preferences.accountCardFace("ledger-b", "same-account"),
                legacyEncoded = preferences.accountCardFace("same-account"),
                isImageAssetReadable = { id -> id == "cf_ledger_b_02" },
            )
        assertEquals(faceB, resolvedB.face)
        val resolvedC =
            resolveAccountCardFaceForScope(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                scopedEncoded = preferences.accountCardFace("ledger-c", "same-account"),
                legacyEncoded = preferences.accountCardFace("same-account"),
                isImageAssetReadable = { true },
            )
        assertEquals(AccountCardFaceSource.AUTO, resolvedC.source)
        assertEquals("cmb", resolvedC.face.presetId)
        val legacyV1 = "v1|ffc8161d|ff8e0e14|RINGS|cmb|0"
        assertTrue(preferences.setAccountCardFace("same-account", legacyV1))
        val resolvedLegacy =
            resolveAccountCardFaceForScope(
                accountName = "任意账户",
                accountKind = AccountKind.ASSET,
                scopedEncoded = preferences.accountCardFace("ledger-c", "same-account"),
                legacyEncoded = preferences.accountCardFace("same-account"),
                isImageAssetReadable = { true },
                legacyOwnershipProven = true,
            )
        assertEquals(AccountCardFaceSource.LEGACY, resolvedLegacy.source)
        assertEquals("cmb", resolvedLegacy.face.presetId)
        assertEquals(legacyV1, preferences.accountCardFace("same-account"))
        assertTrue(preferences.setAccountCardFace("ledger-corrupt", "same-account", "v9|future"))
        val corruptResolved =
            resolveAccountCardFaceForScope(
                accountName = "微信支付",
                accountKind = AccountKind.ASSET,
                scopedEncoded = preferences.accountCardFace("ledger-corrupt", "same-account"),
                legacyEncoded = preferences.accountCardFace("same-account"),
                isImageAssetReadable = { true },
            )
        assertEquals(AccountCardFaceSource.AUTO, corruptResolved.source)
        assertTrue(corruptResolved.storedValueInvalid)
        assertEquals("wechat", corruptResolved.face.presetId)
        assertEquals("v9|future", preferences.accountCardFace("ledger-corrupt", "same-account"))
        assertEquals(legacyV1, preferences.accountCardFace("same-account"))
        assertTrue(preferences.setAccountCardFace("legacy-image-account", encodedA))
        val legacyImage =
            resolveAccountCardFaceForScope(
                accountName = "任意账户",
                accountKind = AccountKind.ASSET,
                scopedEncoded = null,
                legacyEncoded = preferences.accountCardFace("legacy-image-account"),
                isImageAssetReadable = { true },
                legacyOwnershipProven = true,
            )
        assertEquals(AccountCardFaceSource.LEGACY, legacyImage.source)
        assertNull(legacyImage.face.imageAssetId)
        assertTrue(legacyImage.imageDropped)
        assertEquals(encodedA, preferences.accountCardFace("legacy-image-account"))
        val missingImage =
            resolveAccountCardFaceForScope(
                accountName = "任意账户",
                accountKind = AccountKind.ASSET,
                scopedEncoded = encodedA,
                legacyEncoded = null,
                isImageAssetReadable = { false },
            )
        assertNull(missingImage.face.imageAssetId)
        assertTrue(missingImage.imageDropped)
        assertEquals(faceA.primaryArgb, missingImage.face.primaryArgb)
        assertEquals("cmb", missingImage.face.presetId)
    }

    @Test
    fun malformedLegacyValueFallsBackToAutoPresetWithoutBeingOverwritten() {
        val preferences = InMemoryAppearancePreferences()
        val bad = "v1|broken"
        preferences.setAccountCardFace("acc", bad)
        val resolved =
            resolveAccountCardFaceForScope(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                scopedEncoded = null,
                legacyEncoded = preferences.accountCardFace("acc"),
                legacyOwnershipProven = true,
            )
        assertEquals("cmb", resolved.face.presetId)
        assertEquals(AccountCardFaceSource.AUTO, resolved.source)
        assertTrue(resolved.storedValueInvalid)
        assertEquals(bad, preferences.accountCardFace("acc"))
    }

    @Test
    fun unverifiedLegacyPreferenceDoesNotLeakAcrossTwoLedgersSharingAnAccountId() {
        val preferences = InMemoryAppearancePreferences()
        val legacyCustomization =
            encodeAccountCardFace(
                AccountCardFace(
                    primaryArgb = 0xFF003B8FL,
                    secondaryArgb = 0xFF00255CL,
                    texture = AccountCardTexture.GRID,
                    presetId = "ccb",
                    isCreditDarkened = false,
                    icon = CardFaceIcon.STAR,
                    material = MaterialSpec(CardMaterialKind.HOLO, 315, 100, 0xFFFFCFE0L),
                ),
            )
        assertTrue(preferences.setAccountCardFace("shared-account", legacyCustomization))
        assertNull(preferences.accountCardFace("ledger-a", "shared-account"))
        assertNull(preferences.accountCardFace("ledger-b", "shared-account"))
        for (ledgerId in listOf("ledger-a", "ledger-b")) {
            val resolved =
                resolveAccountCardFaceForScope(
                    accountName = "招商银行",
                    accountKind = AccountKind.ASSET,
                    scopedEncoded = preferences.accountCardFace(ledgerId, "shared-account"),
                    legacyEncoded = preferences.accountCardFace("shared-account"),
                    isImageAssetReadable = { true },
                    legacyOwnershipProven = false,
                )
            assertEquals(AccountCardFaceSource.AUTO, resolved.source, ledgerId)
            assertTrue(resolved.legacyUnverified, ledgerId)
            assertFalse(resolved.storedValueInvalid, ledgerId)
            assertEquals(autoAccountCardFace("招商银行", AccountKind.ASSET), resolved.face, ledgerId)
            assertEquals("cmb", resolved.face.presetId, ledgerId)
        }
        assertEquals(legacyCustomization, preferences.accountCardFace("shared-account"))
    }

    @Test
    fun provenLegacyOwnershipStillAppliesUnscopedCustomizationReadOnly() {
        val preferences = InMemoryAppearancePreferences()
        val legacyCustomization = "v2|ff003b8f|ff00255c|GRID|ccb|0|STAR|-|HOLO|315|100|ffffcfe0"
        assertTrue(preferences.setAccountCardFace("single-ledger-account", legacyCustomization))
        val resolved =
            resolveAccountCardFaceForScope(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                scopedEncoded = null,
                legacyEncoded = preferences.accountCardFace("single-ledger-account"),
                legacyOwnershipProven = true,
            )
        assertEquals(AccountCardFaceSource.LEGACY, resolved.source)
        assertFalse(resolved.legacyUnverified)
        assertEquals("ccb", resolved.face.presetId)
        assertEquals(CardFaceIcon.STAR, resolved.face.icon)
        assertEquals(legacyCustomization, preferences.accountCardFace("single-ledger-account"))
    }

    @Test
    fun iconsMaterialsInkAndAssetTokensAreCovered() {
        assertEquals(listOf("金属", "拉丝", "磨砂", "镭射"), CardMaterialKind.entries.map(::cardMaterialLabel))
        assertEquals(
            listOf("自动", "银行", "卡片", "钱包", "金币", "趋势", "全球", "星标"),
            CardFaceIcon.entries.map(::cardFaceIconLabel),
        )
        assertEquals("星", cardFaceIconGlyph(CardFaceIcon.STAR, "招商银行"))
        assertEquals(accountCardMonogram("招商银行"), cardFaceIconGlyph(CardFaceIcon.AUTO, "招商银行"))
        val light = AccountCardFace(0xFFF4F1EAL, 0xFFE4E0D6L, AccountCardTexture.NONE)
        assertEquals(Color(0xFF101828L), cardFaceInk(light, hasVisibleImage = false))
        assertEquals(Color.White, cardFaceInk(light, hasVisibleImage = true))
        assertEquals("星", accountCardBadgeGlyph(light.copy(icon = CardFaceIcon.STAR), "任意账户"))
        assertEquals(autoAccountCardFace("招商银行", AccountKind.ASSET), resolveAccountCardFace("招商银行", AccountKind.ASSET))
        assertTrue(isValidCardFaceAssetId("cf_1234567890ab"))
        assertFalse(isValidCardFaceAssetId("../etc/passwd"))
        assertFalse(isValidCardFaceAssetId("content://media/1"))
        assertFalse(isValidCardFaceAssetId("cf_123"))
        assertFalse(isValidCardFaceAssetId("cf_1234567890.."))
        assertFalse(isValidCardFaceAssetId("cf_" + "a".repeat(63)))
    }
}
