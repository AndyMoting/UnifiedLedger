package com.unifiedledger.desktop

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.AmbientMode
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.FeedbackCapabilities
import com.unifiedledger.ui.FeedbackPolicy
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.resolveDarkMode
import com.unifiedledger.ui.shell.DarkVoidRequestSnapshotProvider
import java.nio.file.Files
import java.util.prefs.AbstractPreferences
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 1 Lane 1B: the Desktop root mounts the shared dark shell over the existing
 * LedgerLeaseScope, and its Preferences-backed appearance port persists fail-closed.
 */
class DesktopShellMigrationTest {
    @Test
    fun appearancePreferencesDefaultsAreFailClosed() {
        val preferences = DesktopAppearancePreferences(InMemoryPreferences())
        assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        assertFalse(preferences.amountMasked())
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        assertFalse(preferences.reducedMotion())
        assertTrue(preferences.hapticFeedback())
        assertFalse(preferences.soundFeedback())
        assertEquals(AmbientMode.Off, preferences.ambientMode())
    }

    @Test
    fun appearancePreferencesPersistAcrossInstances() {
        val store = InMemoryPreferences()
        val first = DesktopAppearancePreferences(store)
        first.setAppearance(AppearanceMode.Dark)
        first.setAmountMasked(true)

        val second = DesktopAppearancePreferences(store)
        assertEquals(AppearanceMode.Dark, second.appearance())
        assertTrue(second.amountMasked())
        assertEquals(
            AppearanceMode.Dark.name,
            store.get(DesktopAppearancePreferences.KEY_APPEARANCE, null),
        )
        assertTrue(store.getBoolean(DesktopAppearancePreferences.KEY_AMOUNT_MASKED, false))
    }

    @Test
    fun ambientModePersistsRoundTripsAndCorruptValuesFailClosedToOff() {
        val store = InMemoryPreferences()
        assertEquals(AmbientMode.Off, DesktopAppearancePreferences(store).ambientMode())
        for (mode in AmbientMode.entries) {
            val preferences = DesktopAppearancePreferences(store)
            preferences.setAmbientMode(mode)
            assertEquals(mode.storedToken, store.get(DesktopAppearancePreferences.KEY_AMBIENT_MODE, null))
            assertEquals(mode, DesktopAppearancePreferences(store).ambientMode())
        }
        for (corrupt in listOf("", " ", "live_weather", "{bad", "unknown")) {
            store.put(DesktopAppearancePreferences.KEY_AMBIENT_MODE, corrupt)
            assertEquals(AmbientMode.Off, DesktopAppearancePreferences(store).ambientMode(), "stored $corrupt")
        }
        store.remove(DesktopAppearancePreferences.KEY_AMBIENT_MODE)
        assertEquals(AmbientMode.Off, DesktopAppearancePreferences(store).ambientMode())
    }

    @Test
    fun appearancePreferencesTreatUnknownStoredValueAsFollowSystem() {
        val store = InMemoryPreferences()
        store.put(DesktopAppearancePreferences.KEY_APPEARANCE, "Sepia")
        assertEquals(AppearanceMode.FollowSystem, DesktopAppearancePreferences(store).appearance())
    }

    @Test
    fun stylePresetNormalizesToUnifiedThemeAcrossInstances() {
        for (preset in UiStylePreset.entries) {
            val store = InMemoryPreferences()
            val first = DesktopAppearancePreferences(store)
            first.setStylePreset(preset)

            assertEquals(UiStylePreset.IOS, first.stylePreset())
            assertEquals(
                UiStylePreset.IOS.name,
                store.get(DesktopAppearancePreferences.KEY_STYLE_PRESET, null),
            )
            val second = DesktopAppearancePreferences(store)
            assertEquals(UiStylePreset.IOS, second.stylePreset())
            assertEquals(AppearanceMode.FollowSystem, second.appearance())
        }
    }

    @Test
    fun stylePresetTreatsUnknownStoredValueAsIos() {
        val store = InMemoryPreferences()
        store.put(DesktopAppearancePreferences.KEY_STYLE_PRESET, "Fluent")
        assertEquals(UiStylePreset.IOS, DesktopAppearancePreferences(store).stylePreset())
        assertEquals(UiStylePreset.IOS, DesktopAppearancePreferences.readStylePreset("Fluent"))
    }

