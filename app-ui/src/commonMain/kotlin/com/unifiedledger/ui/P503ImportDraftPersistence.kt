package com.unifiedledger.ui

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftField
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.importDecisionDraftEditableFields
import com.unifiedledger.application.importRouteStatusProvesSettlement
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId

/*
 * D-372 batch 5: the pure bridge between the shared review UI and the persisted import ports.
 *
 * The three persisted halves of "a reopen restores the pending decision" are kept apart on purpose:
 *
 * - the row SELECTION lives in `import_session_item.selected_override`, and a NULL override is
 *   "never touched" (the intake default stays in `selected`);
 * - the provider-neutral MAPPING lives in `import_mapping`, keyed by a stable semantic family that
 *   never reads a counterparty, a note or an original order number;
 * - the candidate DECISION DRAFT lives in `import_candidate_decision_draft`, one of the six
 *   editable shapes of [ImportDecisionDraftInput].
 *
 * This file owns no I/O. It converts UI form state to and from the port types, derives the shape
 * that a row can persist, and produces the mapping key. The host performs the leased reads and
 * writes and uses [ImportDraftPersistenceTicket] to discard a result that lands after a reopen or
 * for another candidate. Nothing here can authorize a confirmation: a restored draft is form input
 * only, and the confirm gate keeps deciding.
 */

/**
 * One persisted draft as the host hands it to the reducer: the form to show and the revision the
 * next save must present. [revision] is null when the form came only from a remembered mapping (no
 * draft row exists yet); the first save then creates with `expectedRevision = null`.
 */
internal data class ImportRestoredDraft(
    val form: ImportDecisionDraft,
    val revision: Long?,
)

/**
 * The explicit values one click asked to remember. Null means the user did not request that
 * family; it is not a default and never triggers a write by itself.
 */
internal data class ImportMappingRememberRequest(
    val fundingAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
)

/**
 * The definitive write list for one click. [invalidRequested] means at least one requested family
 * is no longer valid in the current catalog or for the row's actual direction; the caller must
 * write NONE of [records] (which is empty) and must report failure instead of saving the other
 * family. This is the "two requested, one invalid -> save neither" rule.
 */
internal data class ImportMappingRememberPlan(
    val records: List<ImportMappingRecord>,
    val invalidRequested: Boolean,
)

/**
 * Resolves the user's explicit request into at most one record per semantic family, sampled with
 * ONE [updatedAt]. The row's shape gates which columns can be remembered (a credit liability is
 * never a funding account), and the category dimension is taken from the actual fund direction:
 * an expense row can only use the expense-category set and an income row only the income set.
 * A requested family that fails any check invalidates the WHOLE click.
 */
