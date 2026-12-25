package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.domain.LedgerId

/** Structured key for write-success callback dedup (never a delimiter-joined string). */
internal data class RouteReplacementNotificationKey(
    val ledgerId: LedgerId,
    val requestId: ImportRequestId,
)
