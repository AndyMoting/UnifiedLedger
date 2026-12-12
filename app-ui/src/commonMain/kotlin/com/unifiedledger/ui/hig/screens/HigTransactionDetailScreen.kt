package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.PresentationTimeRole
import com.unifiedledger.application.PresentationValue
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistory
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.application.presentationValueText
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.TechnicalInfoRow
import com.unifiedledger.ui.TransactionDetailReturnTo
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cBusinessKindText
import com.unifiedledger.ui.cBusinessTimeText
import com.unifiedledger.ui.cTechnicalInfoDisclosure
import com.unifiedledger.ui.cTransactionAnnotationUserLine
import com.unifiedledger.ui.cTransactionDetailTechnicalRows
import com.unifiedledger.ui.components.hig.HigEntryChip
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.detailCorrectionAffordancesVisible
import com.unifiedledger.ui.higShellBackLabel
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.transactionDetailFailureText
import com.unifiedledger.ui.transactionDetailHeadlineAmount
import com.unifiedledger.ui.transactionDetailHeadlineSubLine
import com.unifiedledger.ui.transactionVersionHistoryFailureText
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The §10.3 toolbar title and the two group headers, taken from the spec's own words. */
internal const val HIG_DETAIL_TITLE: String = "详情"
internal const val HIG_DETAIL_FACTS_HEADER: String = "账务事实"
internal const val HIG_DETAIL_AUDIT_HEADER: String = "来源与审计"

/**
 * The two data blocks the §10.3 enumeration does not name but §10's preamble requires the screen to keep
 * ("数据与文案完全沿用既有投影"; r1 P2-11). Their titles are the existing P8 block titles word for word.
 */
internal const val HIG_DETAIL_RECONCILIATION_HEADER: String = "资金腿对账"
internal const val HIG_DETAIL_ANNOTATION_HEADER: String = "标签与商家历史"
internal const val HIG_DETAIL_ANNOTATION_EMPTY_TEXT: String = "该交易没有注释历史。"
internal const val HIG_DETAIL_RECONCILIATION_ROLLUP_LABEL: String = "对账汇总"

/**
 * The ineligible leg's status word — the frozen copy `reconciliationLegContentDescription` already uses
 * (`P503LedgerViewPresentation`), reused verbatim so the two surfaces cannot phrase it differently.
 */
internal const val HIG_DETAIL_RECONCILIATION_INELIGIBLE_TEXT: String = "—（无对账资格）"

/** The existing detail-entry words of the P8 page (`P503LedgerView`'s two buttons). */
internal const val HIG_DETAIL_CORRECTION_TEXT: String = "修正"
internal const val HIG_DETAIL_VOID_TEXT: String = "作废"

/** The 「分类」 row label of the facts card: the existing word the old cell already painted. */
private const val HIG_DETAIL_CATEGORY_LABEL: String = "分类"

/** 动作组前的 12dp 间隔、动作列 gap 10 与外边距 16. */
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
 * The inline toolbar's back label of one entry tab (r1 P2-7, r2 P2-1): the frozen tab word itself, through
 * the same [higShellBackLabel] the shell uses for a pushed shell page. Pure and total, so the label rule is
 * asserted without constructing a carried return surface.
 */
internal fun higDetailBackLabelFor(tab: P503Tab): String = higShellBackLabel(tab)

/**
 * The tab a detail was opened from — the entry tab whose label the back affordance states.
 *
 * `null` is the HOME flow row; an account-flow detail is entered from the accounts tab and a report
 * drilldown from the analysis tab. A search-result detail is pushed from the HOME tab: the search capsule
 * lives only on the home screen (`openSearch` is its sole caller) and the reducer fills that state's
 * `originTab` from the same carried overview (`carriedSearch.overview.selectedTab`), so the entry tab is
 * 首页 — the label follows this one mapping rather than a literal, and a future search entry from another
 * tab changes only this function. (A dedicated 「搜索」 word would be a product wording decision; the r2
 * review registers it, this batch does not invent it.)
 */