internal fun planImportMappingRemember(
    row: ImportReviewRow,
    request: ImportMappingRememberRequest,
    updatedAt: String,
    assetAccountAllowed: (AccountId) -> Boolean,
    expenseCategoryAllowed: (CategoryId) -> Boolean,
    incomeCategoryAllowed: (CategoryId) -> Boolean,
): ImportMappingRememberPlan {
    if (request.fundingAccountId == null && request.categoryId == null) {
        return ImportMappingRememberPlan(emptyList(), invalidRequested = false)
    }
    // A stored route is the authoritative decision; the detail does not offer this action there.
    if (row.route != null) return ImportMappingRememberPlan(emptyList(), invalidRequested = true)
    val shape = importDecisionDraftShapeForRow(row) ?: return ImportMappingRememberPlan(emptyList(), invalidRequested = true)
    val editable = importDecisionDraftEditableFields(shape)
    val records = mutableListOf<ImportMappingRecord>()
    var invalid = false

    request.fundingAccountId?.let { accountId ->
        if (ImportDecisionDraftField.FUNDING_ACCOUNT !in editable || !assetAccountAllowed(accountId)) {
            invalid = true
        } else {
            val key = importMappingSemanticKey(row, ImportMappingDimension.FUNDING_ACCOUNT)
            if (key == null) {
                invalid = true
            } else {
                records +=
                    ImportMappingRecord(
                        dimension = ImportMappingDimension.FUNDING_ACCOUNT,
                        semanticKey = key,
                        accountId = accountId,
                        updatedAt = updatedAt,
                    )
            }
        }
    }

    request.categoryId?.let { categoryId ->
        val dimension = importMappingDimensionForCategory(row)
        val allowed =
            when (dimension) {
                ImportMappingDimension.EXPENSE_CATEGORY -> expenseCategoryAllowed(categoryId)
                ImportMappingDimension.INCOME_CATEGORY -> incomeCategoryAllowed(categoryId)
                // A category request never targets the funding dimension.
                ImportMappingDimension.FUNDING_ACCOUNT -> false
                null -> false
            }
        if (ImportDecisionDraftField.CATEGORY !in editable || dimension == null || !allowed) {
            invalid = true
        } else {
            val key = importMappingSemanticKey(row, dimension)
            if (key == null) {
                invalid = true
            } else {
                records +=
                    ImportMappingRecord(
                        dimension = dimension,
                        semanticKey = key,
                        categoryId = categoryId,
                        updatedAt = updatedAt,
                    )
            }
        }
    }

    return if (invalid) {
        // One invalid requested family discards the whole plan: the valid sibling must not be
        // written under a success claim.
        ImportMappingRememberPlan(emptyList(), invalidRequested = true)
    } else {
        ImportMappingRememberPlan(records, invalidRequested = false)
    }
}

/** One remembered-mapping write's user-visible outcome (default is "no message"). */
enum class ImportMappingNotice {
    REMEMBERED,
    READ_FAILED,
    WRITE_FAILED,
}

/** The same-lease detail restore payload: the typed reads plus whether a mapping read failed. */
internal data class ImportDetailRestore(
    val detail: com.unifiedledger.application.ImportCandidateDetailResult,
    val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult,
    val draft: ImportRestoredDraft?,
    val restoreReadFailed: Boolean,
)

/**
 * One persistence intent captured before the lease. [generation] is the runtime graph generation
 * the host sampled; [detailEpoch] is the single-detail epoch (incremented on every detail open, so
 * A→B→A never reuses the first A's epoch); [expectedRevision] is the draft revision the editor last
 * read (null = create). A landing is accepted only when the generation, epoch, ledger and candidate
 * still match, so a result from another ledger, another detail or a late write after a reopen cannot
 * clobber the current surface.
 */
internal data class ImportDraftPersistenceTicket(
    val ledgerId: LedgerId,
    val candidateId: ImportCandidateId,
    val generation: Int?,
    val detailEpoch: Int,
    val expectedRevision: Long?,
)

/**
 * Whether a landed persistence result may be presented. Every condition is a positive match, so a
 * missing generation (not ready) discards rather than guesses; the candidate-surface check keeps a
 * late result from another detail from appearing on this one.
 */
internal fun importDraftResultMayLand(
    ticket: ImportDraftPersistenceTicket,
    landingLedgerId: LedgerId,
    landingGeneration: Int?,
    landingDetailEpoch: Int,
    generationIsCurrent: Boolean,
    candidateStillShown: Boolean,
): Boolean =
    generationIsCurrent &&
        candidateStillShown &&
        landingLedgerId == ticket.ledgerId &&
        landingGeneration != null &&
        landingGeneration == ticket.generation &&
        landingDetailEpoch == ticket.detailEpoch

/**
 * The draft parse/format currency of one row, or null when the source facts carry no exact
 * precision. A null currency is not an error: the draft still persists every id/instant field and
 * simply leaves the mixed leg amounts absent until the facts allow exact parsing.
 */
internal fun importDraftCurrencyForRow(row: ImportReviewRow): CurrencyUnit? =
    row.currencyCode?.let { code ->
        row.currencyPrecision?.let { precision -> CurrencyUnit(code, precision) }
    }

