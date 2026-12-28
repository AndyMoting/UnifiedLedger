package com.unifiedledger.ui.shell

import com.unifiedledger.application.RecurringBillAutoPostGate
import com.unifiedledger.application.RecurringBillAutoPostReadiness
import com.unifiedledger.application.RecurringBillDraftState
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillFailure
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RecurringBillPlanRevisionRecord
import com.unifiedledger.application.isSettledImportReview
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.maskAmountText

/*
 * B14 (T19) recurring bill pure presentation models. These helpers hold the exact privacy and
 * wording decisions tested by the product shell: the overdue no-backfill copy, the month-end
 * anchor explanation, amount masking, explicit-only match confirmation, and the default-off
 * auto-post authorization gate.
 */

internal const val DARK_RECURRING_BILL_OVERDUE_COPY = "已过期 · 仅提醒或转草稿，不自动补记"
internal const val DARK_RECURRING_BILL_MONTH_END_NOTE = "1/31→2/28/29→3/31"
internal const val DARK_RECURRING_BILL_LINK_ACTION = "关联这一笔"
internal const val DARK_RECURRING_BILL_REJECT_ACTION = "都不是"
internal const val DARK_RECURRING_BILL_MULTI_CANDIDATE_COPY = "发现多笔可能匹配，请逐笔确认，不会自动关联"
internal const val DARK_RECURRING_BILL_AUTO_POST_WARNING = "自动记账默认关闭：仅固定金额、无未完成占用且候选已核对时可手动开启"

internal fun darkRecurringBillCadenceLabel(cadence: RecurringBillCadence): String =
    when (cadence) {
        RecurringBillCadence.WEEKLY -> "每周"
        RecurringBillCadence.MONTHLY -> "每月"
        RecurringBillCadence.QUARTERLY -> "每季度"
        RecurringBillCadence.YEARLY -> "每年"
    }

internal fun darkRecurringBillHandlingLabel(handlingMode: RecurringBillHandlingMode): String =
    when (handlingMode) {
        RecurringBillHandlingMode.REMIND_ONLY -> "仅提醒"
        RecurringBillHandlingMode.DRAFT -> "转草稿"
        RecurringBillHandlingMode.AUTO_POST_AUTHORIZED -> "自动记账（已授权）"
    }

internal fun darkRecurringBillStageLabel(stage: RecurringBillOccurrenceStage): String =
    when (stage) {
        RecurringBillOccurrenceStage.UPCOMING -> "未到期"
        RecurringBillOccurrenceStage.DUE_REMINDER -> "今日到期"
        RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW -> DARK_RECURRING_BILL_OVERDUE_COPY
        RecurringBillOccurrenceStage.DRAFT_READY -> "草稿已生成"
        RecurringBillOccurrenceStage.LINKED_CONFIRMED -> "已关联入账"
        RecurringBillOccurrenceStage.SKIPPED -> "已跳过"
        RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN -> "入账未知 · 已冻结，等待核对"
    }

internal fun darkRecurringBillStageCopy(
    stage: RecurringBillOccurrenceStage,
    isOverdueNoBackfill: Boolean,
): String =
    if (stage == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW || isOverdueNoBackfill) {
        DARK_RECURRING_BILL_OVERDUE_COPY
    } else {
        darkRecurringBillStageLabel(stage)
    }

internal fun darkRecurringBillStageAllowsManualHandling(
    stage: RecurringBillOccurrenceStage,
    isOverdueNoBackfill: Boolean,
): Boolean =
    stage != RecurringBillOccurrenceStage.LINKED_CONFIRMED &&
        stage != RecurringBillOccurrenceStage.SKIPPED &&
        stage != RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN &&
        !isOverdueNoBackfill

internal fun darkRecurringBillStageAllowsManualHandlingWithoutBackfill(stage: RecurringBillOccurrenceStage): Boolean =
    stage != RecurringBillOccurrenceStage.LINKED_CONFIRMED &&
        stage != RecurringBillOccurrenceStage.SKIPPED &&
        stage != RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN

internal fun darkRecurringBillMinorInputText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String {
    val raw = minorUnits.toString()
    val negative = raw.startsWith("-")
    val digits = if (negative) raw.removePrefix("-") else raw
    val precision = currency.precision
    if (precision <= 0) return (if (negative) "-" else "") + digits
    val padded = digits.padStart(precision + 1, '0')
    val major = padded.dropLast(precision)
    val fraction = padded.takeLast(precision)
    return (if (negative) "-" else "") + major + "." + fraction
}

