package com.unifiedledger.data

/**
 * D-372 batch 5 / QR-04: the one fail-loud narrowing from a stored SQLite `INTEGER` to an `Int`.
 *
 * The record ordinal is a physical row index produced by the parsers (bounded by their own
 * physical-row limit), so it belongs in an `Int`. The stored column is an `INTEGER` that a
 * hand-edited or external database could hold anything in; narrowing silently would collide two
 * rows onto one ordinal, so an out-of-range value fails loud instead. The same rule applies to the
 * management list's `COUNT(*)` columns.
 *
 * `internal` (not file-private) so the session item store and the import review read adapter share
 * one definition instead of each keeping its own copy.
 */
internal fun narrowedInt(
    stored: Long,
    what: String,
): Int {
    require(stored in 0..Int.MAX_VALUE.toLong()) { "$what outside the supported Int range" }
    return stored.toInt()
}
