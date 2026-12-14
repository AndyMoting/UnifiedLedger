package com.unifiedledger.ui

import com.unifiedledger.application.CatalogCommandResult

/**
 * The startup catalog snapshot load's retry and diagnosis rules (D-215's bounded-retry policy,
 * reused instead of a second local constant set). [catalogLoadShouldRetryNotReady] is true while
 * the shared attempt bound admits another [LeaseOutcome.NotReady] re-attempt, so a transient
 * runtime refusal cannot leave the first catalog load dead — the exact failure this batch fixes.
 *
 * Every failure reason is a short English token (never an amount, a ledger name, a file name or a
 * device path): `notReady`, `snapshotNull`, `snapshotError:<SimpleName>`, `catalogError:<SimpleName>`
 * and the outer `loadError:<SimpleName>`. The `<SimpleName>` half keeps the exception class visible
 * in the banner and the startup trace, so a swallowed error can no longer hide its own type.
 */
internal const val CATALOG_LOAD_REASON_NOT_READY: String = "notReady"

internal const val CATALOG_LOAD_REASON_SNAPSHOT_NULL: String = "snapshotNull"

internal const val CATALOG_LOAD_REASON_SNAPSHOT_ERROR_PREFIX: String = "snapshotError:"

internal const val CATALOG_LOAD_REASON_CATALOG_ERROR_PREFIX: String = "catalogError:"

internal const val CATALOG_LOAD_REASON_ERROR_PREFIX: String = "loadError:"

/**
 * The honest post-command read failure: the command landed, but the new catalog could not be read.
 * Kept beside the reason tokens so the notice selection and its display text share one definition.
 */
internal const val CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE: String = "操作已提交，但目录读取失败，请返回或刷新后核对"

/** The reject/conflict fallback when a result carries no banner of its own (never a success claim). */
internal const val CATALOG_COMMAND_NOT_APPLIED_SNAPSHOT_UNAVAILABLE_MESSAGE: String = "操作未生效，且目录读取失败，请返回或刷新后核对"

/**
 * Pure attempt bound: true while fewer than [InitialReadLeaseRetry.MAX_ATTEMPTS] attempts have
 * been made. [attemptsMade] counts attempts already performed, so the fourth attempt is the last
 * one and a fifth is never started.
 */
internal fun catalogLoadShouldRetryNotReady(attemptsMade: Int): Boolean = InitialReadLeaseRetry.attemptsRemaining(attemptsMade)

/** The stable, privacy-free reason token for a thrown snapshot read (`snapshotError:<SimpleName>`). */
internal fun catalogSnapshotReadErrorReason(error: Throwable): String =
    CATALOG_LOAD_REASON_SNAPSHOT_ERROR_PREFIX + catalogLoadThrowableName(error)

/** The stable, privacy-free reason token for a thrown catalog read (`catalogError:<SimpleName>`). */
internal fun catalogReadErrorReason(error: Throwable): String =
    CATALOG_LOAD_REASON_CATALOG_ERROR_PREFIX + catalogLoadThrowableName(error)

/** The outer-load bucket for a throw outside the two per-read catches (`loadError:<SimpleName>`). */
internal fun catalogLoadErrorReason(error: Throwable): String =
    CATALOG_LOAD_REASON_ERROR_PREFIX + catalogLoadThrowableName(error)

/** Plain Chinese copy for one reason token; the token stays visible so a report is actionable. */
internal fun catalogLoadFailureMessage(reason: String): String =
    if (reason == CATALOG_LOAD_REASON_NOT_READY) {
        "账户目录暂时忙，请点重试（$reason）"
    } else {
        "账户目录读取失败，请点重试（$reason）"
    }

/**
 * The banner for a catalog command that could not run because no version is available yet. When
 * the last load has a diagnosed failure, its message (with the reason token) replaces the generic
 * "not ready" copy; otherwise the existing default stays byte-identical.
 */
internal fun catalogUnavailableMessageForCommand(loadFailureReason: String?): String =
    loadFailureReason?.let(::catalogLoadFailureMessage) ?: DEFAULT_CATALOG_UNAVAILABLE_MESSAGE

/**
 * The banner when a catalog command completed but its fresh snapshot is absent. A landed command
 * (Accepted / NoChange — the reducer's existing refresh predicate) keeps the honest "committed but
 * unreadable" wording; a Rejected / Conflict keeps ITS OWN rejection banner, so the UI never
 * claims an operation was submitted when the command was refused.
 */
internal fun catalogSnapshotUnavailableNoticeFor(
    result: CatalogCommandResult,
    catalogNoticeFor: (CatalogCommandResult) -> CatalogNotice?,
): CatalogNotice =
    if (shouldRefreshReadModelAfterCatalogCommand(result)) {
        CatalogNotice(CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE, error = true)
    } else {
        catalogNoticeFor(result)
            ?: CatalogNotice(CATALOG_COMMAND_NOT_APPLIED_SNAPSHOT_UNAVAILABLE_MESSAGE, error = true)
    }

/** The exception's simple class name, never a message (a message may carry user data). */
private fun catalogLoadThrowableName(error: Throwable): String = error::class.simpleName ?: "Throwable"
