package com.unifiedledger.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import com.unifiedledger.application.backup.BackupPreflightRejection
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.ui.components.hig.HigBannerAnnouncement
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.higBannerAnnouncement
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_CANCEL
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_CONFIRM
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_EDIT_TITLE
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_MERCHANTS_LOADING
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_MERCHANT_SECTION
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_NO_MERCHANT
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_REPLACEMENT_STATEMENT
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_SUBMITTING
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_TAGS_EMPTY
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_TAGS_LOADING
import com.unifiedledger.ui.hig.screens.HIG_ANNOTATION_TAG_SECTION
import com.unifiedledger.ui.hig.screens.HIG_BACKUP_EXPORT_CONFIRM
import com.unifiedledger.ui.hig.screens.HIG_BACKUP_EXPORT_RUNNING
import com.unifiedledger.ui.hig.screens.HIG_BACKUP_EXPORT_TITLE
import com.unifiedledger.ui.hig.screens.HIG_READABLE_EXPORT_CANCEL
import com.unifiedledger.ui.hig.screens.HIG_READABLE_EXPORT_START
import com.unifiedledger.ui.hig.screens.HIG_READABLE_EXPORT_TITLE
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_CONFIRM_ACTION
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_CONFIRM_RUNNING
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_CONFIRM_TITLE
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_PREFLIGHT_ACTION
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_PREFLIGHT_RUNNING
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_REASON_SECTION
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_REVALIDATION_LABEL
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_ROW_MISSING
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_SWITCH_ACTION
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_TERMINAL_EXIT
import com.unifiedledger.ui.hig.screens.HIG_RESTORE_TITLE
import com.unifiedledger.ui.hig.screens.HIG_SMALL_PAGE_BACK
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_ADOPT
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_DISCARD
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_ERROR
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_EXIT
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_POINTER_MISSING
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_READY
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_RETRY
import com.unifiedledger.ui.hig.screens.HIG_STARTUP_STARTING
import com.unifiedledger.ui.hig.screens.HIG_VOID_CANCEL
import com.unifiedledger.ui.hig.screens.HIG_VOID_CONFIRM_ACTION
import com.unifiedledger.ui.hig.screens.HIG_VOID_CONFIRM_TITLE
import com.unifiedledger.ui.hig.screens.HIG_VOID_REASON_SECTION
import com.unifiedledger.ui.hig.screens.higAnnotationOutcomeKind
import com.unifiedledger.ui.hig.screens.higAnnotationTagSelectionRole
import com.unifiedledger.ui.hig.screens.higBackupExportOutcomeKind
import com.unifiedledger.ui.hig.screens.higBackupExportPrimaryVariant
import com.unifiedledger.ui.hig.screens.higReadableExportOutcomeKind
import com.unifiedledger.ui.hig.screens.higReadableExportPrimaryVariant
import com.unifiedledger.ui.hig.screens.higRestoreConfirmVariant
import com.unifiedledger.ui.hig.screens.higRestorePreflightOutcomeKind
import com.unifiedledger.ui.hig.screens.higRestoreSwitchOutcomeKind
import com.unifiedledger.ui.hig.screens.higRestoreSwitchVariant
import com.unifiedledger.ui.hig.screens.higStartupLiveRegion
import com.unifiedledger.ui.hig.screens.higStartupMessage
import com.unifiedledger.ui.hig.screens.higVoidConfirmVariant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * S4-2's presentation projections (G2/G3/G5/G6 of `local/artifacts/hig-s4-2/task-book.md`). The
 * eight faces of this batch are thin renderers over the P8 bodies' own pure decisions, so the
 * reachable claims without a Compose harness are: the verbatim copy (D-S4-2-2/D-S4-2-4), the
 * §9.21 banner role a typed outcome takes, the §9.13 variant a dangerous action takes (D-S4-2-3) and
 * the on/off role of a tag row (D-S4-2-6). Nothing here touches an existing assertion.
 */
