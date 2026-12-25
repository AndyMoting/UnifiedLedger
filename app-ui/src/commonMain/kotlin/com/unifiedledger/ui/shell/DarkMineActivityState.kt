package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.SelfEntryPrefill

internal const val DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE = "暂存修改保存失败，请稍后重试"
internal const val DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE = "保存勾选状态失败，请稍后重试"
internal const val DARK_IMPORT_LEAVE_UNKNOWN_BLOCKED_MESSAGE = "有提交结果未确认的明细，请先核对状态后再离开"
internal const val DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE = "正在处理入账请求，请稍候再离开"
internal const val DARK_IMPORT_LEAVE_CANCELLED_MESSAGE = "已取消离开，请稍后重试"
internal const val DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE = "明细或暂存修改已变化，请重新确认入账"
internal const val DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE = "还有未保存的暂存修改，请先保存或处理后再备份恢复"
internal const val DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE = "有提交结果未确认的明细，请先核对状态后再备份恢复"
internal const val DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE = "正在提交入账请求，请稍候再打开备份恢复"
internal const val DARK_MINE_MANAGEMENT_BLOCKED_MESSAGE = "正在处理其他操作，请稍候再切换"

internal const val DARK_MINE_APPEARANCE_CARD_KEY = "dark-appearance-card"
internal const val DARK_MINE_READABLE_EXPORT_CARD_KEY = "dark-readable-export-card"
internal const val DARK_MINE_BACKUP_RESTORE_CARD_KEY = "dark-backup-restore-card"
internal const val DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY = "dark-category-management-card"
internal const val DARK_MINE_TAG_MERCHANT_CARD_KEY = "dark-tag-merchant-card"
internal const val DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY = "dark-catalog-bootstrap"
internal const val DARK_MINE_IMPORT_SESSION_CARD_KEY = "dark-import-session-card"

/** The settings cards of the Mine entry screen, top to bottom. */
internal val DARK_MINE_SETTINGS_CARD_ORDER: List<String> =
    listOf(
        DARK_MINE_APPEARANCE_CARD_KEY,
        DARK_MINE_READABLE_EXPORT_CARD_KEY,
        DARK_MINE_BACKUP_RESTORE_CARD_KEY,
        DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY,
        DARK_MINE_TAG_MERCHANT_CARD_KEY,
        DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY,
    )

internal data class DarkImportActivityState(
    val inProgress: Boolean = false,
    val hasUnsavedDrafts: Boolean = false,
    val hasUnknownRequests: Boolean = false,
    val backupExportRunning: Boolean = false,
    val restorePreflightRunning: Boolean = false,
    val restoreConfirmRunning: Boolean = false,
    val categoryManagementBusy: Boolean = false,
    val templateDownloadRunning: Boolean = false,
    val importSessionBusy: Boolean = false,
    val importSessionUnknownPending: Boolean = false,
    val tagMerchantBusy: Boolean = false,
)

/** Late intake completion stashed while a protected sub-panel/operation is still active. */
internal data class DarkPendingCompletedImport(
    val sessionInputRef: String,
    val formatId: String,
    val selfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill>,
    val rejectedLines: List<String>,
    val rejectedCount: Int,
)

internal sealed interface DarkInlineCreateErrorTarget {
    data class AccountLink(
        val accountLinkKey: String,
    ) : DarkInlineCreateErrorTarget

    data object UnlinkedDefault : DarkInlineCreateErrorTarget
}