internal fun darkRecurringBillAmountText(amount: Money?): String {
    if (amount == null) return "估算金额"
    return darkRecurringBillMinorText(amount.minorUnits, amount.currency)
}

internal fun darkRecurringBillMinorText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String {
    val raw = minorUnits.toString()
    val negative = raw.startsWith("-")
    val digits = if (negative) raw.removePrefix("-") else raw
    val precision = currency.precision
    val padded = if (precision <= 0) digits else digits.padStart(precision + 1, '0')
    val majorRaw = if (precision <= 0) padded else padded.dropLast(precision)
    val fraction = if (precision <= 0) "" else padded.takeLast(precision)
    val grouped = groupAsciiThousands(majorRaw.ifEmpty { "0" })
    val sign = if (negative) "-" else ""
    return if (precision <= 0) {
        "${currency.code} $sign$grouped"
    } else {
        "${currency.code} $sign$grouped.$fraction"
    }
}

private fun groupAsciiThousands(digits: String): String {
    if (digits.length <= 3) return digits
    val builder = StringBuilder(digits.length + digits.length / 3)
    val firstGroup = digits.length % 3
    var index = 0
    if (firstGroup != 0) {
        builder.append(digits, 0, firstGroup)
        index = firstGroup
    }
    while (index < digits.length) {
        if (builder.isNotEmpty()) builder.append(',')
        builder.append(digits, index, index + 3)
        index += 3
    }
    return builder.toString()
}

/**
 * Exact decimal minor-unit parser without binary floating point. Extra fraction digits are only
 * accepted when they are trailing zeros beyond the currency precision.
 */
internal fun darkRecurringBillParseMinor(
    text: String,
    precision: Int,
): Long? {
    if (precision !in 0..18) return null
    val cleaned =
        text
            .trim()
            .replace(",", "")
            .replace("，", "")
            .replace(" ", "")
    if (cleaned.isEmpty()) return null
    if (cleaned.any { character -> character !in '0'..'9' && character != '.' }) return null
    val parts = cleaned.split('.')
    if (parts.size > 2) return null
    val whole = parts[0]
    val fraction = parts.getOrElse(1) { "" }
    if (whole.isEmpty() && fraction.isEmpty()) return null
    if (parts.size == 2 && fraction.isEmpty()) return null
    if (fraction.length > precision) {
        val extra = fraction.drop(precision)
        if (extra.any { it != '0' }) return null
    }
    val paddedFraction = fraction.padEnd(precision, '0').take(precision)
    val combined = (whole.ifEmpty { "0" } + paddedFraction).trimStart('0').ifEmpty { "0" }
    if (combined.length > 19) return null
    return combined.toLongOrNull()
}

internal fun darkRecurringBillMaskedAmountText(
    text: String,
    masked: Boolean,
): String = if (masked) maskAmountText(text) else text

internal fun darkRecurringBillMaskedAmount(
    amount: Money?,
    masked: Boolean,
): String = darkRecurringBillMaskedAmountText(darkRecurringBillAmountText(amount), masked)

/** Current month through the end of the month two months ahead, inclusive. */
internal fun darkRecurringBillWindow(today: RecurringBillDate): Pair<RecurringBillDate, RecurringBillDate> {
    val start = RecurringBillDate(today.year, today.month, 1)
    val zeroBased = today.month - 1 + 2
    val endYear = today.year + zeroBased / 12
    val endMonth = zeroBased % 12 + 1
    val endDay = RecurringBillDate.daysInMonth(endYear, endMonth)
    return start to RecurringBillDate(endYear, endMonth, endDay)
}

internal data class DarkRecurringBillCandidatePresentation(
    val candidateId: String,
    val evidenceLabel: String,
    val transactionId: TransactionId?,
    val importCandidateId: String?,
    val selectableForLink: Boolean,
    val isAmountOnly: Boolean,
    val state: RecurringBillMatchCandidateState,
    val isSettledImportReview: Boolean = false,
)

internal data class DarkRecurringBillMatchReviewPresentation(
    val occurrenceKey: String,
    val candidates: List<DarkRecurringBillCandidatePresentation>,
    val autoSelectedCandidateId: String? = null,
    val multiCandidateNotice: String? = null,
    val linkActionLabel: String = DARK_RECURRING_BILL_LINK_ACTION,
    val rejectActionLabel: String = DARK_RECURRING_BILL_REJECT_ACTION,
)

