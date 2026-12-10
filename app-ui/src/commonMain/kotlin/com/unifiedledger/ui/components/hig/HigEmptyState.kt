package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens

/** §9.22 空态：padding `36 24`、图标 56 圆角 28、标题 `headline`、正文 `subhead label2`、动作上 16. */
private val HIG_EMPTY_STATE_HORIZONTAL_PADDING = 24.dp
private val HIG_EMPTY_STATE_VERTICAL_PADDING = 36.dp
private val HIG_EMPTY_STATE_ICON = 56.dp
private val HIG_EMPTY_STATE_ICON_GLYPH = 24.dp
private val HIG_EMPTY_STATE_ACTION_GAP = 16.dp
private val HIG_EMPTY_STATE_TITLE_GAP = 8.dp

/**
 * The §9.22 empty state: a 56dp `fill3` disc with the `label2` glyph, the `headline` title, the
 * `subhead label2` body and — when the caller supplies BOTH a label and a callback — one medium
 * action key 16dp below the copy. The action's variant is the caller's honest choice (the §9.22
 * reading failure uses [HigButtonVariant.Gray], every other empty state the tinted primary), and an
 * unwired action renders NO key rather than a dead one (the no-dead-affordance convention).
 *
 * The whole block is one announcement ([higEmptyStateDescription]): the title and the body are the
 * same strings the screen paints, so TalkBack reads the empty state as one sentence (§13 朗读).
 * Every colour, size and radius comes from [LocalUiTokens] (D-S4-1-1).
 */
@Composable
fun HigEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = HigIcons.inbox,
    actionLabel: String? = null,
    actionVariant: HigButtonVariant = HigButtonVariant.Tinted,
    onAction: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val resolvedActionLabel = actionLabel?.takeIf { higEmptyStateHasAction(it) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    horizontal = HIG_EMPTY_STATE_HORIZONTAL_PADDING,
                    vertical = HIG_EMPTY_STATE_VERTICAL_PADDING,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // r1 N-9: the announcement covers the copy only. The action key keeps its own clickable node,
        // so TalkBack never swallows the button into one big merged description.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = higEmptyStateDescription(title, body) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(HIG_EMPTY_STATE_ICON)
                        .clip(CircleShape)
                        .background(tokens.fill3),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tokens.label2,
                    modifier = Modifier.size(HIG_EMPTY_STATE_ICON_GLYPH),
                )
            }
            Spacer(Modifier.height(tokens.spacing.s16))
            Text(text = title, style = tokens.type.headline, color = tokens.label, textAlign = TextAlign.Center)
            Spacer(Modifier.height(HIG_EMPTY_STATE_TITLE_GAP))
            Text(text = body, style = tokens.type.subhead, color = tokens.label2, textAlign = TextAlign.Center)
        }
        if (onAction != null && resolvedActionLabel != null) {
            Spacer(Modifier.height(HIG_EMPTY_STATE_ACTION_GAP))
            HigButton(
                text = resolvedActionLabel,
                onClick = onAction,
                variant = actionVariant,
                size = HigButtonSize.Medium,
            )
        }
    }
}

/**
 * The one announcement of an empty state: the title and the body joined in reading order, blank
 * segments dropped. Pure, so the §13 same-source rule is asserted without a composition.
 */
internal fun higEmptyStateDescription(
    title: String,
    body: String,
): String = listOf(title, body).filter { it.isNotBlank() }.joinToString("，")

/**
 * The §9.22 action projection: a label that is present and non-blank is what makes the key
 * renderable. The caller still has to wire the callback; the pair is what the composition checks,
 * so the no-dead-affordance rule is asserted without a composition.
 */
internal fun higEmptyStateHasAction(actionLabel: String?): Boolean = !actionLabel.isNullOrBlank()