/**
 * The six-shape decision a review row can persist. A resolved route names the repair decision the
 * user already made, so it takes precedence over the candidate's original kind; the route shapes
 * that the draft model cannot express (`refund_receipt`) return null and no draft is written.
 */
internal fun importDecisionDraftShapeForRow(row: ImportReviewRow): ImportDecisionDraftShape? {
    row.route?.let { route ->
        return when (route.kind) {
            ImportRouteKind.ORDINARY_EXPENSE,
            ImportRouteKind.ORDINARY_INCOME,
            ImportRouteKind.REFUND_FALLBACK_INCOME,
            -> ImportDecisionDraftShape.ORDINARY_FLOW
            ImportRouteKind.ACCOUNT_TRANSFER -> ImportDecisionDraftShape.TRANSFER_FLOW
            // The draft model cannot express a refund receipt, so it persists no draft.
            ImportRouteKind.REFUND_RECEIPT -> null
        }
    }
    return when (row.candidateKind) {
        "ordinary_flow" -> ImportDecisionDraftShape.ORDINARY_FLOW
        "transfer_flow" -> ImportDecisionDraftShape.TRANSFER_FLOW
        "credit_expense" ->
            if (row.paymentProfileVariant == "credit_expense_refund") {
                ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND
            } else {
                ImportDecisionDraftShape.CREDIT_EXPENSE
            }
        "credit_repayment" -> ImportDecisionDraftShape.CREDIT_REPAYMENT
        "mixed_payment" -> ImportDecisionDraftShape.MIXED_PAYMENT
        else -> null
    }
}

/**
 * The persisted projection of the current form. Values the declared shape does not read are left
 * out (the store and the table's CHECK refuse a stray field). Blank mixed legs stay null (a partial
 * decision is legal); a non-blank leg that cannot be parsed losslessly at the resolved target
 * precision refuses the whole projection so the stored draft is never overwritten with null.
 */
internal fun importDecisionDraftInputForRow(
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit?,
    mixedTargetPrecision: Int? = null,
): ImportDecisionDraftInput? {
    val shape = importDecisionDraftShapeForRow(row) ?: return null
    return when (shape) {
        ImportDecisionDraftShape.ORDINARY_FLOW ->
            ImportDecisionDraftInput(
                shape = shape,
                categoryId = form.categoryId,
                fundingAccountId = form.fundingAccountId,
            )

        ImportDecisionDraftShape.TRANSFER_FLOW ->
            ImportDecisionDraftInput(
                shape = shape,
                fromAccountId = form.fromAccountId,
                toAccountId = form.toAccountId,
            )

        ImportDecisionDraftShape.CREDIT_EXPENSE ->
            ImportDecisionDraftInput(
                shape = shape,
                categoryId = form.categoryId,
                creditLiabilityAccountId = form.creditLiabilityAccountId,
            )

        ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND ->
            ImportDecisionDraftInput(
                shape = shape,
                categoryId = form.categoryId,
                creditLiabilityAccountId = form.creditLiabilityAccountId,
                originalTransactionId = form.originalTransactionId,
            )

        ImportDecisionDraftShape.CREDIT_REPAYMENT ->
            ImportDecisionDraftInput(
                shape = shape,
                assetAccountId = form.assetAccountId,
                creditLiabilityAccountId = form.creditLiabilityAccountId,
            )

        ImportDecisionDraftShape.MIXED_PAYMENT -> {
            // A non-blank mixed leg must be representable losslessly at the resolved target
            // precision; refusing the whole draft keeps the user's text instead of overwriting
            // the stored amounts with null.
            if (importDecisionDraftMixedLegError(row, form, parseAmount, currency, mixedTargetPrecision) != null) {
                return null
            }
            val sourcePrecision = row.currencyPrecision?.takeIf { it in 0..18 } ?: currency?.precision
            val targetPrecision = mixedTargetPrecision?.takeIf { it in 0..18 } ?: currency?.precision
            val legCurrency =
                targetPrecision?.let { precision ->
                    val code = currency?.code ?: row.currencyCode
                    if (code != null) CurrencyUnit(code, precision) else null
                }
            val markerPrecision =
                targetPrecision?.takeIf { precision ->
                    sourcePrecision == null || sourcePrecision != precision
                }
            ImportDecisionDraftInput(
                shape = shape,
                categoryId = form.categoryId,
                assetAccountId = form.assetAccountId,
                creditLiabilityAccountId = form.creditLiabilityAccountId,
                assetLegMinor = legCurrency?.let { importDraftLegMinor(form.assetLegAmountText, parseAmount, it) },
                creditLegMinor = legCurrency?.let { importDraftLegMinor(form.creditLegAmountText, parseAmount, it) },
                explicitConfirmedAt = encodeDraftConfirmedAt(form.confirmedAtText, markerPrecision),
            )
        }
    }
}