    @Test
    fun legacyBlankAndUnknownStyleValuesAllResolveToIosAcrossInstances() {
        for (stored in listOf(null, "", " ", "DEFAULT", "NOTHING", "IOS", "Fluent", "ios", "unknown")) {
            val store = InMemoryPreferences()
            if (stored != null) {
                store.put(DesktopAppearancePreferences.KEY_STYLE_PRESET, stored)
            }
            val preferences = DesktopAppearancePreferences(store)
            assertEquals(UiStylePreset.IOS, preferences.stylePreset(), "stored token $stored")
            assertEquals(UiStylePreset.IOS, DesktopAppearancePreferences.readStylePreset(stored))
            assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        }
    }

    @Test
    fun followSystemAndManualLightDarkChoicesPersistAcrossInstances() {
        for (mode in AppearanceMode.entries) {
            val store = InMemoryPreferences()
            DesktopAppearancePreferences(store).setAppearance(mode)
            val restored = DesktopAppearancePreferences(store)
            assertEquals(mode, restored.appearance())
            assertEquals(mode.name, store.get(DesktopAppearancePreferences.KEY_APPEARANCE, null))
            assertEquals(resolveDarkMode(mode, systemDark = true), resolveDarkMode(restored.appearance(), systemDark = true))
            assertEquals(resolveDarkMode(mode, systemDark = false), resolveDarkMode(restored.appearance(), systemDark = false))
        }
        // Manual light/dark never follow later system changes.
        assertFalse(resolveDarkMode(AppearanceMode.Light, systemDark = true))
        assertTrue(resolveDarkMode(AppearanceMode.Dark, systemDark = false))
    }

    @Test
    fun reducedMotionHapticAndSoundPreferencesPersistAcrossInstances() {
        val store = InMemoryPreferences()
        val first = DesktopAppearancePreferences(store)
        first.setReducedMotion(true)
        first.setHapticFeedback(false)
        first.setSoundFeedback(true)

        val second = DesktopAppearancePreferences(store)
        assertTrue(second.reducedMotion())
        assertFalse(second.hapticFeedback())
        assertTrue(second.soundFeedback())
        assertTrue(store.getBoolean(DesktopAppearancePreferences.KEY_REDUCED_MOTION, false))
        assertFalse(store.getBoolean(DesktopAppearancePreferences.KEY_HAPTIC_FEEDBACK, true))
        assertTrue(store.getBoolean(DesktopAppearancePreferences.KEY_SOUND_FEEDBACK, false))
        // Each flag flips back independently and still round-trips.
        second.setReducedMotion(false)
        second.setHapticFeedback(true)
        second.setSoundFeedback(false)
        val third = DesktopAppearancePreferences(store)
        assertFalse(third.reducedMotion())
        assertTrue(third.hapticFeedback())
        assertFalse(third.soundFeedback())
    }