class HigS4SmallScreensTest {
    @Test
    fun theStartupFaceKeepsEveryWaitSentenceAndItsUrgency() {
        // D-S4-2-4: the device readiness contract keeps every sentence a wait-for-text traversal can
        // read, and the §9.19/§9.21 skins keep the P8 body's live-region urgency.
        assertEquals("正在打开本地账本…", HIG_STARTUP_STARTING)
        assertEquals(HIG_STARTUP_STARTING, higStartupMessage(P503StartupState.Starting))
        assertEquals(LiveRegionMode.Polite, higStartupLiveRegion(P503StartupState.Starting))

        assertEquals("本地账本已就绪", HIG_STARTUP_READY)
        assertEquals(HIG_STARTUP_READY, higStartupMessage(P503StartupState.Ready))
        assertNull(higStartupLiveRegion(P503StartupState.Ready))

        assertEquals("无法打开本地账本（本地数据库不可用）", HIG_STARTUP_ERROR)
        assertEquals(HIG_STARTUP_ERROR, higStartupMessage(P503StartupState.StartupError))
        assertEquals(LiveRegionMode.Assertive, higStartupLiveRegion(P503StartupState.StartupError))

        val pointerless =
            P503StartupState.PointerRecovery(
                PointerMissingRecoveryState(
                    candidates = listOf(PointerRecoveryCandidate(1, PointerRecoveryCandidateVerdict.Adoptable)),
                    adoptableGeneration = 1,
                    legacyUpgradeAvailable = true,
                ),
            )
        assertEquals("无法打开本地账本：缺少活动代指针，但磁盘上存在候选代目录。", HIG_STARTUP_POINTER_MISSING)
        assertEquals(HIG_STARTUP_POINTER_MISSING, higStartupMessage(pointerless))
        assertEquals(LiveRegionMode.Assertive, higStartupLiveRegion(pointerless))
    }

    @Test
    fun theStartupKeysAreTheExistingProductWords() {
        assertEquals("重试", HIG_STARTUP_RETRY)
        assertEquals("退出", HIG_STARTUP_EXIT)
        assertEquals("采纳通过验证的代目录", HIG_STARTUP_ADOPT)
        assertEquals("废弃无法验证的代目录并重跑旧库升级", HIG_STARTUP_DISCARD)
    }

    @Test
    fun everySmallPageKeepsItsExistingProductTitleAndExit() {
        assertEquals("导出备份", HIG_BACKUP_EXPORT_TITLE)
        assertEquals("导出账目", HIG_READABLE_EXPORT_TITLE)
        assertEquals("恢复备份", HIG_RESTORE_TITLE)
        assertEquals("恢复交易", HIG_RESTORE_CONFIRM_TITLE)
        assertEquals("作废交易", HIG_VOID_CONFIRM_TITLE)
        assertEquals("标签与商家", HIG_ANNOTATION_EDIT_TITLE)
        assertEquals("返回", HIG_SMALL_PAGE_BACK)
        assertEquals("退出", HIG_RESTORE_TERMINAL_EXIT)
    }

    @Test
    fun everySmallPageKeepsTheExistingSentenceOfItsActions() {
        // D-S4-2-2: no new copy — each key/caption is the P8 body's own literal.
        assertEquals("开始导出", HIG_BACKUP_EXPORT_CONFIRM)
        assertEquals("正在导出…", HIG_BACKUP_EXPORT_RUNNING)
        assertEquals("开始导出", HIG_READABLE_EXPORT_START)
        assertEquals("取消导出", HIG_READABLE_EXPORT_CANCEL)
        assertEquals("读取备份", HIG_RESTORE_PREFLIGHT_ACTION)
        assertEquals("确认替换当前账本并恢复", HIG_RESTORE_SWITCH_ACTION)
        assertEquals("正在读取备份容器…", HIG_RESTORE_PREFLIGHT_RUNNING)
        assertEquals("正在切换账本，请勿离开…", HIG_RESTORE_CONFIRM_RUNNING)
        assertEquals("作废原因", HIG_VOID_REASON_SECTION)
        assertEquals("确认作废", HIG_VOID_CONFIRM_ACTION)
        assertEquals("取消", HIG_VOID_CANCEL)
        assertEquals("恢复原因", HIG_RESTORE_REASON_SECTION)
        assertEquals("目录重校验", HIG_RESTORE_REVALIDATION_LABEL)
        assertEquals("确认恢复", HIG_RESTORE_CONFIRM_ACTION)
        assertEquals("无法定位该交易（回收站数据已刷新）。", HIG_RESTORE_ROW_MISSING)
        assertEquals("本次选择会整体替换该交易的标签与商家；修改不影响金额、分录与余额。", HIG_ANNOTATION_REPLACEMENT_STATEMENT)
        assertEquals("标签（可选，可多选）", HIG_ANNOTATION_TAG_SECTION)
        assertEquals("商家（可选，最多一个）", HIG_ANNOTATION_MERCHANT_SECTION)
        assertEquals("不关联商家", HIG_ANNOTATION_NO_MERCHANT)
        assertEquals("标签目录载入中…", HIG_ANNOTATION_TAGS_LOADING)
        assertEquals("当前没有可选的标签。", HIG_ANNOTATION_TAGS_EMPTY)
        assertEquals("商家目录载入中…", HIG_ANNOTATION_MERCHANTS_LOADING)
        assertEquals("取消", HIG_ANNOTATION_CANCEL)
        assertEquals("确认修改", HIG_ANNOTATION_CONFIRM)
        assertEquals("提交中…", HIG_ANNOTATION_SUBMITTING)
    }

