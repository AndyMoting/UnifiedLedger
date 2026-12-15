package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.PresentationCategory
import com.unifiedledger.application.PresentationTimeRole
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.HomeRowAndroidPresentation
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.homeBadgeText
import com.unifiedledger.ui.homeBadgeTintSlot
import com.unifiedledger.ui.theme.LocalUiTokens

/** §9.7 流水行容器：padding `12 16`，图标 34×34 圆角 10（20dp 图标），分隔线左缩进 58. */
private val HIG_ENTRY_ROW_VERTICAL_PADDING = 12.dp
private val HIG_ENTRY_ROW_HORIZONTAL_PADDING = 16.dp
private val HIG_ENTRY_ICON_BOX = 34.dp
private val HIG_ENTRY_ICON_RADIUS = 10.dp
private val HIG_ENTRY_ICON = 20.dp
private val HIG_ENTRY_DIVIDER_INSET = 58.dp

/** §9.7 主区与金额列之间的 12dp；多腿逐腿行间 2dp. */
private val HIG_ENTRY_GAP = 12.dp
private val HIG_ENTRY_LEG_GAP = 2.dp

/** §9.7 图标底 `slot 16%` 与 §9.8 `slot 16%` 的同一个混色比例. */
internal const val HIG_ENTRY_SLOT_FILL_ALPHA: Float = 0.16f

/** §9.8 chip 高 20、圆角 10、padding `0 8`、点 6、gap 5、行内 gap 6、上间距 6. */
internal val HIG_ENTRY_CHIP_HEIGHT = 20.dp
internal val HIG_ENTRY_CHIP_RADIUS = 10.dp
internal val HIG_ENTRY_CHIP_HORIZONTAL_PADDING = 8.dp
internal val HIG_ENTRY_CHIP_DOT = 6.dp
internal val HIG_ENTRY_CHIP_DOT_GAP = 5.dp
internal val HIG_ENTRY_CHIP_GAP = 6.dp
internal val HIG_ENTRY_CHIP_TOP_GAP = 6.dp

/** §9.8 chip 字号 `12/16/500`：`caption1` 的 12/16 加 500 字重. */
internal val HIG_ENTRY_CHIP_WEIGHT: FontWeight = FontWeight.Medium

/** The existing row click label (`LedgerEntryFlowRowAndroid` 的「查看交易详情」). */
internal const val HIG_ENTRY_OPEN_DETAIL_LABEL: String = "查看交易详情"

/** The projection's missing-value word for a leg without a category mapping (`PresentationValue.Unclassified`). */
internal const val HIG_ENTRY_UNCLASSIFIED_LABEL: String = "未分类"

/**
 * The four §9.7 row variants. [EXPENSE] and [INCOME] paint the neutral/income ink over the row's own
 * category slot tile; [TRANSFER] is the neutral face with no chips; [REFUND] is the 退款到账 face.
 */
internal enum class HigEntryRowVariant {
    EXPENSE,
    INCOME,
    TRANSFER,
    REFUND,
}

/**
 * The variant of one row, from the transaction kind alone.
 *
 * `REFUND_RECEIPT` is its own face and `ACCOUNT_TRANSFER` the neutral transfer face. Every kind outside
 * that set keeps the neutral face rather than inventing a fifth variant: those rows are read-only, their
 * amount legs stay exact, and the neutral ink is the one §4.2 choice that claims no direction.
 */
internal fun higEntryRowVariant(kind: TransactionKind): HigEntryRowVariant =
    when (kind) {
        TransactionKind.EXPENSE -> HigEntryRowVariant.EXPENSE
        TransactionKind.INCOME -> HigEntryRowVariant.INCOME
        TransactionKind.REFUND_RECEIPT -> HigEntryRowVariant.REFUND
        else -> HigEntryRowVariant.TRANSFER
    }

/** Whether the variant's row paints category chips at all (§9.7 转账 无 chip). */
internal fun higEntryRowShowsChips(variant: HigEntryRowVariant): Boolean = variant != HigEntryRowVariant.TRANSFER