internal const val IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE = "两腿金额无法按目标账户精度保存，请核对金额或账户"

/**
 * The shared mixed-payment lossless-leg gate used by the legacy P503 detail, the HIG detail and
 * the dark import flow. Blank legs are legal (partial decision); any non-blank leg must parse
 * exactly at the resolved target precision. Null means the form is valid.
 */
internal fun importDecisionDraftMixedLegError(
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit?,
    mixedTargetPrecision: Int?,
): String? {
    if (importDecisionDraftShapeForRow(row) != ImportDecisionDraftShape.MIXED_PAYMENT) return null
    if (form.assetLegAmountText.isBlank() && form.creditLegAmountText.isBlank()) return null
    val code = currency?.code ?: row.currencyCode ?: return IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE
    val targetPrecision =
        mixedTargetPrecision?.takeIf { it in 0..18 }
            ?: return IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE
    val legCurrency = CurrencyUnit(code, targetPrecision)

    fun parsesLosslessly(text: String): Boolean =
        text.isBlank() ||
            when (parseAmount.parse(text, legCurrency)) {
                is ParseManualExpenseAmount.Result.Valid -> true
                is ParseManualExpenseAmount.Result.Invalid -> false
            }
    return if (parsesLosslessly(form.assetLegAmountText) && parsesLosslessly(form.creditLegAmountText)) {
        null
    } else {
        IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE
    }
}

/**
 * The legacy P503 detail / HIG save plan. The whole write is refused with a visible error when a
 * non-blank mixed leg cannot be parsed at the resolved target precision.
 */
internal sealed interface ImportLegacyDraftSavePlan {
    data class Ready(
        val input: ImportDecisionDraftInput,
    ) : ImportLegacyDraftSavePlan

    data class Invalid(
        val message: String,
    ) : ImportLegacyDraftSavePlan

    data object Skipped : ImportLegacyDraftSavePlan
}

internal fun planLegacyImportDecisionDraftSave(
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit?,
    mixedTargetPrecision: Int?,
): ImportLegacyDraftSavePlan {
    val error = importDecisionDraftMixedLegError(row, form, parseAmount, currency, mixedTargetPrecision)
    if (error != null) return ImportLegacyDraftSavePlan.Invalid(error)
    val input = importDecisionDraftInputForRow(row, form, parseAmount, currency, mixedTargetPrecision) ?: return ImportLegacyDraftSavePlan.Skipped
    return ImportLegacyDraftSavePlan.Ready(input)
}

internal fun importDraftMixedTargetPrecisionForAccounts(
    accounts: List<ManageableAccountView>,
    assetAccountId: AccountId?,
    creditLiabilityAccountId: AccountId?,
): Int? {
    val assetId = assetAccountId ?: return null
    val asset = accounts.firstOrNull { it.accountId == assetId } ?: return null
    val precision = asset.currency.precision.takeIf { it in 0..18 } ?: return null
    if (creditLiabilityAccountId != null) {
        val credit = accounts.firstOrNull { it.accountId == creditLiabilityAccountId } ?: return null
        val creditPrecision = credit.currency.precision.takeIf { it in 0..18 } ?: return null
        if (creditPrecision != precision) return null
    }
    return precision
}

