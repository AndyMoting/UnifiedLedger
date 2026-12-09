package com.unifiedledger.ui.theme

/**
 * The §4.3 category palette slot of one stable `CategoryId` (D-374 决定 7): built-in categories land on
 * their semantic slot, everything else on a deterministic hash slot, so the same id keeps the same
 * colour on every screen, across restarts, without persisting anything. Pure: it reads the id text and
 * nothing else — never an amount, never ledger data.
 *
 * The returned value is a 0-based index into `UiTokens.categorySlots` (the §4.3 table numbers its slots
 * from 1, so 餐饮 — table slot 2 — is index 1 here). 「未分类」 is a missing-value state and therefore
 * has no slot: callers must not ask for an empty id.
 */
fun categorySlot(
    categoryId: String,
    slotCount: Int = 8,
): Int {
    require(categoryId.isNotEmpty()) { "a category id is required to pick a palette slot" }
    require(slotCount > 0) { "a positive slot count is required" }
    BUILT_IN_CATEGORY_SLOTS[categoryId]?.let { slot -> return slot % slotCount }
    return (fnv1a32(categoryId) % slotCount.toUInt()).toInt()
}

/**
 * The built-in categories whose §4.3 semantic slot is known today, as 0-based `categorySlots` indexes
 * (table slot − 1). The DAO seed ids are the ones the catalog ships; S3 completes this table from the
 * full `defaultCatalogSeed` once every built-in category is visible to this layer (this pure function
 * deliberately reads no catalog).
 */
private val BUILT_IN_CATEGORY_SLOTS: Map<String, Int> =
    mapOf(
        // §4.3 槽 2 = 餐饮 → index 1.
        "expense-category-breakfast" to 1,
        "expense-category-food" to 1,
    )

/** FNV-1a over the id's UTF-8 bytes: stable across platforms, processes and releases. */
private fun fnv1a32(value: String): UInt {
    var hash = 2166136261u
    value.encodeToByteArray().forEach { byte ->
        hash = hash xor byte.toUByte().toUInt()
        hash *= 16777619u
    }
    return hash
}