    @Test
    fun ledgerMountainAppearanceRoundTripsClearsAndStaysIsolatedFromOtherKeys() {
        val store = InMemoryPreferences()
        val first = DesktopAppearancePreferences(store)
        assertNull(first.ledgerMountainAppearance())

        val encoded = "v1.expanded.4200"
        first.setAppearance(AppearanceMode.Dark)
        first.setAmountMasked(true)
        first.setAccountCardFace("acct-1", "face-a")
        first.setLedgerMountainAppearance(encoded)

        assertEquals(encoded, store.get(DesktopAppearancePreferences.KEY_LEDGER_MOUNTAIN, null))
        assertTrue(
            DesktopAppearancePreferences.KEY_LEDGER_MOUNTAIN !in
                listOf(
                    DesktopAppearancePreferences.KEY_APPEARANCE,
                    DesktopAppearancePreferences.KEY_AMOUNT_MASKED,
                    DesktopAppearancePreferences.KEY_STYLE_PRESET,
                    DesktopAppearancePreferences.KEY_REDUCED_MOTION,
                    DesktopAppearancePreferences.KEY_HAPTIC_FEEDBACK,
                    DesktopAppearancePreferences.KEY_SOUND_FEEDBACK,
                    DesktopAppearancePreferences.CARD_FACE_KEY_PREFIX + "acct-1",
                ),
        )
        // Writing the mountain token never rewrites or collides with other preference keys.
        assertEquals(AppearanceMode.Dark.name, store.get(DesktopAppearancePreferences.KEY_APPEARANCE, null))
        assertTrue(store.getBoolean(DesktopAppearancePreferences.KEY_AMOUNT_MASKED, false))
        assertEquals("face-a", store.get(DesktopAppearancePreferences.CARD_FACE_KEY_PREFIX + "acct-1", null))

        val second = DesktopAppearancePreferences(store)
        assertEquals(encoded, second.ledgerMountainAppearance())
        assertEquals(AppearanceMode.Dark, second.appearance())
        assertTrue(second.amountMasked())
        assertEquals("face-a", second.accountCardFace("acct-1"))

        // Null removes the key from disk and reloads as absent without touching other settings.
        second.setLedgerMountainAppearance(null)
        assertNull(store.get(DesktopAppearancePreferences.KEY_LEDGER_MOUNTAIN, null))
        val third = DesktopAppearancePreferences(store)
        assertNull(third.ledgerMountainAppearance())
        assertEquals(AppearanceMode.Dark, third.appearance())
        assertTrue(third.amountMasked())
        assertEquals("face-a", third.accountCardFace("acct-1"))

        // A later write on another key does not resurrect the cleared mountain token.
        third.setAmountMasked(false)
        assertNull(DesktopAppearancePreferences(store).ledgerMountainAppearance())
        assertFalse(DesktopAppearancePreferences(store).amountMasked())
    }

    @Test
    fun privacyMaskStaysIndependentFromAppearanceStyleAndFeedbackPreferences() {
        val store = InMemoryPreferences()
        val first = DesktopAppearancePreferences(store)
        first.setAmountMasked(true)
        first.setAppearance(AppearanceMode.Light)
        first.setStylePreset(UiStylePreset.DEFAULT)
        first.setReducedMotion(true)
        first.setHapticFeedback(false)
        first.setSoundFeedback(true)

        val restored = DesktopAppearancePreferences(store)
        assertTrue(restored.amountMasked())
        assertEquals(AppearanceMode.Light, restored.appearance())
        assertEquals(UiStylePreset.IOS, restored.stylePreset())
        assertTrue(restored.reducedMotion())
        assertFalse(restored.hapticFeedback())
        assertTrue(restored.soundFeedback())
        restored.setAmountMasked(false)
        assertEquals(AppearanceMode.Light, restored.appearance())
        assertEquals(UiStylePreset.IOS, restored.stylePreset())
        assertTrue(restored.reducedMotion())
        assertFalse(DesktopAppearancePreferences(store).amountMasked())
    }

    @Test
    fun dashboardLayoutPreferenceRoundTripsPersistsAndStaysIsolated() {
        val store = InMemoryPreferences()
        val first = DesktopAppearancePreferences(store)
        assertNull(first.dashboardLayout())

        val encoded = "v1:summary=1,trend=0,category=1,budget=1"
        first.setDashboardLayout(encoded)
        assertEquals(encoded, first.dashboardLayout())
        assertEquals(encoded, store.get(DesktopAppearancePreferences.KEY_DASHBOARD_LAYOUT, null))

        // Other preferences are unaffected by the dashboard layout write and vice versa.
        assertEquals(AppearanceMode.FollowSystem, first.appearance())
        assertFalse(first.amountMasked())
        assertEquals(UiStylePreset.IOS, first.stylePreset())
        assertFalse(first.reducedMotion())
        assertTrue(first.hapticFeedback())
        assertFalse(first.soundFeedback())
        first.setAppearance(AppearanceMode.Dark)
        first.setAmountMasked(true)
        assertEquals(encoded, first.dashboardLayout())

        val restored = DesktopAppearancePreferences(store)
        assertEquals(encoded, restored.dashboardLayout())
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())

        // Clearing removes the key instead of persisting a literal "null".
        restored.setDashboardLayout(null)
        assertNull(restored.dashboardLayout())
        assertNull(store.get(DesktopAppearancePreferences.KEY_DASHBOARD_LAYOUT, null))
        assertNull(DesktopAppearancePreferences(store).dashboardLayout())