internal fun darkRecurringBillEvidenceLabel(kind: RecurringBillEvidenceKind): String =
    when (kind) {
        RecurringBillEvidenceKind.AMOUNT_ONLY -> "仅金额相近（不可自动关联）"
        RecurringBillEvidenceKind.DATE_AMOUNT -> "日期与金额匹配"
        RecurringBillEvidenceKind.EXACT_REFERENCE -> "单据编号匹配"
        RecurringBillEvidenceKind.USER_PICK -> "手动选择"
    }

internal fun darkRecurringBillMatchReview(
    view: RecurringBillOccurrenceView,
): DarkRecurringBillMatchReviewPresentation {
    val candidates =
        view.candidates
            .filter {
                it.state == RecurringBillMatchCandidateState.PENDING ||
                    it.state == RecurringBillMatchCandidateState.ACCEPTED
            }.map { candidate ->
                DarkRecurringBillCandidatePresentation(
                    candidateId = candidate.candidateId,
                    evidenceLabel =
                        if (candidate.isSettledImportReview) {
                            "已记流水时间窗与资金事实匹配"
                        } else {
                            darkRecurringBillEvidenceLabel(candidate.evidenceKind)
                        },
                    transactionId = candidate.transactionId,
                    importCandidateId = candidate.importCandidateId,
                    selectableForLink =
                        !candidate.isSettledImportReview &&
                            candidate.evidenceKind != RecurringBillEvidenceKind.AMOUNT_ONLY &&
                            candidate.transactionId != null &&
                            candidate.state != RecurringBillMatchCandidateState.REJECTED &&
                            candidate.state != RecurringBillMatchCandidateState.STALE,
                    isAmountOnly = candidate.evidenceKind == RecurringBillEvidenceKind.AMOUNT_ONLY,
                    state = candidate.state,
                    isSettledImportReview = candidate.isSettledImportReview,
                )
            }
    return DarkRecurringBillMatchReviewPresentation(
        occurrenceKey = view.occurrence.key.value,
        candidates = candidates,
        autoSelectedCandidateId = null,
        multiCandidateNotice =
            if (candidates.size > 1) DARK_RECURRING_BILL_MULTI_CANDIDATE_COPY else null,
    )
}

internal data class DarkRecurringBillAutoPostGatePresentation(
    val authorizedByDefault: Boolean,
    val currentlyAuthorized: Boolean,
    val canEnable: Boolean,
    val canDisable: Boolean,
    val warning: String,
    val blockingGateLabels: List<String>,
)

internal fun darkRecurringBillAutoPostGatePresentation(
    plan: RecurringBillPlanRecord,
    readiness: RecurringBillAutoPostReadiness,
): DarkRecurringBillAutoPostGatePresentation {
    val revision = plan.current
    val fixedAmount = revision.fixedAmount
    val fixedReady =
        revision.amountKind == RecurringBillAmountKind.FIXED &&
            fixedAmount != null &&
            fixedAmount.minorUnits > 0L &&
            readiness.fixedAmountReady
    val gates = mutableListOf<String>()
    if (!fixedReady) gates += "需固定金额"
    if (!readiness.crossEntryDedupeReady) gates += "存在未完成的本期占用"
    if (!readiness.manualConflictReviewReady) gates += "存在待核对的候选匹配"
    if (revision.paused) gates += "计划已暂停"
    val currentlyAuthorized =
        revision.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED &&
            revision.autoPostAuthorized
    return DarkRecurringBillAutoPostGatePresentation(
        authorizedByDefault = false,
        currentlyAuthorized = currentlyAuthorized,
        canEnable = gates.isEmpty() && !currentlyAuthorized,
        canDisable = currentlyAuthorized,
        warning = DARK_RECURRING_BILL_AUTO_POST_WARNING,
        blockingGateLabels = gates,
    )
}

internal fun darkRecurringBillRevisionAnchorNote(anchorDate: RecurringBillDate): String? = if (anchorDate.day >= 28) DARK_RECURRING_BILL_MONTH_END_NOTE else null

