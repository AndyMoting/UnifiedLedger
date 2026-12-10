package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens

/** §9.11 搜索框：高 36、圆角 10、padding `0 12`、gap 8、左 `search` 18. */
private val HIG_SEARCH_FIELD_HEIGHT = 36.dp
private val HIG_SEARCH_FIELD_RADIUS = 10.dp
private val HIG_SEARCH_FIELD_SIDE_PADDING = 12.dp
private val HIG_SEARCH_ICON = 18.dp

/** §6.1/§13: the field is 36 tall but its row keeps the 48dp Android touch minimum. */
private val HIG_SEARCH_FIELD_MIN_TOUCH = 48.dp

/** The existing home-search placeholder (`P8SearchCapsule` 的同一句) — no second phrasing. */
internal const val HIG_SEARCH_FIELD_PLACEHOLDER: String = "搜索账目、金额、备注"

/** The existing capsule announcement (`P8SearchCapsule` 的同一句), reused so TalkBack hears one wording. */
internal const val HIG_SEARCH_FIELD_DESCRIPTION: String = "搜索账目"

/**
 * The §9.11 search field of the home screen.
 *
 * On the home tab the field is a DISCLOSURE, not an input: the live keyword pipeline (draft text,
 * submit, live filtering) belongs to the independent search surface the host opens, which is exactly
 * today's key-in path (`onOpenSearch`). The component therefore paints the field's shape — 36 tall,
 * radius 10, `fill3` bottom, the 18dp `search` glyph and the `callout` `label2` placeholder — over one
 * live row of at least the 48dp touch minimum, so the one click target opens that surface and no
 * half-wired text state exists here.
 */
@Composable
fun HigSearchField(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = HIG_SEARCH_FIELD_PLACEHOLDER,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_SEARCH_FIELD_RADIUS)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HIG_SEARCH_FIELD_MIN_TOUCH)
                .clickable(onClickLabel = HIG_SEARCH_FIELD_DESCRIPTION, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = HIG_SEARCH_FIELD_DESCRIPTION },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(HIG_SEARCH_FIELD_HEIGHT)
                    .clip(shape)
                    .background(tokens.fill3, shape)
                    .padding(horizontal = HIG_SEARCH_FIELD_SIDE_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8),
        ) {
            Icon(
                imageVector = HigIcons.search,
                contentDescription = null,
                tint = tokens.label2,
                modifier = Modifier.size(HIG_SEARCH_ICON),
            )
            Text(text = placeholder, style = tokens.type.callout, color = tokens.label2, maxLines = 1)
        }
    }
}
