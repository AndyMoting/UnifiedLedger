package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.PresentationTimeRole
import com.unifiedledger.application.PresentationValue
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistory
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.application.presentationValueText
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.TechnicalInfoSection
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cBusinessKindText
import com.unifiedledger.ui.cBusinessTimeText
import com.unifiedledger.ui.cTransactionDetailTechnicalRows
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigEntryChip
import com.unifiedledger.ui.components.hig.HigEntryChipRow
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.detailCorrectionAffordancesVisible
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.transactionDetailFailureText
import com.unifiedledger.ui.transactionDetailHeadlineAmount
import com.unifiedledger.ui.transactionDetailHeadlineSubLine
import com.unifiedledger.ui.transactionVersionHistoryFailureText

/** The §10.3 toolbar title and the two group headers, taken from the spec's own words. */
internal const val HIG_DETAIL_TITLE: String = "详情"
internal const val HIG_DETAIL_FACTS_HEADER: String = "账务事实"
internal const val HIG_DETAIL_AUDIT_HEADER: String = "来源与审计"

/** The existing detail-entry words of the P8 page (`P503LedgerView`'s two buttons). */
internal const val HIG_DETAIL_CORRECTION_TEXT: String = "修正"
internal const val HIG_DETAIL_VOID_TEXT: String = "作废"

/** §10.3 分组前的 12dp 间隔、动作列 gap 10 与外边距 16. */
private val HIG_DETAIL_GROUP_GAP = 12.dp
private val HIG_DETAIL_ACTION_GAP = 10.dp
private val HIG_DETAIL_SIDE_PADDING = 16.dp
private val HIG_DETAIL_BOTTOM_PADDING = 24.dp

/** One §10.3 key-value line of a group: the field's label and its exact value text. */
internal data class HigDetailRow(
    val label: String,
    val value: String,
)

/**
 * The amount ink of the detail hero (§4.2 金额配色): 支出 is the neutral `label`, 收入 the `positiveInk`
 * and every other kind the muted `label2`. A pure decision, so the colour choice is asserted without a
 * composition and no screen derives it from the sign of a formatted string.
 */
internal enum class HigDetailAmountInk {
    NEUTRAL,
    INCOME,
    MUTED,
}

/** §4.2's amount ink for one transaction kind. */
internal fun higDetailAmountInk(kind: TransactionKind): HigDetailAmountInk =
    when (kind) {
        TransactionKind.EXPENSE -> HigDetailAmountInk.NEUTRAL
        TransactionKind.INCOME -> HigDetailAmountInk.INCOME
        else -> HigDetailAmountInk.MUTED
    }

/**
 * The §10.3 「账务事实」 rows: the business type and both persisted times, each through the existing
 * frozen projections. The 分类 cell and the per-leg rows are separate widgets below (a chip row and one
 * exact line per leg), so this list stays a plain key-value projection.
 */
internal fun higDetailFactRows(
    detail: TransactionDetail,
    profile: UiPresentationProfile,
): List<HigDetailRow> =
    listOf(
        HigDetailRow("类型", cBusinessKindText(detail.kind, profile)),
        HigDetailRow(PresentationTimeRole.OCCURRED.label, cBusinessTimeText(detail.occurredAt, PresentationTimeRole.OCCURRED, profile)),
        HigDetailRow(PresentationTimeRole.STATISTICS.label, cBusinessTimeText(detail.statisticsAt, PresentationTimeRole.STATISTICS, profile)),
    )

/**
 * The §10.3 「来源与审计」 rows: the creation entry (the frozen lineage label), the version chain's
 * current number and length, and — when the chain is readable — its two EDGE versions as 创建 and
 * 最近修订.
 *
 * The version read carries no creation timestamp of its own, so the two edge rows state the version
 * number and that version's own occurred time, which is the only stored business instant the chain
 * carries; the row never claims an audit time the ledger does not record. An unavailable chain states its
 * own typed failure copy in the 版本 row and emits no edge rows rather than inventing one.
 */