internal fun importDraftCurrencyForValidation(
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    accounts: List<ManageableAccountView>,
    defaultCurrency: CurrencyUnit,
): CurrencyUnit {
    val rowCurrency =
        row.currencyCode?.let { code -> CurrencyUnit(code, row.currencyPrecision ?: 0) } ?: defaultCurrency
    if (row.candidateKind != "mixed_payment") return rowCurrency
    val targetPrecision =
        importDraftMixedTargetPrecisionForAccounts(accounts, form.assetAccountId, form.creditLiabilityAccountId)
            ?: return rowCurrency
    return rowCurrency.copy(precision = targetPrecision)
}

/**
 * The mixed-payment precision marker lives in the draft's existing optional TEXT marker column
 * (`explicit_confirmed_at`) so no DB schema change is needed. The encoding is bijective: a
 * versioned header `ULMP1:<precision>:` carries the explicit precision, and any plain user text
 * colliding with the reserved `ULMP1:` / `ULMP1E:` prefixes is escaped unambiguously on write and
 * unescaped on read, so user input can never be mistaken for metadata or have text stripped.
 */
private const val DRAFT_CONFIRMED_AT_HEADER_PREFIX = "ULMP1:"
private const val DRAFT_CONFIRMED_AT_ESCAPE_PREFIX = "ULMP1E:"

internal fun encodeDraftConfirmedAt(
    confirmedAtText: String,
    precision: Int?,
): String? {
    if (precision == null || precision !in 0..18) {
        if (confirmedAtText.isBlank()) return null
        return if (
            confirmedAtText.startsWith(DRAFT_CONFIRMED_AT_HEADER_PREFIX) ||
            confirmedAtText.startsWith(DRAFT_CONFIRMED_AT_ESCAPE_PREFIX)
        ) {
            DRAFT_CONFIRMED_AT_ESCAPE_PREFIX + confirmedAtText
        } else {
            confirmedAtText
        }
    }
    val base = if (confirmedAtText.isBlank()) "" else confirmedAtText
    return DRAFT_CONFIRMED_AT_HEADER_PREFIX + precision + ":" + base
}

internal fun decodeDraftConfirmedAt(value: String?): Pair<String?, Int?> {
    if (value == null) return null to null
    if (value.startsWith(DRAFT_CONFIRMED_AT_ESCAPE_PREFIX)) {
        val unescaped = value.removePrefix(DRAFT_CONFIRMED_AT_ESCAPE_PREFIX)
        return unescaped.takeIf { it.isNotBlank() } to null
    }
    if (value.startsWith(DRAFT_CONFIRMED_AT_HEADER_PREFIX)) {
        val rest = value.removePrefix(DRAFT_CONFIRMED_AT_HEADER_PREFIX)
        val separator = rest.indexOf(':')
        if (separator > 0) {
            val precision = rest.substring(0, separator).toIntOrNull()?.takeIf { it in 0..18 }
            if (precision != null) {
                return rest.substring(separator + 1) to precision
            }
        }
        // A malformed reserved header cannot be produced by encode; keep it verbatim.
        return value.takeIf { it.isNotBlank() } to null
    }
    return value.takeIf { it.isNotBlank() } to null
}

/**
 * The reverse projection for a reopen. Returns null when the stored shape is not the shape the row
 * now resolves to (a stale draft is ignored, not coerced onto another form). Leg amounts are
 * formatted exactly from integer minor units; without a currency precision the text stays empty
 * rather than inventing digits.
 */