internal fun higDetailOriginTab(returnTo: TransactionDetailReturnTo?): P503Tab =
    when (returnTo) {
        null,
        is TransactionDetailReturnTo.Search,
        -> P503Tab.HOME
        is TransactionDetailReturnTo.AccountsFlow -> P503Tab.ACCOUNTS
        is TransactionDetailReturnTo.ReportDrilldown -> P503Tab.ANALYSIS
    }

/**
 * The inline toolbar's back label of one detail entry: the entry tab's own frozen word (r1 P2-7).
 * A secondary detail never claims to return 首页 unless 首页 is the tab it was opened from.
 */
internal fun higDetailBackLabel(returnTo: TransactionDetailReturnTo?): String = higDetailBackLabelFor(higDetailOriginTab(returnTo))

/**
 * The 「资金腿对账」 rows (r1 P2-11): one line per leg stating that account's eligibility/status, plus the
 * rollup row. The status words are the existing frozen ones (`P408ReconciliationStatus.label` and the
 * ineligible 「—（无对账资格）」 of `reconciliationLegContentDescription`); the rollup's `null` state is the
 * same frozen 无对账资格 word through [presentationValueText]. Nothing here computes a status.
 */
internal fun higReconciliationRows(detail: TransactionDetail): List<HigDetailRow> {
    val rows = ArrayList<HigDetailRow>(detail.reconciliation.legs.size + 1)
    detail.reconciliation.legs.forEach { leg ->
        val status =
            if (leg.eligible) {
                leg.status?.label ?: P408ReconciliationStatus.PENDING.label
            } else {
                HIG_DETAIL_RECONCILIATION_INELIGIBLE_TEXT
            }
        rows.add(HigDetailRow(label = leg.leg.accountName, value = status))
    }
    rows.add(
        HigDetailRow(
            label = HIG_DETAIL_RECONCILIATION_ROLLUP_LABEL,
            value = detail.reconciliation.rollup?.label ?: presentationValueText(PresentationValue.NotEligible),
        ),
    )
    return rows
}

/**
 * The 「标签与商家历史」 lines (r1 P2-11): the same user lines the P8 detail renders, one per revision.
 *
 * `null` (an unwired or unreadable history read) means NO block at all — the surface never fabricates an
 * empty history; an EMPTY list is the honest 「从未标注」 and states [HIG_DETAIL_ANNOTATION_EMPTY_TEXT];
 * otherwise every revision keeps its existing line (`cTransactionAnnotationUserLine`), which already folds
 * the technical ids into the collapsed area on the Android profile.
 */
internal fun higAnnotationHistoryLines(
    annotationHistory: List<TransactionAnnotationHistoryEntry>?,
    tagNameOf: ((String) -> String)?,
    profile: UiPresentationProfile,
): List<String> =
    when {
        annotationHistory == null -> emptyList()
        annotationHistory.isEmpty() -> listOf(HIG_DETAIL_ANNOTATION_EMPTY_TEXT)
        else -> annotationHistory.map { entry -> cTransactionAnnotationUserLine(entry, tagNameOf, profile) }
    }

