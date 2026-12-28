package com.unifiedledger.ui.shell

/** Android actual: a JVM monitor serialises cache mutations. */
internal actual class CardFaceImageCacheLock actual constructor() {
    private val monitor = Any()

    actual fun <T> withLock(block: () -> T): T = synchronized(monitor) { block() }
}