internal fun importDecisionDraftFormForRow(
    row: ImportReviewRow,
    input: ImportDecisionDraftInput,
    currencyPrecision: Int?,
    mixedTargetPrecision: Int? = null,
): ImportDecisionDraft? {
    if (input.shape != importDecisionDraftShapeForRow(row)) return null
    val (confirmedAtText, markerPrecision) = decodeDraftConfirmedAt(input.explicitConfirmedAt)
    val legPrecision =
        if (input.shape == ImportDecisionDraftShape.MIXED_PAYMENT) {
            markerPrecision
                ?: mixedTargetPrecision?.takeIf { it in 0..18 }
                ?: currencyPrecision?.takeIf { it in 0..18 }
        } else {
            currencyPrecision
        }

    fun legText(minor: Long?): String = if (minor != null && legPrecision != null) formatMinorUnits(minor, legPrecision) else ""
    return when (input.shape) {
        ImportDecisionDraftShape.ORDINARY_FLOW ->
            ImportDecisionDraft(
                categoryId = input.categoryId,
                fundingAccountId = input.fundingAccountId,
            )

        ImportDecisionDraftShape.TRANSFER_FLOW ->
            ImportDecisionDraft(
                fromAccountId = input.fromAccountId,
                toAccountId = input.toAccountId,
            )

        ImportDecisionDraftShape.CREDIT_EXPENSE ->
            ImportDecisionDraft(
                categoryId = input.categoryId,
                creditLiabilityAccountId = input.creditLiabilityAccountId,
            )

        ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND ->
            ImportDecisionDraft(
                categoryId = input.categoryId,
                creditLiabilityAccountId = input.creditLiabilityAccountId,
                originalTransactionId = input.originalTransactionId,
            )

        ImportDecisionDraftShape.CREDIT_REPAYMENT ->
            ImportDecisionDraft(
                assetAccountId = input.assetAccountId,
                creditLiabilityAccountId = input.creditLiabilityAccountId,
            )

        ImportDecisionDraftShape.MIXED_PAYMENT ->
            ImportDecisionDraft(
                categoryId = input.categoryId,
                assetAccountId = input.assetAccountId,
                creditLiabilityAccountId = input.creditLiabilityAccountId,
                assetLegAmountText = legText(input.assetLegMinor),
                creditLegAmountText = legText(input.creditLegMinor),
                confirmedAtText = confirmedAtText.orEmpty(),
            )
    }
}

/** Restores a stored draft using the explicit marker or the legacy precision contract. */
internal fun restoreImportDecisionDraftForm(
    row: ImportReviewRow,
    input: ImportDecisionDraftInput,
    mixedTargetPrecision: Int?,
): ImportDecisionDraft? {
    val precision = importDecisionDraftRestorePrecision(row, input, mixedTargetPrecision)
    return importDecisionDraftFormForRow(row, input, precision)
}

/**
 * Resolves the target-account precision for a mixed-payment draft from the catalog snapshot,
 * falling back to the authoritative catalog when the snapshot lacks the account.
 */
internal fun importDraftMixedTargetPrecision(
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
    assetAccountId: AccountId?,
    creditLiabilityAccountId: AccountId?,
): Int? {
    val assetId = assetAccountId ?: return null
    val snapshotAccounts = snapshot?.manageableAccounts.orEmpty()
    val snapshotAsset = snapshotAccounts.firstOrNull { it.accountId == assetId }
    if (snapshotAsset != null) {
        val precision = snapshotAsset.currency.precision.takeIf { it in 0..18 } ?: return null
        if (creditLiabilityAccountId != null) {
            val credit = snapshotAccounts.firstOrNull { it.accountId == creditLiabilityAccountId } ?: return null
            val creditPrecision = credit.currency.precision.takeIf { it in 0..18 } ?: return null
            if (creditPrecision != precision) return null
        }
        return precision
    }
    val catalogAccounts = catalog?.accounts.orEmpty()
    val catalogAccount = catalogAccounts.firstOrNull { it.id == assetId } ?: return null
    val precision = catalogAccount.currency.precision.takeIf { it in 0..18 } ?: return null
    if (creditLiabilityAccountId != null) {
        val credit = catalogAccounts.firstOrNull { it.id == creditLiabilityAccountId }
        if (credit != null) {
            val creditPrecision = credit.currency.precision.takeIf { it in 0..18 } ?: return null
            if (creditPrecision != precision) return null
        }
    }
    return precision
}