/**
 * The transaction detail, moved onto the component-library pushed-page pattern (D-375): the page has
 * no toolbar, so the back affordance is the content's own [MiuixBackLink] and the title is
 * [HigLargeTitle]. Every fact keeps its existing frozen projection, but the body is now
 * `group header + card + row`, and the bottom actions are the library's own buttons under the cards
 * (the old glass action bar is not used here any more).
 *
 * Every value comes from the existing frozen projections — `transactionDetailHeadlineAmount`,
 * `transactionDetailHeadlineSubLine`, `cBusinessKindText`, `cBusinessTimeText`,
 * `cTransactionDetailTechnicalRows`, `reconciliationLegContentDescription`'s status words and
 * `cTransactionAnnotationUserLine` — so the two design families state the same facts. The two data
 * blocks §10.3 does not enumerate (资金腿对账 and 标签与商家历史) still render between the two named
 * groups, and the collapsed 技术信息 area keeps its identifiers.
 *
 * D-S3-2-7: every AMOUNT on this page goes through [higMaskedAmount] at the render site — the hero and
 * each leg. The reconciliation block states statuses only (the leg amounts are the ones the 逐腿 rows
 * above already state), and the technical area holds identifiers only (no amount), so nothing there
 * needs masking; the same masked text the widgets paint is what their `contentDescription` states, so
 * the semantics tree never carries an unmasked amount.
 *
 * The action set, the gating ([detailCorrectionAffordancesVisible] and the host's null callbacks) and
 * the two action words are unchanged; only the presentation moved. 作废 stays last and is the only
 * error-coloured label (D-375's danger ordering), while 修正 is the one primary button.
 */
@Composable
internal fun HigTransactionDetailScreen(
    detail: TransactionDetailResult,
    onClose: (() -> Unit)?,
    onEditTransaction: ((TransactionDetail) -> Unit)? = null,
    onVoidTransaction: ((TransactionDetail) -> Unit)? = null,
    versionHistory: TransactionVersionHistoryResult? = null,
    annotationHistory: List<TransactionAnnotationHistoryEntry>? = null,
    tagNameOf: ((String) -> String)? = null,
    backLabel: String = HIG_HOME_TITLE,
) {
    val profile = LocalUiPresentationProfile.current
    val masked = LocalAmountMask.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 上一页」加系统手势。
        if (onClose != null) {
            MiuixBackLink(label = backLabel, onClick = onClose)
        }
        HigLargeTitle(title = HIG_DETAIL_TITLE)
        when (detail) {
            is TransactionDetailResult.Success -> {
                val data = detail.detail
                DetailHeroCard(data = data, profile = profile, masked = masked)
                MiuixGroupHeader(HIG_DETAIL_FACTS_HEADER)
                MiuixCardGroup {
                    higDetailFactRows(data, profile).forEachIndexed { index, row ->
                        if (index > 0) MiuixRowDivider()
                        MiuixDetailValueRow(label = row.label, value = row.value)
                    }
                    MiuixRowDivider()
                    MiuixDetailValueRow(
                        label = HIG_DETAIL_CATEGORY_LABEL,
                        value = higDetailCategoryChips(data).joinToString("、") { chip -> chip.label },
                    )
                    data.legs.forEach { leg ->
                        MiuixRowDivider()
                        MiuixDetailValueRow(
                            label = leg.accountName,
                            value = higMaskedAmount(presentationAmountText(leg.amount.minorUnits, leg.amount.currency), masked),
                            emphasized = true,
                        )
                    }
                }
                // r1 P2-11 (§10 preamble: the existing projections are kept, §10.3 only re-groups them).
                MiuixGroupHeader(HIG_DETAIL_RECONCILIATION_HEADER)
                MiuixCardGroup {
                    higReconciliationRows(data).forEachIndexed { index, row ->
                        if (index > 0) MiuixRowDivider()
                        MiuixDetailValueRow(label = row.label, value = row.value)
                    }
                }
                val annotationLines = higAnnotationHistoryLines(annotationHistory, tagNameOf, profile)
                if (annotationLines.isNotEmpty()) {
                    MiuixGroupHeader(HIG_DETAIL_ANNOTATION_HEADER)
                    MiuixCardGroup {
                        annotationLines.forEachIndexed { index, line ->
                            if (index > 0) MiuixRowDivider()
                            MiuixCardText(text = line, color = MiuixTheme.colorScheme.onBackground)
                        }
                    }
                }
                MiuixGroupHeader(HIG_DETAIL_AUDIT_HEADER)
                MiuixCardGroup {
                    higDetailAuditRows(data, versionHistory, profile).forEachIndexed { index, row ->
                        if (index > 0) MiuixRowDivider()
                        MiuixDetailValueRow(label = row.label, value = row.value)
                    }
                    val technicalRows = cTransactionDetailTechnicalRows(data)
                    if (technicalRows.isNotEmpty()) {
                        MiuixRowDivider()
                        MiuixTechnicalDisclosure(rows = technicalRows, toggleKey = data.transactionId)
                    }
                }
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_DETAIL_SIDE_PADDING),
                        verticalArrangement = Arrangement.spacedBy(HIG_DETAIL_ACTION_GAP),
                    ) {
                        if (affordances.edit) {
                            Button(
                                onClick = { onEditTransaction?.invoke(data) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) {
                                Text(HIG_DETAIL_CORRECTION_TEXT)
                            }
                        }
                        if (affordances.void) {
                            // D-375: 危险动作放最后，且只用 error 色文字，不再是整块红底。
                            TextButton(
                                text = HIG_DETAIL_VOID_TEXT,
                                onClick = { onVoidTransaction?.invoke(data) },
                                modifier = Modifier.fillMaxWidth(),
                                colors =
                                    ButtonDefaults.textButtonColors(
                                        color = Color.Transparent,
                                        textColor = MiuixTheme.colorScheme.error,
                                    ),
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
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = HIG_DETAIL_SIDE_PADDING, vertical = 16.dp),
                )
            }
        }
        Spacer(Modifier.height(HIG_DETAIL_BOTTOM_PADDING))
    }
}

