package com.unifiedledger.ui.shell

internal enum class DarkShellOverlay {
    ENTRY_SHEET,
    ROUTE_REPLACEMENT,
    ANNOTATION_EDIT,
    DETAIL,
    ACCOUNT,
    LENDING_POSITIONS,
    SEARCH,
    RECYCLE_BIN,
}

/**
 * One visibility predicate shared by draw order and Back dispatch. Recycle bin is the one
 * overlay that can be opened from Mine and must render above it; every other top overlay is
 * suppressed while Mine occupies the surface.
 */
internal fun darkShellOverlayVisible(
    overlay: DarkShellOverlay,
    showMine: Boolean,
): Boolean = !showMine || overlay == DarkShellOverlay.RECYCLE_BIN

internal fun darkShellTopOverlay(
    showEntrySheet: Boolean,
    hasSelectedDetail: Boolean,
    hasSelectedAccount: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean = false,
    showAnnotationEdit: Boolean = false,
    showRouteReplacement: Boolean = false,
    showLendingPositions: Boolean = false,
): DarkShellOverlay? =
    when {
        showEntrySheet -> DarkShellOverlay.ENTRY_SHEET
        showRouteReplacement -> DarkShellOverlay.ROUTE_REPLACEMENT
        showAnnotationEdit -> DarkShellOverlay.ANNOTATION_EDIT
        hasSelectedDetail -> DarkShellOverlay.DETAIL
        hasSelectedAccount -> DarkShellOverlay.ACCOUNT
        showLendingPositions -> DarkShellOverlay.LENDING_POSITIONS
        showSearch -> DarkShellOverlay.SEARCH
        showRecycleBin -> DarkShellOverlay.RECYCLE_BIN
        else -> null
    }

/** Draw order (lowest z first) matching [darkShellTopOverlay]'s back-dismissal priority. */
internal val darkShellOverlayRenderOrder: List<DarkShellOverlay> =
    listOf(
        DarkShellOverlay.RECYCLE_BIN,
        DarkShellOverlay.SEARCH,
        DarkShellOverlay.LENDING_POSITIONS,
        DarkShellOverlay.ACCOUNT,
        DarkShellOverlay.DETAIL,
        DarkShellOverlay.ANNOTATION_EDIT,
        DarkShellOverlay.ROUTE_REPLACEMENT,
        DarkShellOverlay.ENTRY_SHEET,
    )

/** Whether Back must be ignored for the current overlay while an in-flight write is submitting. */
internal fun darkShellOverlayDismissBlocked(
    overlay: DarkShellOverlay?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    annotationSubmitting: Boolean = false,
    routeReplacementBusy: Boolean = false,
    routeReplacementUnresolved: Boolean = false,
    quickEntryBusy: Boolean = false,
    quickEntryUnknownCommit: Boolean = false,
    accountBusy: Boolean = false,
): Boolean =
    when (overlay) {
        DarkShellOverlay.DETAIL -> detailSubmitting
        DarkShellOverlay.RECYCLE_BIN -> recycleSubmitting
        DarkShellOverlay.ANNOTATION_EDIT -> annotationSubmitting
        DarkShellOverlay.ROUTE_REPLACEMENT -> routeReplacementBusy || routeReplacementUnresolved
        DarkShellOverlay.ENTRY_SHEET -> quickEntryBusy || quickEntryUnknownCommit
        DarkShellOverlay.ACCOUNT -> accountBusy
        else -> false
    }

internal fun darkRouteReplacementSheetVisible(
    entryVisible: Boolean,
    loading: Boolean,
    unresolved: Boolean,
): Boolean = entryVisible || loading || unresolved
