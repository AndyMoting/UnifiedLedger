package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiTokens

/** §9.21 横幅的四类：success `positiveInk` / info `tintInk` / warn `warningInk` / error `negativeInk`. */
enum class HigBannerKind {
    Info,
    Warn,
    Error,
    Success,
}

/** §9.21 的 `role=alert|status`：error/warn 抢注意力，info/success 不抢. */
enum class HigBannerAnnouncement {
    Alert,
    Status,
}

/** §9.21 横幅：`padding 12 14`、圆角 12、左侧 3dp 色条、图标 20、文字 `footnote label`. */
private val HIG_BANNER_RADIUS = 12.dp
private val HIG_BANNER_HORIZONTAL_PADDING = 14.dp
private val HIG_BANNER_VERTICAL_PADDING = 12.dp
private val HIG_BANNER_STRIP_WIDTH = 3.dp
private val HIG_BANNER_ICON = 20.dp
private val HIG_BANNER_ICON_GAP = 8.dp
private val HIG_BANNER_MIN_HEIGHT = 44.dp

/** §9.21 底色 9% 混 `grouped2`；加粗前缀 600. */
internal const val HIG_BANNER_FILL_ALPHA: Float = 0.09f
private val HIG_BANNER_PREFIX_WEIGHT = FontWeight.SemiBold

/**
 * The §9.21 banner: one of four kinds, the spec's 3dp colour strip on the left, a 9% tint of the
 * kind's own ink over [UiTokens.grouped2], the 20dp kind icon and the `footnote` copy. A
 * [boldPrefix] is painted at 600 weight in front of the sentence (the spec's 加粗前缀 column), so a
 * banner reads as 「种类：正文」 without a second string being maintained.
 *
 * The banner carries the spec's `role` through Compose's live-region equivalent: [HigBannerAnnouncement.Alert]
 * (error/warn) is [LiveRegionMode.Assertive], [HigBannerAnnouncement.Status] (info/success) is
 * [LiveRegionMode.Polite]. The visible text and the announcement are the same strings
 * ([higBannerContentDescription]), so TalkBack never reads something the screen does not paint
 * (§13 朗读). Every colour and size is read from [LocalUiTokens] or this file's §9.21 constants
 * (D-S4-1-1).
 */
@Composable
fun HigBanner(
    kind: HigBannerKind,
    text: String,
    modifier: Modifier = Modifier,
    boldPrefix: String? = null,
    showIcon: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    val ink = higBannerInk(tokens, kind)
    val shape = RoundedCornerShape(HIG_BANNER_RADIUS)
    val announcement = higBannerAnnouncement(kind)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HIG_BANNER_MIN_HEIGHT)
                .clip(shape)
                .background(higBannerFill(tokens, kind))
                .drawBehind {
                    drawRect(
                        color = ink,
                        size = Size(HIG_BANNER_STRIP_WIDTH.toPx(), size.height),
                    )
                }.semantics(mergeDescendants = true) {
                    liveRegion =
                        if (announcement == HigBannerAnnouncement.Alert) {
                            LiveRegionMode.Assertive
                        } else {
                            LiveRegionMode.Polite
                        }
                    contentDescription = higBannerContentDescription(boldPrefix, text)
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .padding(
                        start = HIG_BANNER_STRIP_WIDTH + HIG_BANNER_HORIZONTAL_PADDING,
                        end = HIG_BANNER_HORIZONTAL_PADDING,
                        top = HIG_BANNER_VERTICAL_PADDING,
                        bottom = HIG_BANNER_VERTICAL_PADDING,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIcon) {
                Icon(
                    imageVector = higBannerIcon(kind),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(HIG_BANNER_ICON),
                )
                Spacer(Modifier.width(HIG_BANNER_ICON_GAP))
            }
            Text(
                // CI red #1: ONE branch type. `Text(text = …)` is overload-sensitive (`String` vs
                // `AnnotatedString` have no common supported parent), so the sentence is built as an
                // `AnnotatedString` in BOTH cases: no prefix appends the plain text unchanged.
                text =
                    buildAnnotatedString {
                        val prefix = boldPrefix
                        if (prefix != null) {
                            withStyle(SpanStyle(fontWeight = HIG_BANNER_PREFIX_WEIGHT)) { append(prefix) }
                        }
                        append(text)
                    },
                style = tokens.type.footnote,
                color = tokens.label,
            )
        }
    }
}

/** §9.21 四类的色条/图标色：success `positiveInk`、info `tintInk`、warn `warningInk`、error `negativeInk`. */
internal fun higBannerInk(
    tokens: UiTokens,
    kind: HigBannerKind,
): Color =
    when (kind) {
        HigBannerKind.Info -> tokens.tintInk
        HigBannerKind.Warn -> tokens.warningInk
        HigBannerKind.Error -> tokens.negativeInk
        HigBannerKind.Success -> tokens.positiveInk
    }

/** §9.21 底色：四类色以 9% 混进 `grouped2`. */
internal fun higBannerFill(
    tokens: UiTokens,
    kind: HigBannerKind,
): Color = lerp(tokens.grouped2, higBannerInk(tokens, kind), HIG_BANNER_FILL_ALPHA)

/** §9.21 的 `role=alert|status` 投影：error/warn 为 alert，info/success 为 status. */
internal fun higBannerAnnouncement(kind: HigBannerKind): HigBannerAnnouncement =
    when (kind) {
        HigBannerKind.Warn, HigBannerKind.Error -> HigBannerAnnouncement.Alert
        HigBannerKind.Info, HigBannerKind.Success -> HigBannerAnnouncement.Status
    }

/** §9.21 的图标槽：四类各自的既有 HIG 图标（info / warn / x / check）. */
internal fun higBannerIcon(kind: HigBannerKind): ImageVector =
    when (kind) {
        HigBannerKind.Info -> HigIcons.info
        HigBannerKind.Warn -> HigIcons.warn
        HigBannerKind.Error -> HigIcons.x
        HigBannerKind.Success -> HigIcons.check
    }

/** The one announcement string of a banner: the bold prefix and the sentence joined in reading order. */
internal fun higBannerContentDescription(
    boldPrefix: String?,
    text: String,
): String = listOfNotNull(boldPrefix, text).filter { it.isNotBlank() }.joinToString("")
