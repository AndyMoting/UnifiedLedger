package com.unifiedledger.ui.shell

// Round 4 dark-shell import seam: the platform-neutral bridge between the 「我的」 screen and the
// existing P7-04 import spine. Nothing here bypasses the application layer: intake lands only
// pending_confirmation candidates, confirmation always goes through ConfirmImportCandidate with
// an explicit user action, and a thrown submit keeps the exact ImportCandidateConfirmRequest so
// the inline 「核对状态」 action replays the SAME request id/hash/time/fields/route sequence.

internal const val DARK_IMPORT_NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"
internal const val DARK_IMPORT_UNAVAILABLE_MESSAGE = "当前版本暂不支持导入账单"
internal const val DARK_IMPORT_READ_FAILED_MESSAGE = "待确认明细读取失败，请稍后再试"
internal const val DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请点「核对状态」确认，不要重复提交"
internal const val DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE = "修改入账方式的结果未确认，请稍后再核对；确认前不会重复提交入账"
internal const val DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE = "未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE = "明细内容已变化，未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_MISMATCH_MESSAGE = "入账方式与原操作不一致，未能确认修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE = "未找到该条明细，未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_CONFIRM_FAILED_MESSAGE = "暂时无法确认入账，请稍后再试"
internal const val DARK_IMPORT_IGNORE_FAILED_MESSAGE = "暂时无法忽略这条明细，请稍后再试"
internal const val DARK_IMPORT_PENDING_PAGE_SIZE: Long = 50L
internal const val DARK_IMPORT_PREVIEW_PAGE_SIZE: Long = 200L
internal const val DARK_IMPORT_CREATE_MAX_RETRIES = 2
internal const val DARK_IMPORT_PREVIEW_MAX_PAGES = 500
internal const val DARK_IMPORT_PENDING_MAX_PAGES = 2_000
internal const val DARK_IMPORT_REFUND_OPTION_PAGE_SIZE = 50
internal const val DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE = "保存账户关联失败，请稍后再试"
internal const val DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE = "新建账户失败，请稍后再试"
internal const val DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE = "分享文件已失效，请重新分享"
internal const val DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE = "退款原交易列表读取失败，请稍后重试"
internal const val DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE = "明细或入账方式已变化，请返回确认页重新选择后再入账"
internal const val DARK_IMPORT_BATCH_SELECTION_MISMATCH_MESSAGE = "所选明细与待处理批次不一致，请重新选择后重试"
internal const val DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE = "无法获取目标账户精度，请检查账户设置后重试"
