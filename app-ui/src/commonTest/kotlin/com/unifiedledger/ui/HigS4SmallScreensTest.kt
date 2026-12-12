package com.unifiedledger.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import com.unifiedledger.application.backup.BackupPreflightRejection
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.domain.VoidReasonCode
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
import com.unifiedledger.ui.hig.screens.HigAnnotationOutcomeTone
import com.unifiedledger.ui.hig.screens.higAnnotationCancelEnabled
import com.unifiedledger.ui.hig.screens.higAnnotationConfirmEnabled
import com.unifiedledger.ui.hig.screens.higAnnotationOutcomeLiveRegion
import com.unifiedledger.ui.hig.screens.higAnnotationOutcomeTone
import com.unifiedledger.ui.hig.screens.higAnnotationTagSelectionRole
import com.unifiedledger.ui.hig.screens.higBackupExportConfirmEnabled
import com.unifiedledger.ui.hig.screens.higBackupExportOutcomeTone
import com.unifiedledger.ui.hig.screens.higReadableExportOutcomeTone
import com.unifiedledger.ui.hig.screens.higReadableExportStartEnabled
import com.unifiedledger.ui.hig.screens.higRestoreConfirmEnabled
import com.unifiedledger.ui.hig.screens.higRestorePreflightEnabled
import com.unifiedledger.ui.hig.screens.higRestorePreflightOutcomeTone
import com.unifiedledger.ui.hig.screens.higRestoreSwitchDanger
import com.unifiedledger.ui.hig.screens.higRestoreSwitchOutcomeTone
import com.unifiedledger.ui.hig.screens.higStartupLiveRegion
import com.unifiedledger.ui.hig.screens.higStartupMessage
import com.unifiedledger.ui.hig.screens.higVoidConfirmEnabled
import com.unifiedledger.ui.hig.screens.higVoidConfirmKey
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.miuixNoticeLiveRegion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S4-2's presentation projections (G2/G3/G4/G5/G6 of `local/artifacts/hig-s4-2/task-book.md`). The
 * eight faces of this batch are thin renderers over the P8 bodies' own pure decisions, so the
 * reachable claims without a Compose harness are: the verbatim copy (D-S4-2-2/D-S4-2-4), the §9.21
 * role a typed outcome takes, the §9.13 variant a dangerous action takes (D-S4-2-3), the on/off role
 * of a tag row (D-S4-2-6) and — r1 P2-5 — the availability of every primary key. Nothing here touches
 * an existing assertion.
 */
class HigS4SmallScreensTest {
    @Test
    fun theStartupFaceKeepsEveryWaitSentenceItsUrgencyAndItsKeys() {
        // D-S4-2-4: the device readiness contract keeps every sentence a wait-for-text traversal can
        // read, and the live-region urgency stays the P8 body's — D-375 的迁移只把环形与横幅换成一句居中
        // 状态行/说明行，播报语气一个字没动。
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
        // The four keys of the two fail-closed faces are the P8 body's own words.
        assertEquals("重试", HIG_STARTUP_RETRY)
        assertEquals("退出", HIG_STARTUP_EXIT)
        assertEquals("采纳通过验证的代目录", HIG_STARTUP_ADOPT)
        assertEquals("废弃无法验证的代目录并重跑旧库升级", HIG_STARTUP_DISCARD)
    }

    @Test
    fun everySmallPageKeepsItsExistingWords() {
        // D-S4-2-2: no new copy — each title, caption and key is the P8 body's own literal.
        assertEquals("导出备份", HIG_BACKUP_EXPORT_TITLE)
        assertEquals("导出账目", HIG_READABLE_EXPORT_TITLE)
        assertEquals("恢复备份", HIG_RESTORE_TITLE)
        assertEquals("恢复交易", HIG_RESTORE_CONFIRM_TITLE)
        assertEquals("作废交易", HIG_VOID_CONFIRM_TITLE)
        assertEquals("标签与商家", HIG_ANNOTATION_EDIT_TITLE)
        assertEquals("返回", HIG_SMALL_PAGE_BACK)
        assertEquals("退出", HIG_RESTORE_TERMINAL_EXIT)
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

    /**
     * 2026-12-12 外观迁移（D-375）后这三面不再画 §9.21 横幅，结果只留一句说明，所以断言从「横幅分类」
     * 改成「这句话的语气」：读的仍是同一个 P8 `*IsError` 投影，错误仍然是 error 色 + alert 播报，
     * 普通结果仍然是摘要色 + status 播报——urgent 与不 urgent 的分档一个字都没动。
     */
    @Test
    fun theOutcomeLinesSplitOnTheSameErrorFactAsTheP8Bodies() {
        // G1/G3: each face reuses its P8 body's own `*IsError` projection, so the ink and the
        // urgency can never disagree with what P8 renders for the same typed outcome.
        assertNull(higBackupExportOutcomeTone(null))
        assertEquals(MiuixNoticeTone.Info, higBackupExportOutcomeTone(BackupExportResult.Succeeded(1_024L)))
        assertEquals(
            MiuixNoticeTone.Error,
            higBackupExportOutcomeTone(BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY)),
        )
        assertNull(higReadableExportOutcomeTone(null))
        assertEquals(MiuixNoticeTone.Info, higReadableExportOutcomeTone(ReadableLedgerExportResult.Cancelled))
        assertEquals(
            MiuixNoticeTone.Error,
            higReadableExportOutcomeTone(ReadableLedgerExportResult.Failed(ReadableLedgerExportFailure.READ_FAILED)),
        )
        assertNull(higRestorePreflightOutcomeTone(null))
        assertEquals(MiuixNoticeTone.Info, higRestorePreflightOutcomeTone(RestorePreflightResult.Cancelled))
        assertEquals(
            MiuixNoticeTone.Error,
            higRestorePreflightOutcomeTone(RestorePreflightResult.Rejected(BackupPreflightRejection.P706_CONTAINER_FORMAT_UNSUPPORTED)),
        )
        assertNull(higRestoreSwitchOutcomeTone(null))
        assertEquals(
            MiuixNoticeTone.Error,
            higRestoreSwitchOutcomeTone(BackupRestoreSwitchResult.Stale(BackupRestoreStaleReason.StagingArtifactMissing, BackupRestoreRuntimeOutcome.RestoredReady)),
        )
        // 播报区域跟着语气走：错误 alert，普通 status。
        assertEquals(LiveRegionMode.Assertive, miuixNoticeLiveRegion(MiuixNoticeTone.Error))
        assertEquals(LiveRegionMode.Polite, miuixNoticeLiveRegion(MiuixNoticeTone.Info))
    }

