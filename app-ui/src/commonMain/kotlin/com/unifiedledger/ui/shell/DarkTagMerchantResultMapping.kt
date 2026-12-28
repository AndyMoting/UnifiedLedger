package com.unifiedledger.ui.shell

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.MerchantMonthlyAccumulationResult
import com.unifiedledger.application.TagMerchantCommandResult
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.domain.CatalogViolation
import com.unifiedledger.domain.Counterparty
import com.unifiedledger.domain.CounterpartyViolation
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.MAX_ANNOTATION_TAGS
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.ui.tagMerchantFailureMessage
import kotlinx.datetime.YearMonth

internal fun darkTagMerchantCommandOutcome(result: TagMerchantCommandResult): DarkTagMerchantCommandOutcome =
    when (result) {
        is TagMerchantCommandResult.Accepted -> DarkTagMerchantCommandOutcome.Accepted
        is TagMerchantCommandResult.NoChange -> DarkTagMerchantCommandOutcome.NoChange
        is TagMerchantCommandResult.Rejected ->
            DarkTagMerchantCommandOutcome.Rejected(result.failureCode, tagMerchantFailureMessage(result.failureCode))
        is TagMerchantCommandResult.Conflict ->
            DarkTagMerchantCommandOutcome.Conflict(result.failureCode, tagMerchantFailureMessage(result.failureCode))
    }

internal fun darkCounterpartyItem(counterparty: Counterparty): DarkCounterpartyItem = DarkCounterpartyItem(id = counterparty.id, name = counterparty.name, active = counterparty.active)

internal fun darkCounterpartyViolationMessage(violation: DomainViolation): String =
    when (violation) {
        CatalogViolation.CatalogNameEmpty -> "名称不能为空"
        CatalogViolation.CatalogNameTooLong -> "名称过长（最多 64 个字符）"
        CatalogViolation.CatalogNameInvalid -> "名称包含不可用字符"
        CatalogViolation.CatalogNameConflict -> "名称已存在，请换一个"
        CounterpartyViolation.CounterpartyNotFound -> "往来对象不存在，请刷新"
        CounterpartyViolation.CounterpartyInactive -> "往来对象已停用"
        else -> "操作未生效，请刷新后重试"
    }

internal fun darkCounterpartyCommandOutcome(result: CounterpartyCommandResult): DarkCounterpartyCommandOutcome =
    when (result) {
        is CounterpartyCommandResult.Created -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.Renamed -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.ActiveChanged -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.NoChange -> DarkCounterpartyCommandOutcome.NoChange(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.Rejected ->
            DarkCounterpartyCommandOutcome.Rejected(darkCounterpartyViolationMessage(result.violation))
    }

internal fun darkAnnotationFailureMessage(code: AnnotationFailureCode): String =
    when (code) {
        AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT -> "该交易的标签/商家已被修改，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT -> "该交易金额或明细已变更，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_VOIDED_TRANSACTION -> "已作废的交易不能修改标签或商家"
        AnnotationFailureCode.ANNOTATION_TOO_MANY_TAGS -> "标签最多 $MAX_ANNOTATION_TAGS 个"
        AnnotationFailureCode.ANNOTATION_UNKNOWN_TAG -> "所选标签不存在，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE -> "所选标签已停用或已删除，请重新选择"
        AnnotationFailureCode.ANNOTATION_TAG_CROSS_LEDGER -> "标签不属于当前账本"
        AnnotationFailureCode.ANNOTATION_UNKNOWN_MERCHANT -> "所选商家不存在，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE -> "所选商家已停用或已删除，请重新选择"
        AnnotationFailureCode.ANNOTATION_MERCHANT_CROSS_LEDGER -> "商家不属于当前账本"
        AnnotationFailureCode.REQUEST_IDENTITY_CONFLICT -> "请求与已有记录不一致，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION -> "保存未生效，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_ORIGINAL_AMOUNT_INVALID -> "原币信息无效，请检查后重试"
    }

internal fun darkAnnotationUpdateOutcome(result: TransactionAnnotationResult): DarkAnnotationUpdateOutcome =
    when (result) {
        is TransactionAnnotationResult.Accepted ->
            DarkAnnotationUpdateOutcome.Accepted(result.receipt.newAnnotationRevision)
        is TransactionAnnotationResult.NoChange ->
            DarkAnnotationUpdateOutcome.NoChange(result.receipt.newAnnotationRevision)
        is TransactionAnnotationResult.Rejected ->
            DarkAnnotationUpdateOutcome.Rejected(result.failureCode, darkAnnotationFailureMessage(result.failureCode))
        is TransactionAnnotationResult.Conflict ->
            DarkAnnotationUpdateOutcome.Conflict(result.failureCode, darkAnnotationFailureMessage(result.failureCode))
    }

internal fun darkMerchantMonthlyAccumulationResult(
    merchantId: MerchantId,
    month: YearMonth,
    result: MerchantMonthlyAccumulationResult,
): DarkMerchantMonthlyAccumulationResult =
    when (result) {
        is MerchantMonthlyAccumulationResult.Success ->
            DarkMerchantMonthlyAccumulationResult.Loaded(
                DarkMerchantMonthlyAccumulation(
                    merchantId = merchantId,
                    month = month,
                    netExpenseByCurrency = result.netExpenseByCurrency,
                    transactionCount = result.transactionCount,
                    disclosure = DARK_MERCHANT_ACCUMULATION_DISCLOSURE,
                ),
            )
        is MerchantMonthlyAccumulationResult.Failed ->
            DarkMerchantMonthlyAccumulationResult.Failed(
                result.failureCode,
                darkTagMerchantFilterFailureMessage(result.failureCode),
            )
    }
