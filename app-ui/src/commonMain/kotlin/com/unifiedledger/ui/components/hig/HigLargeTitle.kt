package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.1 页面边距 16；大标题区的上间距取组内 8（§6.3 大标题区未给逐项内距）. */
private val HIG_LARGE_TITLE_SIDE_PADDING = 16.dp
private val HIG_LARGE_TITLE_TOP_PADDING = 8.dp

/** §6.1 Android 最小触高 48：副标题可点时用它补命中区，不可点时不占位. */
private val HIG_LARGE_TITLE_MIN_TOUCH = 48.dp

/**
 * D-S3-2-9: the subtitle line's announcement when it opens the ledger surface. The sentence is the
 * frozen P8 ledger-chip wording (`P503TabShell.kt` 的「当前账本 …，点按切换」), so the HIG entry states
 * the same fact with the same words instead of inventing a second phrasing.
 */
internal fun higLedgerPickerDescription(subtitle: String): String = "当前账本 $subtitle，点按切换"

/**
 * D-S3-2-9's one gate: the subtitle is a live region ONLY when the host wired a destination. Pure, so the
 * "no callback → no clickable region, no dead arrow" half of the decision is asserted without a
 * composition (r1 P2-13). The null case must never produce a 48dp target or a role.
 */
internal fun higLedgerSubtitleEntryEnabled(onSubtitleClick: (() -> Unit)?): Boolean = onSubtitleClick != null

/**
 * The §10.1 leading block of a HIG tab screen: the page's large title over its subtitle
 * (`{账本名} · {期间}` on the home tab).
 *
 * The title takes the `largeTitle` role and the subtitle the `footnote` role from the token layer, so
 * both follow the system font scale without a literal size here. [onSubtitleClick] is the D-S3-2-9
 * entry: only a non-null callback paints a live region — a row that can open the ledger surface
 * takes the 48dp minimum touch height and publishes the `Button` role plus
 * [higLedgerPickerDescription] as one sentence, while a null callback stays a plain two-line block
 * with no dead target and no chevron.
 */
@Composable
fun HigLargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onSubtitleClick: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val description = subtitle?.let(::higLedgerPickerDescription)
    val entryEnabled = higLedgerSubtitleEntryEnabled(onSubtitleClick) && description != null
    Column(
        modifier
            .padding(start = HIG_LARGE_TITLE_SIDE_PADDING, end = HIG_LARGE_TITLE_SIDE_PADDING, top = HIG_LARGE_TITLE_TOP_PADDING),
    ) {
        Text(text = title, style = tokens.type.largeTitle, color = tokens.label)
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier =
                    if (entryEnabled && onSubtitleClick != null && description != null) {
                        Modifier
                            .heightIn(min = HIG_LARGE_TITLE_MIN_TOUCH)
                            .clickable(onClickLabel = description, role = Role.Button, onClick = onSubtitleClick)
                            .semantics(mergeDescendants = true) { contentDescription = description }
                    } else {
                        Modifier.padding(top = tokens.spacing.s4)
                    },
            )
        }
    }
}
