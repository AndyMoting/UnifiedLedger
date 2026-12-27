package com.unifiedledger.desktop

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.shell.DarkVoidRequestSnapshotProvider
import java.nio.file.Files
import java.util.prefs.AbstractPreferences
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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
