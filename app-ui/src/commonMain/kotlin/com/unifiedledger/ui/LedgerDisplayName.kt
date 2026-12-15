package com.unifiedledger.ui

import com.unifiedledger.domain.LedgerId

/**
 * The default product ledger id. It stays the real persisted identity everywhere (database,
 * backup/restore keys and technical diagnostics) — only user-facing labels translate it.
 */
const val DEFAULT_PRODUCT_LEDGER_ID: String = "ledger-local-test"

/**
 * User-facing label for a ledger identity. The default product ledger id (and its common default
 * aliases) reads 「我的账本」; an id that is technical/engineering-style (prefixed machine ids,
 * test/preview fixtures, UUID-like tokens or lowercase separator ids) reads 「本地账本」; a custom
 * friendly name passes through unchanged. Chinese user copy should use this instead of rendering
 * `ledgerId.value` raw.
 */
fun ledgerDisplayName(ledgerId: LedgerId): String = ledgerDisplayName(ledgerId.value)

/** String overload of [ledgerDisplayName] for callers that only hold the persisted value. */
fun ledgerDisplayName(ledgerId: String): String {
    val value = ledgerId.trim()
    if (value.isEmpty()) return "本地账本"
    if (value in DEFAULT_LEDGER_PRODUCT_IDS) return "我的账本"
    if (isTechnicalLedgerId(value)) return "本地账本"
    return value
}

private val DEFAULT_LEDGER_PRODUCT_IDS: Set<String> =
    setOf(
        DEFAULT_PRODUCT_LEDGER_ID,
        "default",
        "default-ledger",
        "default-local",
        "ledger-default",
        "ledger-local",
        "ledger-local-default",
        "local",
        "local-default",
        "local-ledger",
    )

private val TECHNICAL_LEDGER_ID_PREFIXES: List<String> =
    listOf("ledger-", "ledger_", "test-", "test_", "preview-", "preview_", "smoke-", "fixture-", "seed-", "demo-", "local-", "default-")

private val TECHNICAL_LEDGER_ID_TOKENS: List<String> =
    listOf("test", "preview", "smoke", "fixture", "seed", "demo", "ledger")

private val UUID_LEDGER_ID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

private fun isTechnicalLedgerId(value: String): Boolean {
    val lower = value.lowercase()
    if (TECHNICAL_LEDGER_ID_PREFIXES.any { lower.startsWith(it) }) return true
    if (UUID_LEDGER_ID.matches(value)) return true
    if (TECHNICAL_LEDGER_ID_TOKENS.any { lower == it || lower.contains("-$it") || lower.contains("_$it") }) return true
    val machineStyle =
        value.all { character ->
            character.code < 128 && (character.isLetterOrDigit() || character == '-' || character == '_' || character == '.')
        }
    return machineStyle && value.any { it.isDigit() || it == '-' || it == '_' || it == '.' }
}