    @Test
    fun theOutcomeBannersSplitOnTheSameErrorFactAsTheP8Bodies() {
        // G1/G3: each face reuses its P8 body's own `*IsError` projection, so the ink and the
        // §9.21 kind can never disagree with what P8 renders for the same typed outcome.
        assertNull(higBackupExportOutcomeKind(null))
        assertEquals(HigBannerKind.Info, higBackupExportOutcomeKind(BackupExportResult.Succeeded(1_024L)))
        assertEquals(
            HigBannerKind.Error,
            higBackupExportOutcomeKind(BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY)),
        )

        assertNull(higReadableExportOutcomeKind(null))
        assertEquals(HigBannerKind.Info, higReadableExportOutcomeKind(ReadableLedgerExportResult.Cancelled))
        assertEquals(
            HigBannerKind.Error,
            higReadableExportOutcomeKind(ReadableLedgerExportResult.Failed(ReadableLedgerExportFailure.READ_FAILED)),
        )

        assertNull(higRestorePreflightOutcomeKind(null))
        assertEquals(HigBannerKind.Info, higRestorePreflightOutcomeKind(RestorePreflightResult.Cancelled))
        assertEquals(
            HigBannerKind.Error,
            higRestorePreflightOutcomeKind(RestorePreflightResult.Rejected(BackupPreflightRejection.P706_CONTAINER_FORMAT_UNSUPPORTED)),
        )

        assertNull(higRestoreSwitchOutcomeKind(null))
        assertEquals(
            HigBannerKind.Error,
            higRestoreSwitchOutcomeKind(BackupRestoreSwitchResult.Stale(BackupRestoreStaleReason.StagingArtifactMissing, BackupRestoreRuntimeOutcome.RestoredReady)),
        )

        assertEquals(HigBannerKind.Success, higAnnotationOutcomeKind(TransactionAnnotationEditOutcome.Accepted(3L)))
        assertEquals(HigBannerKind.Success, higAnnotationOutcomeKind(TransactionAnnotationEditOutcome.NoChange(3L)))
        assertEquals(HigBannerKind.Error, higAnnotationOutcomeKind(TransactionAnnotationEditOutcome.Rejected("P708_CONFLICT")))
        assertEquals(HigBannerKind.Error, higAnnotationOutcomeKind(TransactionAnnotationEditOutcome.Conflict("P708_CONFLICT")))
    }

    @Test
    fun theBannerUrgencyFollowsTheSpecRoleTable() {
        // §9.21: error/warn are the alert role (assertive), info/success the status role (polite).
        assertEquals(HigBannerAnnouncement.Alert, higBannerAnnouncement(HigBannerKind.Error))
        assertEquals(HigBannerAnnouncement.Status, higBannerAnnouncement(HigBannerKind.Info))
        assertEquals(HigBannerAnnouncement.Status, higBannerAnnouncement(HigBannerKind.Success))
    }

    @Test
    fun theDangerousActionsTakeTheDestructiveSkinAndTheRestDoNot() {
        // D-S4-2-3: 作废 and the whole-ledger replace are destructive; a voided-transaction restore,
        // an export and a readable export overwrite nothing and keep the primary/filled skin.
        assertEquals(HigButtonVariant.Destructive, higVoidConfirmVariant())
        assertEquals(HigButtonVariant.Destructive, higRestoreSwitchVariant())
        assertEquals(HigButtonVariant.Filled, higRestoreConfirmVariant())
        assertEquals(HigButtonVariant.Filled, higBackupExportPrimaryVariant())
        assertEquals(HigButtonVariant.Filled, higReadableExportPrimaryVariant())
    }

    @Test
    fun theTagRowsStayAnOnOffChoice() {
        // D-S4-2-6: a tag is an independent on/off choice (the P8 body's Checkbox role), never a
        // radio option of a single-choice group.
        assertEquals(Role.Checkbox, higAnnotationTagSelectionRole())
    }
}
