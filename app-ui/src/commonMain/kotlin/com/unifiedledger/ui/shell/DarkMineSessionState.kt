package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.AccountId

/** Session, navigation and protected-operation guard state of [DarkMineController]. */
internal interface DarkMineSessionState {
    var step: DarkMineStep
    var activeSessionInputRef: String?
    var activeSessionFormatId: String?
    var accountLinks: List<DarkImportAccountLink>
    var accountLinkSelections: Map<String, AccountId>
    var accountLinkAccounts: List<DarkImportAccountOption>
    var unlinkedDefaultAccountId: AccountId?
    var unlinkedRowCount: Int
    var accountLinksLoading: Boolean
    var accountLinksError: String?
    var unlinkedAccountCreateBusy: Boolean
    var unlinkedCreateSuccessVersion: Int
    var linkBusyKeys: Set<String>
    var linkCreateSuccessVersions: Map<String, Int>
    var linkMessageTarget: DarkInlineCreateErrorTarget?
    var linkMessage: String?
    var sessionUndoBusy: Boolean
    var sessionUndoUnknown: Boolean
    var tagMerchantBusy: Boolean
    var backupRestoreBusy: Boolean
    var backupRestoreConfirming: Boolean
    var backupRestoreTerminal: Boolean
    var routeReplacementBusy: Boolean
    var routeReplacementUnresolved: Boolean
    var shellRestoreBlockKind: DarkShellRestoreBlockKind?
    var leavePending: Boolean
    var leaveConflict: Boolean
    var sessionSwitchPending: Boolean
    var restoreGeneration: Long
    var accountLinksLoadingOwner: Long?
    var unlinkedDefaultUserEdited: Boolean
}

internal class DarkMineSessionStateImpl : DarkMineSessionState {
    override var step by mutableStateOf(DarkMineStep.ENTRY)
    override var activeSessionInputRef by mutableStateOf<String?>(null)
    override var activeSessionFormatId by mutableStateOf<String?>(null)
    override var accountLinks by mutableStateOf<List<DarkImportAccountLink>>(emptyList())
    override var accountLinkSelections by mutableStateOf<Map<String, AccountId>>(emptyMap())
    override var accountLinkAccounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
    override var unlinkedDefaultAccountId by mutableStateOf<AccountId?>(null)
    override var unlinkedRowCount by mutableStateOf(0)
    override var accountLinksLoading by mutableStateOf(false)
    override var accountLinksError by mutableStateOf<String?>(null)
    override var unlinkedAccountCreateBusy by mutableStateOf(false)
    override var unlinkedCreateSuccessVersion by mutableStateOf(0)
    override var linkBusyKeys by mutableStateOf<Set<String>>(emptySet())
    override var linkCreateSuccessVersions by mutableStateOf<Map<String, Int>>(emptyMap())
    override var linkMessageTarget by mutableStateOf<DarkInlineCreateErrorTarget?>(null)
    override var linkMessage by mutableStateOf<String?>(null)
    override var sessionUndoBusy by mutableStateOf(false)
    override var sessionUndoUnknown by mutableStateOf(false)
    override var tagMerchantBusy by mutableStateOf(false)
    override var backupRestoreBusy by mutableStateOf(false)
    override var backupRestoreConfirming by mutableStateOf(false)
    override var backupRestoreTerminal by mutableStateOf(false)
    override var routeReplacementBusy by mutableStateOf(false)
    override var routeReplacementUnresolved by mutableStateOf(false)
    override var shellRestoreBlockKind by mutableStateOf<DarkShellRestoreBlockKind?>(null)
    override var leavePending by mutableStateOf(false)
    override var leaveConflict = false
    override var sessionSwitchPending by mutableStateOf(false)
    override var restoreGeneration = 0L
    override var accountLinksLoadingOwner: Long? = null
    override var unlinkedDefaultUserEdited = false
}
