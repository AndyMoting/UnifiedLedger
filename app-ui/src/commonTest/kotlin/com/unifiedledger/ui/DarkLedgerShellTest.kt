package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.darkLedgerColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals

class DarkLedgerShellTest {
    @Test
    fun darkLedgerColorsMatchPrototypeTokens() {
        val colors = DarkLedgerColors()
        assertEquals(Color(0xFF0F1110), colors.bg)
        assertEquals(Color(0xFF0A0C0B), colors.bgDeep)
        assertEquals(Color(0xFF171A18), colors.surface)
        assertEquals(Color(0xFF202420), colors.surface2)
        assertEquals(Color(0xFF2B302B), colors.surface3)
        assertEquals(Color(0xED171A18), colors.surfaceGlass)
        assertEquals(Color(0xFFF1EFE8), colors.ink)
        assertEquals(Color(0xFFC5CAC2), colors.ink2)
        assertEquals(Color(0xFF9AA298), colors.muted)
        assertEquals(Color(0xFF8A938A), colors.faint)
        assertEquals(Color(0x17F1EFE8), colors.line)
        assertEquals(Color(0x2BF1EFE8), colors.line2)
        assertEquals(Color(0xFF8EA5FF), colors.accent)
        assertEquals(Color(0xFF7D95FF), colors.accentStrong)
        assertEquals(Color(0x267D95FF), colors.accentSoft)
        assertEquals(Color(0xFF0C1230), colors.accentOn)
        assertEquals(Color(0xFFB4C2FF), colors.accentText)
        assertEquals(Color(0xFFFF7C63), colors.signal)
        assertEquals(Color(0x26FF7C63), colors.signalSoft)
        assertEquals(Color(0xFF58C497), colors.green)
        assertEquals(Color(0xFFFF7C6D), colors.red)
        assertEquals(Color(0xFFD9AD65), colors.amber)
        assertEquals(Color(0xFF62B9A8), colors.teal)
        assertEquals(Color(0xFFB2A0E5), colors.violet)
        assertEquals(Color(0xFFE58A9F), colors.rose)
        assertEquals(Color(0xFF1E2220), colors.heroBg)
        assertEquals(Color(0xFFF6F3EA), colors.heroInk)
    }

    @Test
    fun darkShellTabsHaveExactlyThreeEntries() {
        assertEquals(
            listOf("账本", "资产", "我的"),
            DarkShellTab.entries.map { it.label },
        )
        assertEquals(
            listOf("账本（占位）", "资产（占位）", "我的（占位）"),
            DarkShellTab.entries.map { it.placeholderText },
        )
    }

    @Test
    fun darkLedgerColorSchemeMapsCoreRoles() {
        val colors = DarkLedgerColors()
        val scheme = darkLedgerColorScheme(colors)
        assertEquals(colors.bg, scheme.background)
        assertEquals(colors.ink, scheme.onBackground)
        assertEquals(colors.surface, scheme.surface)
        assertEquals(colors.ink, scheme.onSurface)
        assertEquals(colors.surface2, scheme.surfaceVariant)
        assertEquals(colors.ink2, scheme.onSurfaceVariant)
        assertEquals(colors.accent, scheme.primary)
        assertEquals(colors.accentOn, scheme.onPrimary)
        assertEquals(colors.signal, scheme.error)
        assertEquals(colors.line2, scheme.outline)
        assertEquals(colors.line, scheme.outlineVariant)
    }
}