internal fun higDetailAuditRows(
    detail: TransactionDetail,
    versionHistory: TransactionVersionHistoryResult?,
    profile: UiPresentationProfile,
): List<HigDetailRow> {
    val rows = ArrayList<HigDetailRow>(4)
    rows.add(HigDetailRow("来源", detail.creationEntry.label))
    val history = (versionHistory as? TransactionVersionHistoryResult.Success)?.history
    rows.add(
        HigDetailRow(
            "版本",
            when {
                history != null -> higVersionSummaryText(history)
                versionHistory == null -> presentationValueText(PresentationValue.NotLoaded)
                else -> transactionVersionHistoryFailureText(versionHistory)
            },
        ),
    )
    if (history != null && history.versions.isNotEmpty()) {
        val first = history.versions.first()
        val last = history.versions.last()
        rows.add(HigDetailRow("创建", higVersionEdgeText(first.versionNumber, cBusinessTimeText(first.times.occurredAt, PresentationTimeRole.OCCURRED, profile))))
        rows.add(HigDetailRow("最近修订", higVersionEdgeText(last.versionNumber, cBusinessTimeText(last.times.occurredAt, PresentationTimeRole.OCCURRED, profile))))
    }
    return rows
}

/** `当前版本 {n}（共 {N} 个版本）` — the existing 版本/当前版本 words, stated once. */
internal fun higVersionSummaryText(history: TransactionVersionHistory): String {
    val current = history.versions.firstOrNull { version -> version.id == history.currentVersionId }
    val number = current?.versionNumber?.toString() ?: "—"
    return "当前版本 $number（共 ${history.versions.size} 个版本）"
}

/** One chain edge: `版本 {n} · 发生 {time}`, never a second audit claim. */
internal fun higVersionEdgeText(
    versionNumber: Int,
    occurredText: String,
): String = "版本 $versionNumber · 发生 $occurredText"

/**
 * The 分类 cell's chips: the legs' current category names in leg order, de-duplicated. A detail whose legs
 * carry no category mapping states the frozen 未分类 word instead — the missing-value fact stays visible
 * rather than the cell disappearing. The names come from the detail payload, so a chip can never claim a
 * category the transaction does not have; without the stable `CategoryId` on this projection the chips are
 * colourless (no slot is invented from a name).
 */
internal fun higDetailCategoryChips(detail: TransactionDetail): List<HigEntryChip> {
    val names = LinkedHashSet<String>()
    detail.legs.forEach { leg -> leg.categoryName?.takeIf { name -> name.isNotBlank() }?.let(names::add) }
    if (names.isEmpty()) return listOf(HigEntryChip(label = presentationValueText(PresentationValue.Unclassified), slot = null))
    return names.map { name -> HigEntryChip(label = name, slot = null) }
}

/**
 * The HIG transaction detail (spec §10.3; D-S3-2-4): the inline toolbar, the hero, the two key-value
 * groups, the collapsed technical area and the action column.
 *
 * Every value comes from the existing frozen projections — `transactionDetailHeadlineAmount`,
 * `transactionDetailHeadlineSubLine`, `cBusinessKindText`, `cBusinessTimeText`,
 * `cTransactionDetailTechnicalRows` — so the HIG page and the P8 page state the same facts. Both
 * callbacks are the host's existing ones and the buttons appear exactly when
 * [detailCorrectionAffordancesVisible] admits them (G2); the annotation-edit and route-replacement
 * entries are NOT part of §10.3's layout and are registered as an open issue, not invented here.
 *
 * D-S3-2-7: every amount on this page (the hero, each leg, the reconciliation lines inside the technical
 * rows' source values) goes through [higMaskedAmount] at the render site, and the same masked text is what
 * the widget paints — no unmasked amount is left in the semantics tree.
 */