/**
 * One §9.8 chip. [slot] is a 0-based index into `UiTokens.categorySlots`, or `null` for the
 * missing-value chips (「其余 N 个」 and 「未分类」) that never claim a colour.
 */
internal data class HigEntryChip(
    val label: String,
    val slot: Int?,
)

/**
 * The chips of one row: the projection's badges in posting order (already capped at three, with the
 * remaining count stated rather than dropped), then the 「其余 N 个」 overflow chip and the 未分类
 * missing-value chip — both colourless. Pure, so the cap and the two missing-value chips are asserted
 * without a composition.
 */
internal fun higEntryChips(
    badges: List<PresentationCategory>,
    remainingBadgesText: String?,
    hasUnclassified: Boolean,
    slotCount: Int = 8,
): List<HigEntryChip> {
    val chips = ArrayList<HigEntryChip>(badges.size + 2)
    badges.forEach { badge ->
        chips.add(HigEntryChip(label = homeBadgeText(badge), slot = homeBadgeTintSlot(badge.categoryId, slotCount)))
    }
    remainingBadgesText?.let { remaining -> chips.add(HigEntryChip(label = remaining, slot = null)) }
    if (hasUnclassified) chips.add(HigEntryChip(label = HIG_ENTRY_UNCLASSIFIED_LABEL, slot = null))
    return chips
}

/**
 * The row's one TalkBack sentence: the same strings the row paints, in reading order — the title, every
 * chip, both business times and each exact amount line (already masked at the render site), or the
 * projection's honest absence copy.
 *
 * It follows `homeRowAndroidContentDescription`'s FIELD ORDER but not its amount-line content: the P8
 * sentence prefixes each amount with the leg's account name (`P503OverviewScreen.kt` builds
 * `"${line.accountName} ${line.amount.text}"`), while the HIG row's amount column is the exact amount
 * alone (§9.7 「金额列」). The account name therefore leaves the HIG row's visible column AND its sentence;
 * it stays reachable on the detail page's per-leg rows. Folding it back into this row is a visual +
 * accessibility tradeoff, registered for S4 (writer openIssue 13) — this KDoc states the difference rather
 * than claiming the two rows announce identical facts.
 */
internal fun higEntryRowDescription(
    title: String,
    chipLabels: List<String>,
    statisticsText: String,
    occurredText: String,
    amountTexts: List<String>,
    amountAbsenceText: String?,
): String {
    val parts = ArrayList<String>(chipLabels.size + 5)
    parts.add(title)
    parts.addAll(chipLabels)
    parts.addAll(higEntryRowTimeLines(occurredText = occurredText, statisticsText = statisticsText))
    if (amountTexts.isEmpty()) {
        amountAbsenceText?.let(parts::add)
    } else {
        parts.addAll(amountTexts)
    }
    return parts.joinToString("；")
}

/**
 * B4: the display form of one fixed-width wall-clock time (`yyyy-MM-dd HH:mm`), replacing the
 * ISO `T` with a space. Deliberately local to the HIG row — the global
 * `presentationWallClockText()` stays untouched for detail, export and their tests.
 */
internal fun higEntryRowDisplayTime(raw: String): String {
    val trimmed = raw.trim()
    val separator = trimmed.indexOf('T')
    if (separator < 0) return trimmed
    val date = trimmed.substring(0, separator)
    val time = trimmed.substring(separator + 1).take(5)
    return "$date $time"
}

/**
 * B4: the row's business-time lines, shared by the visible texts and the TalkBack sentence.
 * When occurred and statistics agree, one line `yyyy-MM-dd HH:mm` is enough; when they differ,
 * two prefixed lines state both roles.
 */
