package com.unifiedledger.ui.shell

import com.unifiedledger.application.EntryType
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.ShareRejectionReason

internal data class DarkShellExternalNavOutcome(
    val selectedTab: DarkShellTab,
    val showMine: Boolean,
    val showEntrySheet: Boolean,
    val showSearch: Boolean,
    val clearDetail: Boolean,
    val clearAccount: Boolean,
    val resetLedgerMonth: Boolean,
    val pendingShareDeliveryId: String? = null,
    val pendingEntryType: EntryType? = null,
)

internal fun darkEntryKindForEntryType(type: EntryType?): DarkEntryKind =
    when (type) {
        EntryType.INCOME -> DarkEntryKind.INCOME
        EntryType.TRANSFER -> DarkEntryKind.TRANSFER
        else -> DarkEntryKind.EXPENSE
    }

internal fun darkEncodeExternalNavigationRequest(request: ExternalNavigationRequest?): String? =
    when (request) {
        null -> null
        is ExternalNavigationRequest.OpenNewEntry -> "entry:${request.type.name}"
        is ExternalNavigationRequest.OpenImport -> "import:${request.deliveryId}"
        ExternalNavigationRequest.OpenCurrentMonth -> "month"
        ExternalNavigationRequest.OpenImportTab -> "import_tab"
    }

internal fun darkDecodeExternalNavigationRequest(encoded: String?): ExternalNavigationRequest? {
    if (encoded.isNullOrEmpty()) return null
    return when {
        encoded == "month" -> ExternalNavigationRequest.OpenCurrentMonth
        encoded == "import_tab" -> ExternalNavigationRequest.OpenImportTab
        encoded.startsWith("entry:") ->
            EntryType.entries
                .firstOrNull { it.name == encoded.removePrefix("entry:") }
                ?.let { type -> ExternalNavigationRequest.OpenNewEntry(type) }
        encoded.startsWith("import:") ->
            encoded.removePrefix("import:").takeIf { it.isNotEmpty() }?.let { deliveryId ->
                ExternalNavigationRequest.OpenImport(deliveryId)
            }
        else -> null
    }
}

/** The retained share delivery id a replaced deferred inbound request must release. */
internal fun darkReleasedShareDeliveryOnReplace(
    previous: ExternalNavigationRequest?,
    next: ExternalNavigationRequest?,
): String? {
    val previousId = (previous as? ExternalNavigationRequest.OpenImport)?.deliveryId ?: return null
    val nextId = (next as? ExternalNavigationRequest.OpenImport)?.deliveryId
    return previousId.takeIf { it != nextId }
}

/**
 * M-05: when deferring an incoming request, release ONLY a previously deferred, un-claimed share
 * request being replaced. The share delivery Mine already claimed/consumes is never released here;
 * it settles strictly by consumption completion or explicit user discard.
 */
internal fun darkReleasedShareDeliveryOnDefer(
    deferredRequest: ExternalNavigationRequest?,
    incomingRequest: ExternalNavigationRequest,
    claimedShareDeliveryId: String?,
): String? {
    val replaced = darkReleasedShareDeliveryOnReplace(deferredRequest, incomingRequest) ?: return null
    if (replaced == claimedShareDeliveryId) return null
    return replaced
}

internal fun darkShellMineReadinessPending(
    showMine: Boolean,
    mineReady: Boolean,
): Boolean = showMine && !mineReady

/** The next quick-entry request sequence: every accepted shortcut re-initializes a clean form. */
internal fun darkNextEntrySheetRequestKey(
    request: ExternalNavigationRequest,
    currentKey: Int,
): Int = if (resolveDarkShellExternalNavigation(DarkShellTab.LEDGER, request).showEntrySheet) currentKey + 1 else currentKey

/** Settles a delivered share only when the completion still matches the retained delivery id. */
internal fun darkSettleShareDeliveryId(
    currentDeliveryId: String?,
    settledDeliveryId: String?,
): String? = if (currentDeliveryId != null && currentDeliveryId == settledDeliveryId) null else currentDeliveryId

internal fun resolveDarkShellExternalNavigation(
    currentTab: DarkShellTab,
    request: ExternalNavigationRequest,
): DarkShellExternalNavOutcome =
    when (request) {
        is ExternalNavigationRequest.OpenNewEntry ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = false,
                showEntrySheet = true,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
                pendingEntryType = request.type,
            )
        is ExternalNavigationRequest.OpenImport ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = true,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
                pendingShareDeliveryId = request.deliveryId,
            )
        ExternalNavigationRequest.OpenImportTab ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = true,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
            )
        ExternalNavigationRequest.OpenCurrentMonth ->
            DarkShellExternalNavOutcome(
                selectedTab = DarkShellTab.LEDGER,
                showMine = false,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = true,
            )
    }

internal fun darkShareRejectionMessage(reason: ShareRejectionReason): String =
    when (reason) {
        ShareRejectionReason.UNSUPPORTED_ACTION -> "无法接收分享：暂仅支持单文件分享导入"
        ShareRejectionReason.MISSING_STREAM -> "无法接收分享：未找到可导入的账单文件"
        ShareRejectionReason.MULTIPLE_STREAMS -> "无法接收分享：一次仅支持导入单个账单文件"
        ShareRejectionReason.CONFLICTING_STREAM -> "无法接收分享：分享内容包含冲突的文件信息"
        ShareRejectionReason.NON_CONTENT_URI -> "无法接收分享：不支持该文件来源"
        ShareRejectionReason.STREAM_NOT_READABLE -> "无法接收分享：没有该文件的读取权限，请重新分享"
        ShareRejectionReason.MALFORMED_EXTRAS -> "无法接收分享：分享信息不完整，请重新分享"
        ShareRejectionReason.DECLARED_SIZE_EXCEEDS_LIMIT -> "无法接收分享：文件超过 16 MiB 上限"
        ShareRejectionReason.NOT_A_SHARE -> "无法接收分享：未识别到有效的分享文件"
    }