/**
 * D-376 batch 2: restores a whole session's saved drafts in ONE pass, keyed by candidate.
 *
 * The per-candidate reverse projection ([importDecisionDraftFormForRow]) is reused verbatim, but
 * the row lookup is indexed once instead of probing the list per draft. A draft whose stored shape
 * no longer matches the row is ignored (the same stale-shape rule as the single-candidate read),
 * and a candidate absent from [rows] is skipped rather than shown on the wrong row.
 */
internal fun restoreImportDecisionDrafts(
    rows: List<ImportReviewRow>,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraftInput>,
    mixedTargetPrecisionFor: ((ImportReviewRow, ImportDecisionDraftInput) -> Int?)? = null,
): Map<ImportCandidateId, ImportDecisionDraft> {
    if (savedDrafts.isEmpty() || rows.isEmpty()) return emptyMap()
    val rowsById = rows.associateBy { it.candidateId }
    val restored = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    for ((candidateId, input) in savedDrafts) {
        val row = rowsById[candidateId] ?: continue
        val targetPrecision =
            if (input.shape == ImportDecisionDraftShape.MIXED_PAYMENT) {
                mixedTargetPrecisionFor?.invoke(row, input)
            } else {
                null
            }
        val form = restoreImportDecisionDraftForm(row, input, targetPrecision) ?: continue
        restored[candidateId] = form
    }
    return restored
}

/**
 * The unified precision contract for restoring a stored mixed-payment draft. New saves carry an
 * explicit precision marker in the existing optional confirmation-time TEXT column; legacy rows
 * without that marker are only interpreted when the source and target precision agree. A legacy
 * untagged draft under mismatched precisions is ambiguous, so its legs stay unparsed rather than
 * being guessed (and possibly rescaled) from the sum. No DB schema change is involved.
 */
internal fun importDecisionDraftRestorePrecision(
    row: ImportReviewRow,
    input: ImportDecisionDraftInput,
    targetPrecision: Int?,
): Int? {
    val sourcePrecision = row.currencyPrecision
    if (input.shape != ImportDecisionDraftShape.MIXED_PAYMENT) return sourcePrecision
    val markerPrecision = decodeDraftConfirmedAt(input.explicitConfirmedAt).second
    if (markerPrecision != null) return markerPrecision
    if (targetPrecision == null || targetPrecision !in 0..18) return sourcePrecision
    if (sourcePrecision == null || sourcePrecision !in 0..18) return targetPrecision
    if (sourcePrecision == targetPrecision) return targetPrecision
    return null
}

private fun importDraftLegMinor(
    text: String,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit,
): Long? =
    if (text.isBlank()) {
        null
    } else {
        when (val parsed = parseAmount.parse(text, currency)) {
            is ParseManualExpenseAmount.Result.Valid -> parsed.minorUnits
            is ParseManualExpenseAmount.Result.Invalid -> null
        }
    }

/**
 * The provider-neutral family of one mapping. The key is built from facts the source already
 * exposes generically — the ordinary category family, the actual fund direction, the funding
 * state and whether the status proves settlement — and from nothing personal: no counterparty,
 * merchant, note, raw order number or provider file name enters it, so re-importing the same
 * shape on another day still finds the user's earlier "remember" choice.
 *
 * A category family is direction-specific (an expense category never maps onto an income row), so
 * a direction it cannot serve returns null instead of a misleading key.
 */
