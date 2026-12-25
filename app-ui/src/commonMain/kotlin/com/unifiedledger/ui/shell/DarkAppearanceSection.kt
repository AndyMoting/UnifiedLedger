package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val DARK_APPEARANCE_SECTION_TITLE: String = "外观"
internal const val DARK_APPEARANCE_FOLLOW_SYSTEM: String = "跟随系统"
internal const val DARK_APPEARANCE_LIGHT: String = "浅色"
internal const val DARK_APPEARANCE_DARK: String = "深色"

/** The three appearance choices in the spec's frozen order (FollowSystem first). */
internal val DARK_APPEARANCE_MODES: List<AppearanceMode> =
    listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark)

internal val DARK_APPEARANCE_LABELS: List<String> =
    listOf(DARK_APPEARANCE_FOLLOW_SYSTEM, DARK_APPEARANCE_LIGHT, DARK_APPEARANCE_DARK)

internal fun darkAppearanceLabel(mode: AppearanceMode): String =
    when (mode) {
        AppearanceMode.FollowSystem -> DARK_APPEARANCE_FOLLOW_SYSTEM
        AppearanceMode.Light -> DARK_APPEARANCE_LIGHT
        AppearanceMode.Dark -> DARK_APPEARANCE_DARK
    }

internal fun darkAppearanceModeIndex(mode: AppearanceMode): Int = DARK_APPEARANCE_MODES.indexOf(mode).coerceAtLeast(0)

/** The one write the segmented card performs against the appearance port. */
internal fun applyDarkAppearanceSelection(
    preferences: AppearancePreferences,
    mode: AppearanceMode,
) {
    preferences.setAppearance(mode)
}

/**
 * The dark-shell appearance card: a three-way segmented choice backed by
 * [LocalAppearancePreferences]. The port owns the truth (a snapshot read triggers recomposition);
 * the card never keeps a second copy of the selected mode, and clicking writes through the port.
 */
@Composable
internal fun DarkAppearanceSection(
    modifier: Modifier = Modifier,
    preferences: AppearancePreferences = LocalAppearancePreferences.current,
) {
    val colors = DarkLedgerTheme.colors
    val selectedMode = preferences.appearance()
    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.surface)
                .border(1.dp, colors.line2, cardShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = DARK_APPEARANCE_SECTION_TITLE,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DARK_APPEARANCE_MODES.forEach { mode ->
                val label = darkAppearanceLabel(mode)
                val isSelected = mode == selectedMode
                val shape = RoundedCornerShape(12.dp)
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(shape)
                            .background(if (isSelected) colors.accentSoft else colors.surface2)
                            .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                            .semantics { selected = isSelected }
                            .clickable(
                                role = Role.Tab,
                                onClickLabel = "选择$label",
                            ) {
                                applyDarkAppearanceSelection(preferences, mode)
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) colors.accentText else colors.ink2,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