/** The hero card: the note-or-kind headline, the masked amount and the frozen sub-line. */
@Composable
private fun DetailHeroCard(
    data: TransactionDetail,
    profile: UiPresentationProfile,
    masked: Boolean,
) {
    val title = data.note?.takeIf { note -> note.isNotBlank() } ?: cBusinessKindText(data.kind, profile)
    val amount = transactionDetailHeadlineAmount(data)
    MiuixCardGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onBackground,
            )
            if (amount != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = higMaskedAmount(amount, masked),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = transactionDetailHeadlineSubLine(data, profile),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * One `label / value` line of a pushed-page card: the label in `body2` summary colour, the value
 * right-aligned in `body2` (or `headline1` for an amount) and free to wrap, so a typed failure copy
 * stays readable instead of being clipped to one line.
 */
@Composable
internal fun MiuixDetailValueRow(
    label: String,
    value: String,
    emphasized: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = if (emphasized) MiuixTheme.textStyles.headline1 else MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackground,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** One full-width note inside a card (annotation revisions, audit lines, bind warnings). */
@Composable
internal fun MiuixCardText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/**
 * The collapsed 技术信息 row of a card: the same header word, toggle words and spoken sentence the
 * shared [com.unifiedledger.ui.TechnicalInfoSection] states, drawn with the page's own text styles.
 * [cTechnicalInfoDisclosure] remains the one source of the values; collapsing never deletes an id.
 */
@Composable
internal fun MiuixTechnicalDisclosure(
    rows: List<TechnicalInfoRow>,
    toggleKey: Any,
) {
    if (rows.isEmpty()) return
    var expanded by remember(toggleKey) { mutableStateOf(false) }
    val disclosure = cTechnicalInfoDisclosure(rows, expanded)
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    // D-369 C: the shared disclosure keeps its 48dp minimum touch height.
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = disclosure.toggleLabel) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = disclosure.spokenText() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = disclosure.header,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) HIG_TECHNICAL_COLLAPSE_GLYPH else HIG_TECHNICAL_EXPAND_GLYPH,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (expanded) {
            Text(
                text = disclosure.visibleText(),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {}
                        .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** §9.21's two collapse glyphs (the P8 technical toggle's own arrows). */
private const val HIG_TECHNICAL_EXPAND_GLYPH: String = "▸"

/** §9.21's collapse glyph (the P8 technical toggle's own arrow). */
private const val HIG_TECHNICAL_COLLAPSE_GLYPH: String = "▾"
