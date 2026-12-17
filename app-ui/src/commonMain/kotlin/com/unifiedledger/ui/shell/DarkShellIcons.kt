package com.unifiedledger.ui.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object DarkShellIcons {
    val Ledger: ImageVector by lazy {
        shellVectorIcon(
            name = "DarkShell.Ledger",
            pathData = "M5 4.5h11a2 2 0 0 1 2 2v13a1 1 0 0 1-1 1H6a2 2 0 0 1-2-2v-12a2 2 0 0 1 1-2ZM8 9h7M8 13h5",
            strokeWidth = 1.9f,
        )
    }

    val Assets: ImageVector by lazy {
        shellVectorIcon(
            name = "DarkShell.Assets",
            pathData = "M3.5 7.5a2 2 0 0 1 2-2h13a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2v-9ZM15.5 12h4.5",
            strokeWidth = 1.9f,
        )
    }

    val Mine: ImageVector by lazy {
        shellVectorIcon(
            name = "DarkShell.Mine",
            pathData = "M12 12a3.75 3.75 0 1 0 0-7.5 3.75 3.75 0 0 0 0 7.5ZM5 19.5a7 7 0 0 1 14 0",
            strokeWidth = 1.9f,
        )
    }

    val Add: ImageVector by lazy {
        shellVectorIcon(
            name = "DarkShell.Add",
            pathData = "M12 5.5v13M5.5 12h13",
            strokeWidth = 2.2f,
        )
    }
}

private fun shellVectorIcon(
    name: String,
    pathData: String,
    strokeWidth: Float,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