    @Test
    fun theAnnotationOutcomeKeepsTheP8PoliteUrgencyAndItsInkSplit() {
        // r1 P2-2a: the annotation line is NOT a §9.21 banner (that would upgrade the two error states
        // to assertive); it keeps the P8 body's POLITE live region and its positive/negative ink split.
        assertEquals(LiveRegionMode.Polite, higAnnotationOutcomeLiveRegion())
        assertEquals(HigAnnotationOutcomeTone.Positive, higAnnotationOutcomeTone(TransactionAnnotationEditOutcome.Accepted(3L)))
        assertEquals(HigAnnotationOutcomeTone.Positive, higAnnotationOutcomeTone(TransactionAnnotationEditOutcome.NoChange(3L)))
        assertEquals(HigAnnotationOutcomeTone.Negative, higAnnotationOutcomeTone(TransactionAnnotationEditOutcome.Rejected("P708_CONFLICT")))
        assertEquals(HigAnnotationOutcomeTone.Negative, higAnnotationOutcomeTone(TransactionAnnotationEditOutcome.Conflict("P708_CONFLICT")))
    }

    /**
     * 2026-12-12 外观迁移（D-375）：新族没有 destructive 按钮档，危险动作是「error 色文字键、排在最后」。
     * 本批六面里只有覆盖恢复（确认替换当前账本并恢复）是危险动作；两个导出都不覆盖任何东西，所以不再
     * 需要「这个主键取哪一档」的投影。批 3 起作废页也换新族，它的危险键断言从旧族的
     * `HigButtonVariant.Destructive` 改成「同一枚键取 error 色（danger）+ 仍是既有文案」；标注页不在
     * 本批，仍按旧族断言。
     */
    @Test
    fun theOnlyDangerousActionOfThisBatchIsTheLedgerReplace() {
        assertTrue(higRestoreSwitchDanger())
        // 确认作废：文案不变，且在新族里是 error 色的文字键（不是主色主按钮）。
        assertEquals(HIG_VOID_CONFIRM_ACTION, higVoidConfirmKey().text)
        assertTrue(higVoidConfirmKey().danger)
        // D-S4-2-6: a tag is an independent on/off choice (the P8 body's Checkbox role), never a
        // radio option of a single-choice group.
        assertEquals(Role.Checkbox, higAnnotationTagSelectionRole())
    }

    @Test
    fun everyPrimaryKeyKeepsTheP8AvailabilityGate() {
        // r1 P2-5: the screens read these projections, so each rendered `enabled` is covered here.
        assertTrue(higBackupExportConfirmEnabled("12345678", running = false, wired = true))
        assertFalse(higBackupExportConfirmEnabled("short", running = false, wired = true))
        assertFalse(higBackupExportConfirmEnabled("12345678", running = true, wired = true))
        assertFalse(higBackupExportConfirmEnabled("12345678", running = false, wired = false))
        assertTrue(higReadableExportStartEnabled(wired = true, running = false))
        assertFalse(higReadableExportStartEnabled(wired = true, running = true))
        assertFalse(higReadableExportStartEnabled(wired = false, running = false))
        assertTrue(higRestorePreflightEnabled("12345678", runningPreflight = false, runningConfirm = false, wired = true))
        assertFalse(higRestorePreflightEnabled("short", runningPreflight = false, runningConfirm = false, wired = true))
        assertFalse(higRestorePreflightEnabled("12345678", runningPreflight = false, runningConfirm = true, wired = true))
        val legalReason = VoidReasonDraft(VoidReasonCode.OTHER)
        assertTrue(higVoidConfirmEnabled(wired = true, submitting = false, reason = legalReason))
        assertFalse(higVoidConfirmEnabled(wired = true, submitting = false, reason = VoidReasonDraft()))
        assertFalse(higVoidConfirmEnabled(wired = true, submitting = true, reason = legalReason))
        assertFalse(higVoidConfirmEnabled(wired = false, submitting = false, reason = legalReason))
        assertFalse(higVoidConfirmEnabled(wired = true, submitting = false, reason = VoidReasonDraft(VoidReasonCode.OTHER, "x".repeat(201))))
        assertTrue(higRestoreConfirmEnabled(wired = true, admissible = true, submitting = false, reason = legalReason))
        assertFalse(higRestoreConfirmEnabled(wired = true, admissible = false, submitting = false, reason = legalReason))
        assertFalse(higRestoreConfirmEnabled(wired = true, admissible = true, submitting = true, reason = legalReason))
        assertFalse(higRestoreConfirmEnabled(wired = true, admissible = true, submitting = false, reason = VoidReasonDraft()))
        assertTrue(higAnnotationConfirmEnabled(wired = true, submitting = false))
        assertFalse(higAnnotationConfirmEnabled(wired = true, submitting = true))
        assertFalse(higAnnotationCancelEnabled(wired = false, submitting = false))
    }
}
