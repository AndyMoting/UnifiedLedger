package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.ui.ImportPickReadFailure

sealed interface DarkImportIntakeResult {
    data class Intaken(
        val outcome: ImportFileIntakeOutcome,
        val sessionInputRef: String? = null,
    ) : DarkImportIntakeResult

    data class ExceedsLimit(
        val actualBytes: Long,
    ) : DarkImportIntakeResult

    data class ReadFailed(
        val reason: ImportPickReadFailure,
    ) : DarkImportIntakeResult

    data class Unavailable(
        val message: String,
    ) : DarkImportIntakeResult
}