        // A separate preference store never shares this layout.
        val other = DesktopAppearancePreferences(InMemoryPreferences())
        assertNull(other.dashboardLayout())
        other.setDashboardLayout("v1:budget=0")
        assertNull(DesktopAppearancePreferences(store).dashboardLayout())
        assertEquals("v1:budget=0", other.dashboardLayout())
    }

    @Test
    fun desktopFeedbackPolicyIsACleanNoOpWithoutHardwareCapabilities() {
        assertFalse(FeedbackCapabilities.None.haptics)
        assertFalse(FeedbackCapabilities.None.sound)
        val store = InMemoryPreferences()
        val preferences = DesktopAppearancePreferences(store)
        preferences.setHapticFeedback(true)
        preferences.setSoundFeedback(true)
        val policy = FeedbackPolicy.resolve(preferences = preferences, capabilities = FeedbackCapabilities.None)
        assertFalse(policy.reducedMotionActive)
        assertFalse(policy.hapticActive)
        assertFalse(policy.soundActive)
        var hapticCalls = 0
        var soundCalls = 0
        assertEquals(0, policy.emitConfirmation(onHaptic = { hapticCalls++ }, onSound = { soundCalls++ }))
        assertEquals(0, hapticCalls)
        assertEquals(0, soundCalls)
        assertTrue(policy.staticPressedStateVisible)
        // The system reduced-motion signal still combines cleanly on desktop.
        assertTrue(policy.withSystemReducedMotion(true).reducedMotionActive)
    }

    @Test
    fun desktopDarkShellGatewaysWireTheActiveLeaseScope() {
        val directory = Files.createTempDirectory("desktop-dark-shell-")
        val url = "jdbc:sqlite:${directory.resolve("ledger.db").absolutePathString()}"
        var opened: CloseableLedgerGraph? = null
        val controller =
            DesktopStartupController(
                openDatabase = {
                    openDesktopLedger(url).also { opened = it }
                },
            )
        try {
            controller.start()
            assertEquals(P503StartupState.Ready, controller.state)
            val leaseScope = assertNotNull(controller.ledger)
            val gateways = desktopDarkShellGateways(leaseScope)

            val ledgerId = LedgerId(PRODUCT_LEDGER_ID)
            assertEquals(ledgerId, gateways.readGateway.ledgerId)
            assertEquals(ledgerId, gateways.entryGateway.currentLedgerId)
            assertTrue(gateways.calendarGateway.available)
            assertEquals(ledgerId, gateways.calendarGateway.ledgerId)
            assertTrue(gateways.catalogGateway.available)
            assertTrue(gateways.lendingGateway.available)
            assertFalse(gateways.readableExportGateway.available)

            val snapshotProvider = gateways.readGateway as? DarkVoidRequestSnapshotProvider
            assertNotNull(snapshotProvider)
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED)
            val transactionId = TransactionId("tx-desktop-shell-1")
            val voidSnapshot = snapshotProvider.requestVoidSnapshot(transactionId, reason)
            assertEquals(TransactionVoidFactKind.VOID, voidSnapshot?.factKind)
            assertEquals(ledgerId, voidSnapshot?.ledgerId)
            val restoreSnapshot = gateways.readGateway.requestRestoreSnapshot(transactionId, reason)
            assertEquals(TransactionVoidFactKind.RESTORE, restoreSnapshot?.factKind)
            assertEquals(ledgerId, restoreSnapshot?.ledgerId)
        } finally {
            opened?.close?.invoke()
        }
    }
}

/** Minimal in-memory Preferences node so tests never touch the user's real preference store. */
private class InMemoryPreferences(
    parent: AbstractPreferences? = null,
    name: String = "",
) : AbstractPreferences(parent, name) {
    private val values = mutableMapOf<String, String>()
    private val childNodes = mutableMapOf<String, InMemoryPreferences>()

    override fun putSpi(
        key: String,
        value: String,
    ) {
        values[key] = value
    }

    override fun getSpi(key: String): String? = values[key]

    override fun removeSpi(key: String) {
        values.remove(key)
    }

    override fun removeNodeSpi() = Unit

    override fun keysSpi(): Array<String> = values.keys.toTypedArray()

    override fun childSpi(name: String): AbstractPreferences = childNodes.getOrPut(name) { InMemoryPreferences(this, name) }

    override fun childrenNamesSpi(): Array<String> = childNodes.keys.toTypedArray()

    override fun flushSpi() = Unit

    override fun syncSpi() = Unit
}
