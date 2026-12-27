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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val KEY_ROW_SPACING = 6.dp
private val KEY_HEIGHT = 42.dp

@Composable
internal fun DarkEntryKeypad(
    onKey: (DarkExpressionKey) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    submitting: Boolean,
    submitEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val rows =
        listOf(
            listOf(DarkExpressionKey.SEVEN, DarkExpressionKey.EIGHT, DarkExpressionKey.NINE, DarkExpressionKey.DELETE),
            listOf(DarkExpressionKey.FOUR, DarkExpressionKey.FIVE, DarkExpressionKey.SIX, DarkExpressionKey.PLUS),
            listOf(DarkExpressionKey.ONE, DarkExpressionKey.TWO, DarkExpressionKey.THREE, DarkExpressionKey.MINUS),
            listOf(DarkExpressionKey.DECIMAL, DarkExpressionKey.ZERO, DarkExpressionKey.MULTIPLY, DarkExpressionKey.DIVIDE),
        )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
            ) {
                row.forEach { key ->
                    DarkKeyButton(
                        key = key,
                        onClick = { onKey(key) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
        ) {
            DarkKeyButton(
                key = DarkExpressionKey.LEFT_PAREN,
                onClick = { onKey(DarkExpressionKey.LEFT_PAREN) },
                modifier = Modifier.weight(1f),
            )
            DarkKeyButton(
                key = DarkExpressionKey.RIGHT_PAREN,
                onClick = { onKey(DarkExpressionKey.RIGHT_PAREN) },
                modifier = Modifier.weight(1f),
            )
            DarkKeyButton(
                key = DarkExpressionKey.CLEAR,
                onClick = onClear,
                modifier = Modifier.weight(1f),
            )
            DarkSubmitButton(
                submitting = submitting,
                enabled = submitEnabled,
                onClick = onSubmit,
                modifier = Modifier.weight(3f),
            )
        }
    }
}

@Composable
private fun DarkKeyButton(
    key: DarkExpressionKey,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val isMuted = key == DarkExpressionKey.DELETE || key == DarkExpressionKey.CLEAR
    val background = if (isMuted) colors.surface else colors.surface2
    val textColor =
        when {
            key.isOperator || key.isParen -> colors.accentText
            isMuted -> colors.muted
            else -> colors.ink
        }
    Box(
        modifier =
            modifier
                .height(KEY_HEIGHT)
                .clip(shape)
                .background(background)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = key.label,
            color = textColor,
            fontSize = if (isMuted) 14.sp else 17.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkSubmitButton(
    submitting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val active = enabled && !submitting
    Box(
        modifier =
            modifier
                .height(KEY_HEIGHT)
                .clip(shape)
                .background(if (active) colors.accent else colors.surface3)
                .border(1.dp, if (active) colors.accent else colors.line2, shape)
                .clickable(enabled = active, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (submitting) "记账中…" else "记下这笔",
            color = if (active) colors.accentOn else colors.muted,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