internal fun higEntryRowTimeLines(
    occurredText: String,
    statisticsText: String,
): List<String> {
    val occurred = higEntryRowDisplayTime(occurredText)
    val statistics = higEntryRowDisplayTime(statisticsText)
    return if (occurred == statistics) {
        listOf(occurred)
    } else {
        listOf(
            "${PresentationTimeRole.OCCURRED.label} $occurred",
            "${PresentationTimeRole.STATISTICS.label} $statistics",
        )
    }
}

/** §9.8 chip 字号 `12/16/500`. */
internal fun higEntryChipTextStyle(base: TextStyle): TextStyle = base.copy(fontWeight = HIG_ENTRY_CHIP_WEIGHT)

/** §9.7 金额列：`body` + 等宽数字. */
internal fun higAmountColumnStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = "tnum")

/**
 * The §9.8 display chips of one row (and of the detail page's 分类 cell). Chips are DISPLAY only: no
 * click lives on them — the row's own click opens the transaction — so a chip can never become a dead
 * target. The dot and the fill are the category's stable §4.3 slot while the text stays `label`, so
 * colour is never the only carrier of the category fact; the missing-value chips paint `fill3` + `label2`.
 */
@Composable
internal fun HigEntryChipRow(
    chips: List<HigEntryChip>,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    val tokens = LocalUiTokens.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(HIG_ENTRY_CHIP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            val slotColor = chip.slot?.let { slot -> tokens.categorySlots.getOrNull(slot) }
            val shape = RoundedCornerShape(HIG_ENTRY_CHIP_RADIUS)
            Row(
                modifier =
                    Modifier
                        .height(HIG_ENTRY_CHIP_HEIGHT)
                        .clip(shape)
                        .background(
                            if (slotColor != null) slotColor.copy(alpha = HIG_ENTRY_SLOT_FILL_ALPHA) else tokens.fill3,
                            shape,
                        ).padding(horizontal = HIG_ENTRY_CHIP_HORIZONTAL_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HIG_ENTRY_CHIP_DOT_GAP),
            ) {
                if (slotColor != null) {
                    Box(
                        modifier =
                            Modifier
                                .size(HIG_ENTRY_CHIP_DOT)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(slotColor),
                    )
                }
                Text(
                    text = chip.label,
                    style = higEntryChipTextStyle(tokens.type.caption1),
                    color = if (slotColor != null) tokens.label else tokens.label2,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The §9.7 home flow row.
 *
 * Structure: a 34×34 radius-10 tile (the row's category slot at 16% with its slot-coloured glyph, or the
 * neutral `fill3`/`label2` face for the transfer and the no-category rows), the main column (title in
 * `body` with the variant's ink, both business times as `footnote label2` lines, then at most three chips
 * plus the overflow chips), and the right-aligned amount column — one exact `body` tabular line per real
 * leg, never a folded net and never a combined currency. The click is the existing read-only open: it
 * samples the list position first and then asks the host to open the detail, exactly as the P8 row does,
 * and the whole row announces as ONE node built by [higEntryRowDescription] from the same masked strings
 * it paints (D-S3-2-7).
 */
@Composable
internal fun HigEntryRow(
    row: LedgerEntryRow,
    presentation: HomeRowAndroidPresentation,
    onSelectTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    interactionsEnabled: Boolean = true,
    onSampleScroll: (() -> ListScrollPosition?)? = null,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val variant = higEntryRowVariant(row.kind)
    val chips =
        if (higEntryRowShowsChips(variant)) {
            higEntryChips(presentation.categoryBadges, presentation.remainingBadgesText, presentation.hasUnclassified)
        } else {
            emptyList()
        }
    val amountTexts = presentation.amountLines.map { line -> higMaskedAmount(line.amount.text, masked) }
    val absenceText = presentation.amountAbsenceText?.let { absence -> higMaskedAmount(absence, masked) }
    val description =
        higEntryRowDescription(
            title = presentation.title,
            chipLabels = chips.map { chip -> chip.label },
            statisticsText = presentation.statisticsText,
            occurredText = presentation.occurredText,
            amountTexts = amountTexts,
            amountAbsenceText = absenceText,
        )
    val slotColor = chips.firstOrNull()?.slot?.let { slot -> tokens.categorySlots.getOrNull(slot) }
    val ink =
        when (variant) {
            HigEntryRowVariant.EXPENSE -> tokens.label
            HigEntryRowVariant.INCOME,
            HigEntryRowVariant.REFUND,
            -> tokens.positiveInk
            HigEntryRowVariant.TRANSFER -> tokens.label2
        }
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = interactionsEnabled, onClickLabel = HIG_ENTRY_OPEN_DETAIL_LABEL) {
                        onSampleScroll?.invoke()
                        onSelectTransaction(row.transactionId)
                    }.semantics(mergeDescendants = true) { contentDescription = description }
                    .padding(horizontal = HIG_ENTRY_ROW_HORIZONTAL_PADDING, vertical = HIG_ENTRY_ROW_VERTICAL_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EntryIconTile(variant = variant, slotColor = slotColor)
            Spacer(Modifier.size(HIG_ENTRY_GAP))
            Column(Modifier.weight(1f)) {
                Text(text = presentation.title, style = tokens.type.body, color = ink, maxLines = 2)
                higEntryRowTimeLines(
                    occurredText = presentation.occurredText,
                    statisticsText = presentation.statisticsText,
                ).forEach { line ->
                    Text(
                        text = line,
                        style = tokens.type.footnote,
                        color = tokens.label2,
                        maxLines = 1,
                    )
                }
                if (chips.isNotEmpty()) {
                    Spacer(Modifier.height(HIG_ENTRY_CHIP_TOP_GAP))
                    HigEntryChipRow(chips = chips)
                }
            }
            Spacer(Modifier.size(HIG_ENTRY_GAP))
            Column(horizontalAlignment = Alignment.End) {
                if (amountTexts.isEmpty()) {
                    absenceText?.let { absence ->
                        Text(text = absence, style = tokens.type.footnote, color = tokens.label2, maxLines = 1)
                    }
                } else {
                    amountTexts.forEachIndexed { index, text ->
                        if (index > 0) Spacer(Modifier.height(HIG_ENTRY_LEG_GAP))
                        Text(text = text, style = higAmountColumnStyle(tokens.type.body), color = ink, maxLines = 1)
                    }
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = HIG_ENTRY_DIVIDER_INSET),
            thickness = 1.dp,
            color = tokens.separator,
        )
    }
}

/** §9.7 图标：34×34 圆角 10，`slot 16%` 底 + `slot` 图标；转账与无分类行用 `fill3`/`label2`. */
@Composable
private fun EntryIconTile(
    variant: HigEntryRowVariant,
    slotColor: Color?,
) {
    val tokens = LocalUiTokens.current
    val carriesSlot = variant != HigEntryRowVariant.TRANSFER && slotColor != null
    Box(
        modifier =
            Modifier
                .size(HIG_ENTRY_ICON_BOX)
                .clip(RoundedCornerShape(HIG_ENTRY_ICON_RADIUS))
                .background(if (carriesSlot && slotColor != null) slotColor.copy(alpha = HIG_ENTRY_SLOT_FILL_ALPHA) else tokens.fill3),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = higEntryRowIcon(variant),
            contentDescription = null,
            tint = if (carriesSlot && slotColor != null) slotColor else tokens.label2,
            modifier = Modifier.size(HIG_ENTRY_ICON),
        )
    }
}

/** The §9.7 glyph of one variant (退款 `receipt` / 转账 `transfer`；其余两种用中性标记). */
internal fun higEntryRowIcon(variant: HigEntryRowVariant): ImageVector =
    when (variant) {
        HigEntryRowVariant.TRANSFER -> HigIcons.transfer
        HigEntryRowVariant.REFUND -> HigIcons.receipt
        HigEntryRowVariant.EXPENSE,
        HigEntryRowVariant.INCOME,
        -> HigIcons.tag
    }
