package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_DAY_SCENE_PRIVACY_HEIGHTS
import com.unifiedledger.ui.shell.DARK_MOUNTAIN_COMPACT_MAX_HEIGHT_BASIS_POINTS
import com.unifiedledger.ui.shell.DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS
import com.unifiedledger.ui.shell.DARK_MOUNTAIN_MASKED_HEADER_TEXT
import com.unifiedledger.ui.shell.DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS
import com.unifiedledger.ui.shell.DARK_MOUNTAIN_MIN_HEIGHT_BASIS_POINTS
import com.unifiedledger.ui.shell.DarkMountainAppearance
import com.unifiedledger.ui.shell.DaySceneModel
import com.unifiedledger.ui.shell.darkDaySceneModel
import com.unifiedledger.ui.shell.darkDaySceneSun
import com.unifiedledger.ui.shell.darkDaysInMonth
import com.unifiedledger.ui.shell.darkLedgerMountainCurrencies
import com.unifiedledger.ui.shell.darkLedgerMountainSelectedCurrency
import com.unifiedledger.ui.shell.darkMaskedDaySceneModel
import com.unifiedledger.ui.shell.darkMountainAppearanceDecode
import com.unifiedledger.ui.shell.darkMountainAppearanceEncode
import com.unifiedledger.ui.shell.darkMountainClampHeightBasisPoints
import com.unifiedledger.ui.shell.darkMountainCurrencyHeaderModel
import com.unifiedledger.ui.shell.darkMountainDefaultHeightDp
import com.unifiedledger.ui.shell.darkMountainDragDownDp
import com.unifiedledger.ui.shell.darkMountainResizeBasisPoints
import com.unifiedledger.ui.shell.darkScaleToBasisPoints
import com.unifiedledger.ui.shell.darkVisibleDaySceneModel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkLedgerDaySceneTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)

    @Test
    fun scenePointsCoverEveryCalendarDayIncludingLeapYears() {
        assertEquals(29, darkDaysInMonth(YearMonth(2024, 2)).size)
        assertEquals(28, darkDaysInMonth(YearMonth(2025, 2)).size)
        assertEquals(30, darkDaysInMonth(YearMonth(2026, 4)).size)
        assertEquals(31, darkDaysInMonth(YearMonth(2026, 12)).size)
        val december = YearMonth(2026, 12)
        val dates = darkDaysInMonth(december)
        assertEquals(LocalDate(2026, 12, 1), dates.first())
        assertEquals(LocalDate(2026, 12, 31), dates.last())
        assertEquals(dates.sorted(), dates)
        val scene = darkVisibleDaySceneModel(december, emptyList(), cny)
        assertEquals(31, scene.daysInMonth)
        assertEquals(dates, scene.points.map { it.date })
        assertEquals((1..31).toList(), scene.points.map { it.dayOfMonth })
        assertEquals(0, scene.points.first().xBasisPoints)
        assertEquals(10_000, scene.points.last().xBasisPoints)
    }

    @Test
    fun emptySingleAndEqualMonthsUseZeroSafeBaselinesAndExactProportions() {
        val month = YearMonth(2026, 12)
        val empty = darkVisibleDaySceneModel(month, emptyList(), cny)
        assertTrue(empty.points.all { it.heightBasisPoints == 0 })
        assertFalse(empty.isPrivacyStatic)
        assertEquals(cny, empty.currency)
        val emptySun = assertNotNull(darkDaySceneSun(empty, LocalDate(2026, 12, 10)))
        assertEquals(0, emptySun.yBasisPoints)
        assertNull(darkDaySceneSun(empty, LocalDate(2026, 11, 30)))

        val singleDay = LocalDate(2026, 12, 10)
        val single =
            darkVisibleDaySceneModel(
                month,
                listOf(b06DaySummary(singleDay, listOf(b06CurrencySummary(netExpenseMinorUnits = 1_000L)), 1)),
                cny,
            )
        assertEquals(31, single.points.size)
        assertEquals(10_000, single.points.single { it.date == singleDay }.heightBasisPoints)
        assertTrue(single.points.filter { it.date != singleDay }.all { it.heightBasisPoints == 0 })
        val sun = assertNotNull(darkDaySceneSun(single, singleDay))
        assertEquals(3_000, sun.xBasisPoints)
        assertEquals(10_000, sun.yBasisPoints)

        val allEqual =
            darkVisibleDaySceneModel(
                month,
                (1..31).map { dayOfMonth ->
                    b06DaySummary(
                        LocalDate(2026, 12, dayOfMonth),
                        listOf(b06CurrencySummary(netExpenseMinorUnits = 500L)),
                        1,
                    )
                },
                cny,
            )
        assertTrue(allEqual.points.all { it.heightBasisPoints == 10_000 })
    }

    @Test
    fun refundsKeepTheBaselineAndMultiCurrencySwitchingNeverReusesThePriorCurve() {
        val month = YearMonth(2026, 12)
        val day1 = LocalDate(2026, 12, 1)
        val day2 = LocalDate(2026, 12, 2)
        val day3 = LocalDate(2026, 12, 3)
        val summaries =
            listOf(
                b06DaySummary(
                    day1,
                    listOf(
                        b06CurrencySummary(currency = cny, netExpenseMinorUnits = 1_000L),
                        b06CurrencySummary(currency = usd, netExpenseMinorUnits = 500L),
                    ),
                    2,
                ),
                b06DaySummary(
                    day2,
                    listOf(
                        b06CurrencySummary(currency = cny, netExpenseMinorUnits = 500L),
                        b06CurrencySummary(currency = usd, netExpenseMinorUnits = 1_000L),
                    ),
                    2,
                ),
                b06DaySummary(
                    day3,
                    listOf(
                        b06CurrencySummary(currency = cny, netExpenseMinorUnits = 2_000L),
                        b06CurrencySummary(currency = usd, netExpenseMinorUnits = -100L),
                    ),
                    2,
                ),
            )
        val cnyScene = darkVisibleDaySceneModel(month, summaries, cny)
        assertEquals(cny, cnyScene.currency)
        assertEquals(5_000, cnyScene.points.single { it.date == day1 }.heightBasisPoints)
        assertEquals(2_500, cnyScene.points.single { it.date == day2 }.heightBasisPoints)
        assertEquals(10_000, cnyScene.points.single { it.date == day3 }.heightBasisPoints)

        val usdScene = darkVisibleDaySceneModel(month, summaries, usd)
        assertEquals(usd, usdScene.currency)
        assertEquals(5_000, usdScene.points.single { it.date == day1 }.heightBasisPoints)
        assertEquals(10_000, usdScene.points.single { it.date == day2 }.heightBasisPoints)
        // A negative/refund net expense keeps the baseline (0) instead of dipping below it.
        assertEquals(0, usdScene.points.single { it.date == day3 }.heightBasisPoints)
        assertNotEquals(cnyScene.points.map { it.heightBasisPoints }, usdScene.points.map { it.heightBasisPoints })

        val absentCurrency = darkVisibleDaySceneModel(month, summaries, CurrencyUnit("EUR", 2))
        assertTrue(absentCurrency.points.all { it.heightBasisPoints == 0 })

        val refundOnly =
            darkVisibleDaySceneModel(
                month,
                listOf(b06DaySummary(day1, listOf(b06CurrencySummary(currency = cny, netExpenseMinorUnits = -500L)), 1)),
                cny,
            )
        assertTrue(refundOnly.points.all { it.heightBasisPoints == 0 })
    }

    @Test
    fun privacyMaskReturnsTheSameStaticSceneForAnyAmountsOrCurrencies() {
        val month = YearMonth(2026, 12)
        val huge =
            listOf(
                b06DaySummary(
                    LocalDate(2026, 12, 1),
                    listOf(b06CurrencySummary(currency = cny, netExpenseMinorUnits = Long.MAX_VALUE / 2)),
                    99,
                ),
            )
        val small =
            listOf(
                b06DaySummary(
                    LocalDate(2026, 12, 20),
                    listOf(b06CurrencySummary(currency = usd, netExpenseMinorUnits = 1L)),
                    1,
                ),
            )
        val maskedHuge = darkDaySceneModel(month, huge, cny, masked = true)
        val maskedSmall = darkDaySceneModel(month, small, usd, masked = true)
        val maskedEmpty = darkDaySceneModel(month, emptyList(), null, masked = true)
        assertEquals(maskedHuge, maskedSmall)
        assertEquals(maskedHuge, maskedEmpty)
        assertEquals(darkMaskedDaySceneModel(month), maskedHuge)
        assertTrue(maskedHuge.isPrivacyStatic)
        assertNull(maskedHuge.currency)
        assertTrue(maskedHuge.points.all { point -> point.heightBasisPoints in DARK_DAY_SCENE_PRIVACY_HEIGHTS })
        assertNull(darkDaySceneSun(maskedHuge, LocalDate(2026, 12, 1)))

        val unmaskedHuge: DaySceneModel = darkDaySceneModel(month, huge, cny, masked = false)
        assertFalse(unmaskedHuge.isPrivacyStatic)
        assertEquals(cny, unmaskedHuge.currency)
        assertNotEquals(unmaskedHuge, maskedHuge)
        assertNotNull(darkDaySceneSun(unmaskedHuge, LocalDate(2026, 12, 1)))
    }

    @Test
    fun scaleIsExactForLargeLongValuesWithoutOverflowOrDivisionByZero() {
        assertEquals(0, darkScaleToBasisPoints(0L, 100L))
        assertEquals(0, darkScaleToBasisPoints(100L, 0L))
        assertEquals(0, darkScaleToBasisPoints(100L, -5L))
        assertEquals(0, darkScaleToBasisPoints(-5L, 100L))
        assertEquals(10_000, darkScaleToBasisPoints(100L, 100L))
        assertEquals(10_000, darkScaleToBasisPoints(200L, 100L))
        assertEquals(3_333, darkScaleToBasisPoints(1L, 3L))
        assertEquals(3_333, darkScaleToBasisPoints(Long.MAX_VALUE / 3L, Long.MAX_VALUE))
        assertEquals(4_999, darkScaleToBasisPoints(Long.MAX_VALUE / 2L, Long.MAX_VALUE))
        assertEquals(9_999, darkScaleToBasisPoints(Long.MAX_VALUE - 1L, Long.MAX_VALUE))
        assertEquals(10_000, darkScaleToBasisPoints(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(7_500, darkScaleToBasisPoints(Long.MAX_VALUE / 2L, (Long.MAX_VALUE / 3L) * 2L))
        assertEquals(9_757, darkScaleToBasisPoints(9_000_000_000_000_000_000L, Long.MAX_VALUE))
    }

    @Test
    fun mountainAppearanceDefaultsEncodeDecodeAndClampsFailClosed() {
        // The default scene occupies 37% of the available first screen (35%-40% band).
        assertTrue(DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS in 3_500..4_000)
        assertEquals(3700, DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS)
        assertEquals(2400, DARK_MOUNTAIN_MIN_HEIGHT_BASIS_POINTS)
        assertEquals(5600, DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS)

        val default = DarkMountainAppearance()
        assertFalse(default.collapsed)
        assertEquals(DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS, default.heightBasisPoints)
        assertEquals("v1.expanded.3700", darkMountainAppearanceEncode(default))
        assertEquals(default, darkMountainAppearanceDecode("v1.expanded.3700"))
        val collapsed = DarkMountainAppearance(collapsed = true, heightBasisPoints = 4200)
        assertEquals(collapsed, darkMountainAppearanceDecode(darkMountainAppearanceEncode(collapsed)))
        assertEquals("v1.expanded.5600", darkMountainAppearanceEncode(DarkMountainAppearance(heightBasisPoints = 99_999)))
        assertEquals(5600, darkMountainClampHeightBasisPoints(99_999))
        assertEquals(2400, darkMountainClampHeightBasisPoints(-1))

        listOf(
            null,
            "",
            "v1",
            "v2.expanded.3700",
            "v1.unknown.3700",
            "v1.expanded.abc",
            "v1.expanded.2399",
            "v1.expanded.5601",
            "v1.expanded.3700.extra",
        ).forEach { malformed ->
            assertEquals(default, darkMountainAppearanceDecode(malformed), "malformed token must fail closed: $malformed")
        }
    }

    @Test
    fun mountainResizeAndDefaultHeightRespectClampsCompactAndCollapsedRules() {
        assertEquals(3_700, darkMountainResizeBasisPoints(3_700, draggedDownDp = 0f, availableHeightDp = 800f))
        assertEquals(4_700, darkMountainResizeBasisPoints(3_700, draggedDownDp = 80f, availableHeightDp = 800f))
        assertEquals(2_700, darkMountainResizeBasisPoints(3_700, draggedDownDp = -80f, availableHeightDp = 800f))
        assertEquals(5_600, darkMountainResizeBasisPoints(3_700, draggedDownDp = 500f, availableHeightDp = 800f))
        assertEquals(2_400, darkMountainResizeBasisPoints(3_700, draggedDownDp = -500f, availableHeightDp = 800f))
        assertEquals(5_600, darkMountainResizeBasisPoints(9_999, draggedDownDp = 10f, availableHeightDp = 0f))
        assertEquals(2_400, darkMountainResizeBasisPoints(1_000, draggedDownDp = 10f, availableHeightDp = 0f))

        assertEquals(296f, darkMountainDefaultHeightDp(800f))
        assertEquals(0f, darkMountainDefaultHeightDp(800f, DarkMountainAppearance(collapsed = true)))
        // Compact screens cap the scene height first so the list still gets room.
        assertEquals(180f, darkMountainDefaultHeightDp(600f))
        assertEquals(180f, darkMountainDefaultHeightDp(600f, DarkMountainAppearance(heightBasisPoints = 5_600)))
        assertEquals(448f, darkMountainDefaultHeightDp(800f, DarkMountainAppearance(heightBasisPoints = 5_600)))
        assertTrue(DARK_MOUNTAIN_COMPACT_MAX_HEIGHT_BASIS_POINTS <= DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS)
        assertEquals(96f, darkMountainDefaultHeightDp(100f))
    }

    @Test
    fun draggingTheBottomHandleDownGrowsTheMountainAndDraggingUpShrinksIt() {
        // In Compose a downward vertical drag yields positive totalDy pixels.
        assertEquals(40f, darkMountainDragDownDp(totalDyPx = 80f, density = 2f))
        assertEquals(-40f, darkMountainDragDownDp(totalDyPx = -80f, density = 2f))
        assertEquals(0f, darkMountainDragDownDp(totalDyPx = 80f, density = 0f))

        val draggedDown = darkMountainDragDownDp(totalDyPx = 80f, density = 2f)
        val draggedUp = darkMountainDragDownDp(totalDyPx = -80f, density = 2f)
        assertEquals(4_200, darkMountainResizeBasisPoints(3_700, draggedDownDp = draggedDown, availableHeightDp = 800f))
        assertEquals(3_200, darkMountainResizeBasisPoints(3_700, draggedDownDp = draggedUp, availableHeightDp = 800f))
    }

    @Test
    fun maskedMountainHeaderNeverExposesCurrencyCodesWhileVisibleHeaderKeepsTheSwitcherAndSubtitle() {
        val maskedMulti = darkMountainCurrencyHeaderModel(listOf(cny, usd), selectedCurrency = cny, masked = true)
        assertTrue(maskedMulti.switcherCurrencies.isEmpty())
        assertNull(maskedMulti.selectedCurrency)
        assertEquals(DARK_MOUNTAIN_MASKED_HEADER_TEXT, maskedMulti.subtitle)
        assertFalse(maskedMulti.toString().contains(cny.code))
        assertFalse(maskedMulti.toString().contains(usd.code))

        val maskedSingle = darkMountainCurrencyHeaderModel(listOf(usd), selectedCurrency = usd, masked = true)
        assertEquals(maskedSingle, maskedMulti)
        assertFalse(maskedSingle.subtitle.orEmpty().contains(usd.code))

        val visibleMulti = darkMountainCurrencyHeaderModel(listOf(cny, usd), selectedCurrency = usd, masked = false)
        assertEquals(listOf(cny, usd), visibleMulti.switcherCurrencies)
        assertEquals(usd, visibleMulti.selectedCurrency)
        assertNull(visibleMulti.subtitle)

        val visibleSingle = darkMountainCurrencyHeaderModel(listOf(cny), selectedCurrency = cny, masked = false)
        assertTrue(visibleSingle.switcherCurrencies.isEmpty())
        assertNull(visibleSingle.selectedCurrency)
        assertEquals("净支出 · CNY", visibleSingle.subtitle)

        val empty = darkMountainCurrencyHeaderModel(emptyList(), selectedCurrency = null, masked = false)
        assertTrue(empty.switcherCurrencies.isEmpty())
        assertNull(empty.selectedCurrency)
        assertNull(empty.subtitle)
    }

    @Test
    fun mountainCurrencySelectionKeepsPrecisionAndDisambiguatesDuplicateCodes() {
        val cnyZero = CurrencyUnit("CNY", 0)
        val month = YearMonth(2026, 12)
        val summaries =
            listOf(
                b06CurrencySummary(currency = cny, netExpenseMinorUnits = 1_000L),
                b06CurrencySummary(currency = cnyZero, netExpenseMinorUnits = 500L),
                b06CurrencySummary(currency = usd, netExpenseMinorUnits = 200L),
            )
        assertEquals(listOf(cny, cnyZero, usd), darkLedgerMountainCurrencies(summaries))
        // Default keeps the first CNY summary; explicit selection keeps the exact code+precision.
        assertEquals(cny, darkLedgerMountainSelectedCurrency(summaries, preferred = null))
        assertEquals(cnyZero, darkLedgerMountainSelectedCurrency(summaries, preferred = cnyZero))
        assertEquals(cny, darkLedgerMountainSelectedCurrency(summaries, preferred = CurrencyUnit("CNY", 2)))
        assertEquals(usd, darkLedgerMountainSelectedCurrency(summaries, preferred = usd))
        assertEquals(cny, darkLedgerMountainSelectedCurrency(summaries, preferred = CurrencyUnit("EUR", 2)))

        val header = darkMountainCurrencyHeaderModel(listOf(cny, cnyZero, usd), selectedCurrency = cnyZero, masked = false)
        assertEquals(cnyZero, header.selectedCurrency)
        assertNotEquals(cny, header.selectedCurrency)
        assertEquals(listOf("CNY（2位小数）", "CNY（0位小数）", "USD"), header.switcherLabels)

        // The scene resolves the selected summary by full identity, never by the first "CNY" row.
        val dayOne = LocalDate(2026, 12, 1)
        val dayTwo = LocalDate(2026, 12, 2)
        val daySummaries =
            listOf(
                b06DaySummary(
                    dayOne,
                    listOf(
                        b06CurrencySummary(currency = cny, netExpenseMinorUnits = 9_000L),
                        b06CurrencySummary(currency = cnyZero, netExpenseMinorUnits = 100L),
                    ),
                    2,
                ),
                b06DaySummary(
                    dayTwo,
                    listOf(
                        b06CurrencySummary(currency = cny, netExpenseMinorUnits = 1_000L),
                        b06CurrencySummary(currency = cnyZero, netExpenseMinorUnits = 500L),
                    ),
                    2,
                ),
            )
        val sceneForZero = darkVisibleDaySceneModel(month, daySummaries, darkLedgerMountainSelectedCurrency(summaries, cnyZero))
        assertEquals(cnyZero, sceneForZero.currency)
        assertEquals(2_000, sceneForZero.points.single { point -> point.date == dayOne }.heightBasisPoints)
        assertEquals(10_000, sceneForZero.points.single { point -> point.date == dayTwo }.heightBasisPoints)
    }

    @Test
    fun inMemoryAppearancePreferencesPersistsTheMountainTokenRoundTrip() {
        val preferences = InMemoryAppearancePreferences()
        assertNull(preferences.ledgerMountainAppearance())
        val encoded = darkMountainAppearanceEncode(DarkMountainAppearance(collapsed = true, heightBasisPoints = 4_200))
        preferences.setLedgerMountainAppearance(encoded)
        assertEquals(encoded, preferences.ledgerMountainAppearance())
        assertEquals(DarkMountainAppearance(collapsed = true, heightBasisPoints = 4_200), darkMountainAppearanceDecode(preferences.ledgerMountainAppearance()))
        preferences.setLedgerMountainAppearance(null)
        assertNull(preferences.ledgerMountainAppearance())
    }
}
