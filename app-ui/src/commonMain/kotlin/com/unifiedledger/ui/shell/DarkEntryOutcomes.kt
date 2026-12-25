package com.unifiedledger.ui.shell

import com.unifiedledger.domain.Money

sealed interface DarkEntryAmountPreview {
    data object Empty : DarkEntryAmountPreview

    data class Valid(
        val money: Money,
    ) : DarkEntryAmountPreview

    data class Invalid(
        val message: String,
    ) : DarkEntryAmountPreview
}

sealed interface DarkEntrySubmitOutcome {
    data object Success : DarkEntrySubmitOutcome

    data class Rejected(
        val message: String,
    ) : DarkEntrySubmitOutcome

    data class UnknownCommit(
        val message: String,
    ) : DarkEntrySubmitOutcome

    data object Busy : DarkEntrySubmitOutcome
}
