package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId

enum class DarkImportAccountLinkStatus {
    LINKED,
    MISSING,
    INACTIVE,
}

data class DarkImportAccountLink(
    val accountLinkKey: String,
    val label: String,
    val rowCount: Long,
    val mappedAccountId: AccountId?,
    val status: DarkImportAccountLinkStatus,
) {
    val isLinked: Boolean get() = status == DarkImportAccountLinkStatus.LINKED

    val statusLabel: String
        get() =
            when (status) {
                DarkImportAccountLinkStatus.LINKED -> "已关联"
                DarkImportAccountLinkStatus.INACTIVE -> "关联账户已停用"
                DarkImportAccountLinkStatus.MISSING -> "未关联"
            }
}

internal fun darkImportAccountLinkLabel(accountLinkKey: String): String = if (accountLinkKey == "statement") "账单账户" else accountLinkKey

sealed interface DarkImportAccountLinksResult {
    data class Loaded(
        val links: List<DarkImportAccountLink>,
        val accounts: List<DarkImportAccountOption>,
        val unlinkedRowCount: Int = 0,
    ) : DarkImportAccountLinksResult {
        val unmappedCount: Int get() = links.count { !it.isLinked }
    }

    data class Unavailable(
        val message: String,
    ) : DarkImportAccountLinksResult
}

sealed interface DarkImportLinkWriteResult {
    data class Saved(
        val accountId: AccountId,
    ) : DarkImportLinkWriteResult

    data class Failed(
        val message: String,
    ) : DarkImportLinkWriteResult
}