@Composable
internal fun HigTransactionDetailScreen(
    detail: TransactionDetailResult,
    onClose: (() -> Unit)?,
    onEditTransaction: ((TransactionDetail) -> Unit)? = null,
    onVoidTransaction: ((TransactionDetail) -> Unit)? = null,
    versionHistory: TransactionVersionHistoryResult? = null,
) {
    val tokens = LocalUiTokens.current
    val profile = LocalUiPresentationProfile.current
    val masked = LocalAmountMask.current
    Column(Modifier.fillMaxSize()) {
        HigTopBar(title = HIG_DETAIL_TITLE, inline = true, onBack = onClose, backLabel = HIG_HOME_TITLE)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = HIG_DETAIL_SIDE_PADDING),
        ) {
            when (detail) {
                is TransactionDetailResult.Success -> {
                    val data = detail.detail
                    DetailHero(data = data, profile = profile, masked = masked)
                    Spacer(Modifier.height(HIG_DETAIL_GROUP_GAP))
                    HigDayHeader(leftText = HIG_DETAIL_FACTS_HEADER)
                    higDetailFactRows(data, profile).forEach { row ->
                        DetailKeyValueRow(label = row.label, value = row.value)
                    }
                    DetailCategoryRow(chips = higDetailCategoryChips(data))
                    data.legs.forEach { leg ->
                        DetailKeyValueRow(
                            label = leg.accountName,
                            value = higMaskedAmount(presentationAmountText(leg.amount.minorUnits, leg.amount.currency), masked),
                        )
                    }
                    Spacer(Modifier.height(HIG_DETAIL_GROUP_GAP))
                    HigDayHeader(leftText = HIG_DETAIL_AUDIT_HEADER)
                    higDetailAuditRows(data, versionHistory, profile).forEach { row ->
                        DetailKeyValueRow(label = row.label, value = row.value)
                    }
                    Spacer(Modifier.height(HIG_DETAIL_GROUP_GAP))
                    TechnicalInfoSection(
                        rows = cTransactionDetailTechnicalRows(data),
                        toggleKey = data.transactionId,
                    )
                    val affordances =
                        detailCorrectionAffordancesVisible(
                            kind = data.kind,
                            creationEntry = data.creationEntry,
                            isEffective = true,
                            hasCorrectionOrigin = onEditTransaction != null,
                            hasVoidTarget = onVoidTransaction != null,
                            importFieldCorrectionEligible = data.importFieldCorrectionEligible,
                        )
                    if (affordances.any) {
                        Spacer(Modifier.height(HIG_DETAIL_GROUP_GAP))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(HIG_DETAIL_ACTION_GAP),
                        ) {
                            if (affordances.edit) {
                                HigButton(
                                    text = HIG_DETAIL_CORRECTION_TEXT,
                                    onClick = { onEditTransaction?.invoke(data) },
                                    modifier = Modifier.fillMaxWidth(),
                                    variant = HigButtonVariant.Tinted,
                                    size = HigButtonSize.Large,
                                )
                            }
                            if (affordances.void) {
                                HigButton(
                                    text = HIG_DETAIL_VOID_TEXT,
                                    onClick = { onVoidTransaction?.invoke(data) },
                                    modifier = Modifier.fillMaxWidth(),
                                    variant = HigButtonVariant.Destructive,
                                    size = HigButtonSize.Large,
                                )
                            }
                        }
                    }
                }
                TransactionDetailResult.NotFound,
                TransactionDetailResult.InvalidState,
                TransactionDetailResult.Unavailable,
                -> {
                    Text(
                        text = transactionDetailFailureText(detail),
                        style = tokens.type.body,
                        color = tokens.label,
                        modifier = Modifier.padding(top = tokens.spacing.s16),
                    )
                }
            }
            Spacer(Modifier.height(HIG_DETAIL_BOTTOM_PADDING))
        }
    }
}

/** §10.3 hero: the title (note first), the `title1` tabular amount and the frozen sub-line. */
@Composable
private fun DetailHero(
    data: TransactionDetail,
    profile: UiPresentationProfile,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val title = data.note?.takeIf { note -> note.isNotBlank() } ?: cBusinessKindText(data.kind, profile)
    val amount = transactionDetailHeadlineAmount(data)
    Column(Modifier.fillMaxWidth().padding(top = HIG_DETAIL_GROUP_GAP)) {
        Text(text = title, style = tokens.type.title3, color = tokens.label)
        if (amount != null) {
            Text(
                text = higMaskedAmount(amount, masked),
                style = tokens.type.title1,
                color =
                    when (higDetailAmountInk(data.kind)) {
                        HigDetailAmountInk.NEUTRAL -> tokens.label
                        HigDetailAmountInk.INCOME -> tokens.positiveInk
                        HigDetailAmountInk.MUTED -> tokens.label2
                    },
                maxLines = 1,
            )
        }
        Text(text = transactionDetailHeadlineSubLine(data, profile), style = tokens.type.footnote, color = tokens.label2)
    }
}

/**
 * One key-value line of a §10.3 group: the label in `footnote label2`, the value right-aligned in `body`
 * and free to wrap. It is intentionally not [com.unifiedledger.ui.components.hig.HigRow]: a group value can
 * be the version read's failure copy, which must stay readable instead of being clipped to one line.
 */
@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.s8),
        verticalAlignment = Alignment.Top,
    ) {
        Text(text = label, style = tokens.type.footnote, color = tokens.label2)
        Spacer(Modifier.width(tokens.spacing.s12))
        Text(
            text = value,
            style = tokens.type.body,
            color = tokens.label,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The 分类 cell: its label plus the chip row, right-aligned (the chips are display only). */
@Composable
private fun DetailCategoryRow(chips: List<HigEntryChip>) {
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "分类", style = tokens.type.footnote, color = tokens.label2)
        Spacer(Modifier.width(tokens.spacing.s12))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            HigEntryChipRow(chips = chips)
        }
    }
    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
}
