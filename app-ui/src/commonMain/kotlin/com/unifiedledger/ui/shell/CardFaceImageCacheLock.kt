package com.unifiedledger.ui.shell

/** Monitor guarding the shared card-face bitmap cache across UI and background threads. */
internal expect class CardFaceImageCacheLock() {
    fun <T> withLock(block: () -> T): T
}