internal fun darkRecurringBillDraftStateLabel(state: RecurringBillDraftState): String =
    when (state) {
        RecurringBillDraftState.OPEN -> "草稿待处理"
        RecurringBillDraftState.CONSUMED -> "草稿已使用"
        RecurringBillDraftState.DISCARDED -> "草稿已丢弃"
    }

internal fun darkRecurringBillFailureMessage(failure: RecurringBillFailure): String =
    when (failure) {
        RecurringBillFailure.PLAN_NOT_FOUND -> "周期计划不存在"
        RecurringBillFailure.PLAN_ALREADY_EXISTS -> "周期计划编号已存在"
        RecurringBillFailure.REVISION_CONFLICT -> "计划已被更新，请刷新后再试"
        RecurringBillFailure.INVALID_PLAN -> "计划内容不完整或金额无效"
        RecurringBillFailure.AUTO_POST_REQUIRES_AUTHORIZATION -> "请保存计划后再单独开启自动记账授权"
        RecurringBillFailure.AUTO_POST_NOT_FIXED -> "仅固定金额计划可开启自动记账"
        RecurringBillFailure.CROSS_ENTRY_DEDUPE_NOT_READY -> "仍有未完成的本期占用，暂不能开启自动记账"
        RecurringBillFailure.MANUAL_CONFLICT_REVIEW_NOT_READY -> "仍有待核对的候选匹配，请先逐笔确认"
        RecurringBillFailure.OCCURRENCE_NOT_FOUND -> "未找到这一期账单"
        RecurringBillFailure.OCCURRENCE_NOT_REVIEWABLE -> "这一期已处理或已冻结，不能重复操作"
        RecurringBillFailure.OCCURRENCE_ALREADY_LINKED -> "这一期已关联入账，不能重复关联"
        RecurringBillFailure.OCCURRENCE_CLAIM_CONFLICT -> "这一期已被其他记录占用或关联"
        RecurringBillFailure.CANDIDATE_NOT_FOUND -> "候选匹配不存在"
        RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE -> "该候选已处理或状态已变化"
        RecurringBillFailure.AMOUNT_ONLY_CANDIDATE_CANNOT_BE_ACCEPTED -> "仅金额相近的候选不能直接关联，请核对后手动选择"
        RecurringBillFailure.LINK_NOT_FOUND -> "未找到有效关联"
        RecurringBillFailure.TRANSACTION_NOT_FOUND -> "未找到对应的有效流水"
        RecurringBillFailure.TRANSACTION_NOT_EFFECTIVE -> "对应流水已作废或当前版本无效"
        RecurringBillFailure.AMOUNT_OR_CURRENCY_MISMATCH -> "流水金额或币种与计划不一致"
        RecurringBillFailure.DRAFT_ALREADY_OPEN -> "这一期已有待处理草稿"
        RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE -> "这一期当前不符合自动记账条件"
        RecurringBillFailure.AUTO_POST_ATTEMPT_NOT_FOUND -> "未找到自动记账尝试记录"
        RecurringBillFailure.AUTO_POST_COMMIT_REJECTED -> "自动记账被拒绝，未产生入账"
        RecurringBillFailure.AUTO_POST_SNAPSHOT_CONFLICT -> "同一请求编号存在不同内容，已停止重试"
    }

internal fun darkRecurringBillAllowsLinkWithoutCandidate(view: RecurringBillOccurrenceView): Boolean =
    darkRecurringBillStageAllowsManualHandlingWithoutBackfill(view.occurrence.stage) &&
        view.links.none { it.state == com.unifiedledger.application.RecurringBillOccurrenceLinkState.ACTIVE }

internal fun darkRecurringBillOccurrenceKeyFor(
    ledgerId: com.unifiedledger.domain.LedgerId,
    planId: com.unifiedledger.domain.RecurringBillPlanId,
    scheduledDate: RecurringBillDate,
): RecurringBillOccurrenceKey = RecurringBillOccurrenceKey(ledgerId, planId, scheduledDate)

internal fun darkRecurringBillFixedAmountReady(revision: RecurringBillPlanRevisionRecord): Boolean {
    val fixedAmount = revision.fixedAmount
    return revision.amountKind == RecurringBillAmountKind.FIXED &&
        fixedAmount != null &&
        fixedAmount.minorUnits > 0L
}

internal fun darkRecurringBillRequiredAutoPostGates(
    readiness: RecurringBillAutoPostReadiness,
): Set<RecurringBillAutoPostGate> = readiness.blockingGates()
