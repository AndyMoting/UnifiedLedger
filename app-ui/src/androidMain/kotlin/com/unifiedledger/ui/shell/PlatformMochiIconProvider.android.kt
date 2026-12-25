package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucide
import ui.feice.mochi.theme.MochiIconProvider

internal actual val platformMochiIconProvider: MochiIconProvider =
    object : MochiIconProvider {
        @Composable
        override fun resolve(
            key: String,
            filled: Boolean,
        ): ImageVector? {
            val context = LocalContext.current
            val style = if (filled) MochiIconStyle.Filled else MochiIconStyle.Outline
            return remember(context, key, style) { MochiLucide.vector(context, key, style) }
        }
    }