internal fun importMappingSemanticKey(
    row: ImportReviewRow,
    dimension: ImportMappingDimension,
): String? {
    val direction = row.directionToken?.takeIf { it == "in" || it == "out" } ?: return null
    val family =
        when (dimension) {
            ImportMappingDimension.FUNDING_ACCOUNT -> "funding_account"
            ImportMappingDimension.EXPENSE_CATEGORY -> {
                if (direction != "out") return null
                "ordinary_expense_category"
            }
            ImportMappingDimension.INCOME_CATEGORY -> {
                if (direction != "in") return null
                "ordinary_income_category"
            }
        }
    val verified = if (importRouteStatusProvesSettlement(row.statusToken)) "verified" else "unverified"
    return "$family|direction=$direction|funding=${row.fundingState.name.lowercase()}|$verified"
}

/**
 * The category dimension a row's actual fund direction can remember. An expense row can never
 * carry an income-category mapping (and vice versa), so a directionless row returns null.
 */
internal fun importMappingDimensionForCategory(row: ImportReviewRow): ImportMappingDimension? =
    when (row.directionToken) {
        "out" -> ImportMappingDimension.EXPENSE_CATEGORY
        "in" -> ImportMappingDimension.INCOME_CATEGORY
        else -> null
    }

/**
 * Fills only the fields the user has not edited yet, and only when the remembered target is still
 * present in the CURRENT catalog ([accountAllowed]/[categoryAllowed]) and still belongs to a column
 * the row's shape can read. A mapping never changes a stored route or a confirmation: it returns
 * form input for a future edit, and the caller writes it only when the user explicitly chooses
 * "remember this choice". A field already set by the user (or by an earlier mapping) is left
 * exactly as it is, so a mapping can never overwrite an edit; a credit-liability account is never
 * treated as a funding/ordinary account.
 */
internal fun applyImportMappingToDraft(
    row: ImportReviewRow,
    draft: ImportDecisionDraft,
    mapping: ImportMappingRecord?,
    accountAllowed: (AccountId) -> Boolean = { true },
    categoryAllowed: (CategoryId) -> Boolean = { true },
): ImportDecisionDraft {
    if (mapping == null) return draft
    val shape = importDecisionDraftShapeForRow(row) ?: return draft
    if (mapping.semanticKey != importMappingSemanticKey(row, mapping.dimension)) return draft
    val editable = importDecisionDraftEditableFields(shape)
    // The mapping type belongs to ledger-application, so its public properties cannot be smart-cast
    // here; the two nullable targets are captured once and the locals drive every check below.
    val accountId = mapping.accountId
    val categoryId = mapping.categoryId
    return when (mapping.dimension) {
        ImportMappingDimension.FUNDING_ACCOUNT ->
            if (ImportDecisionDraftField.FUNDING_ACCOUNT in editable &&
                draft.fundingAccountId == null &&
                accountId != null &&
                accountAllowed(accountId)
            ) {
                draft.copy(fundingAccountId = accountId)
            } else {
                draft
            }
        ImportMappingDimension.EXPENSE_CATEGORY,
        ImportMappingDimension.INCOME_CATEGORY,
        ->
            if (ImportDecisionDraftField.CATEGORY in editable &&
                draft.categoryId == null &&
                categoryId != null &&
                categoryAllowed(categoryId)
            ) {
                draft.copy(categoryId = categoryId)
            } else {
                draft
            }
    }
}

/**
 * A failed draft write is never destructive: the form stays on screen and keeps every field, so
 * the user can retry after a conflict or a corrected value. The host uses this to decide that no
 * UI state should be cleared.
 */
internal fun importDraftFailureKeepsForm(result: ImportDecisionDraftWriteResult): Boolean =
    when (result) {
        is ImportDecisionDraftWriteResult.Saved -> false
        ImportDecisionDraftWriteResult.CandidateNotFound,
        ImportDecisionDraftWriteResult.StrayField,
        ImportDecisionDraftWriteResult.RevisionConflict,
        ImportDecisionDraftWriteResult.AmountInvalid,
        -> true
    }
