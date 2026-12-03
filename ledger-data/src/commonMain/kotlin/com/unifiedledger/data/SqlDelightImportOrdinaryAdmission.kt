package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * D-143 current-catalog admission for D-372 ordinary import rows.
 *
 * A proven WeChat/Alipay ordinary row (routed or unrouted) and EVERY explicit refund fallback may
 * only use an account the CURRENT persisted catalog says is an active, user-owned, real ASSET. The
 * injected LedgerCatalog is a snapshot and is never proof: the decision reads `catalog_account` by
 * (ledger, account) inside the caller's claim transaction. A missing row is a rejection for a
 * proven wallet row and for the fallback, even when the caller's snapshot still says active — the
 * production bootstrap always persists a real catalog, and an empty catalog or a caller snapshot
 * is not permission. The fallback never uses the headerless compatibility arm.
 *
 * A headerless legacy ordinary row with NO provider evidence keeps the old admission (there is no
 * format and no trusted status/kind to claim a provider), except that a persisted catalog row that
 * is already inactive (or non-owned/non-real/non-asset) is still a typed rejection. Known bank and
 * self-entry formats are explicitly out of this task and keep their old admission unchanged.
 */
internal class SqlDelightImportOrdinaryAdmission(
    private val database: LedgerDatabase,
) {
    internal enum class Decision { ADMITTED, REJECTED, NOT_APPLICABLE }

    internal fun decide(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        sourceId: String,
        candidateKind: String,
        statusToken: String?,
        accountId: String,
        fallback: Boolean,
    ): Decision {
        if (fallback) return decideRequiredCurrent(ledgerId, accountId)
        val format =
            database.ledgerQueries
                .selectImportSourceSessionFormat(ledgerId.value, sourceId)
                .executeAsOneOrNull()
        val candidateRule =
            database.ledgerQueries
                .selectImportCandidateRule(ledgerId.value, candidateId.value)
                .executeAsOneOrNull()
        return when (providerClass(format, candidateKind, statusToken, candidateRule)) {
            ProviderClass.WALLET -> decideRequiredCurrent(ledgerId, accountId)
            ProviderClass.BANK_OR_SELF -> Decision.NOT_APPLICABLE
            ProviderClass.UNKNOWN_LEGACY -> decideUnknownLegacy(ledgerId, accountId)
        }
    }

    /** A proven wallet row or the fallback: the persisted row is the only authority. */
    private fun decideRequiredCurrent(
        ledgerId: LedgerId,
        accountId: String,
    ): Decision {
        val stored =
            database.ledgerQueries
                .selectCatalogAccount(ledgerId.value, accountId)
                .executeAsOneOrNull() ?: return Decision.REJECTED
        return if (isAdmissible(stored.kind, stored.owned_by_user, stored.real_account, stored.active)) {
            Decision.ADMITTED
        } else {
            Decision.REJECTED
        }
    }

    /**
     * A headerless legacy row with no provider evidence keeps the old admission, except that a
     * persisted catalog row already proves the account cannot be used: that is never bypassed.
     */
    private fun decideUnknownLegacy(
        ledgerId: LedgerId,
        accountId: String,
    ): Decision {
        val stored =
            database.ledgerQueries
                .selectCatalogAccount(ledgerId.value, accountId)
                .executeAsOneOrNull() ?: return Decision.NOT_APPLICABLE
        return if (isAdmissible(stored.kind, stored.owned_by_user, stored.real_account, stored.active)) {
            Decision.NOT_APPLICABLE
        } else {
            Decision.REJECTED
        }
    }

    private fun providerClass(
        format: String?,
        candidateKind: String,
        statusToken: String?,
        candidateRule: String?,
    ): ProviderClass {
        val walletFormats =
            setOf(
                ImportFormatCapabilities.WECHAT_XLSX.identifier.value,
                ImportFormatCapabilities.ALIPAY_CSV.identifier.value,
            )
        val bankOrSelfFormats =
            setOf(
                ImportFormatCapabilities.CMB_CSV.identifier.value,
                ImportFormatCapabilities.CCB_XLS.identifier.value,
                ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier.value,
            )
        if (format != null) {
            return when (format) {
                in walletFormats -> ProviderClass.WALLET
                in bankOrSelfFormats -> ProviderClass.BANK_OR_SELF
                else -> ProviderClass.UNKNOWN_LEGACY
            }
        }
        if (candidateRule == "self_entry_v1") return ProviderClass.BANK_OR_SELF
        // Pre-session legacy: the same trusted provider signals the repair entry uses. A bare
        // `settled` token never claims a provider; anything else stays unknown legacy.
        return if (candidateKind == "transfer_flow_missing_leg" ||
            statusToken == "对方已退还" ||
            statusToken in IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS
        ) {
            ProviderClass.WALLET
        } else {
            ProviderClass.UNKNOWN_LEGACY
        }
    }

    private fun isAdmissible(
        kind: String,
        ownedByUser: Long,
        realAccount: Long,
        active: Long,
    ): Boolean =
        kind == "ASSET" && ownedByUser == 1L && realAccount == 1L && active == 1L

    private enum class ProviderClass { WALLET, BANK_OR_SELF, UNKNOWN_LEGACY }
}
