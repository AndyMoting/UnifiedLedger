package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CatalogViolation
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.EntryFoundationViolation
import com.unifiedledger.domain.ManualLendingViolation
import com.unifiedledger.domain.ManualTransferViolation
import com.unifiedledger.domain.OrdinaryExpenseViolation
import com.unifiedledger.domain.OrdinaryIncomeViolation

/** Fixed safety warning shown whenever a submission outcome is unknown and dismissal is blocked. */
internal const val UNKNOWN_COMMIT_MESSAGE = "提交结果尚未确认，请先点「核对状态」，不要重复提交。"

internal const val NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"

internal const val DARK_RECHECK_CONFIRMED_MESSAGE = "已核对：记录已确认"

internal const val DARK_RECHECK_CONFLICT_MESSAGE = "请求记录与提交内容不一致，请稍后再核对"

internal const val DARK_RECHECK_ABSENT_MESSAGE = "还没查到这笔记录，稍后再核对"

internal const val DARK_RECHECK_UNAVAILABLE_MESSAGE = "暂时无法核对状态，请稍后再试"

internal fun domainViolationMessage(violation: DomainViolation): String =
    when (violation) {
        OrdinaryExpenseViolation.AmountMustBePositive,
        OrdinaryIncomeViolation.AmountMustBePositive,
        ManualTransferViolation.TransferAmountMustBePositive,
        ManualLendingViolation.LendingAmountMustBePositive,
        -> "金额要大于 0"
        EntryFoundationViolation.NoteTooLong -> "备注太长了"
        ManualTransferViolation.TransferSameAccount -> "转出和转入账户不能是同一个"
        ManualTransferViolation.TransferFeeMustNotBeNegative -> "手续费不能是负数"
        ManualLendingViolation.LendingCounterpartyNotFound -> "请选择有效的往来对象"
        ManualLendingViolation.LendingAccountNotEligible -> "请选择本人名下的资产账户"
        ManualLendingViolation.LendingPrincipalExceedsBalance -> "收回本金超过未收回余额"
        ManualLendingViolation.LendingInterestCategoryRequired -> "请选择利息分类"
        ManualLendingViolation.LendingTotalMustBePositive -> "收回总额要大于 0"
        ManualLendingViolation.LendingBackdatedNotAllowed -> "记录时间不能早于当前"
        ManualLendingViolation.LendingComponentsMismatch -> "本金与利息对不上，请检查"
        ManualLendingViolation.LendingFeeMustBeZero -> "借贷手续费必须为 0"
        ManualLendingViolation.LendingBehaviorNotSupported -> "当前暂不支持该借贷操作"
        CatalogViolation.CatalogNameEmpty -> "名称不能为空"
        CatalogViolation.CatalogNameTooLong -> "名称过长（最多 64 个字符）"
        CatalogViolation.CatalogNameInvalid -> "名称包含不可用字符"
        CatalogViolation.CatalogNameConflict -> "名称已存在，请换一个"
        else -> "这笔账没有保存成功，请检查填写内容"
    }
