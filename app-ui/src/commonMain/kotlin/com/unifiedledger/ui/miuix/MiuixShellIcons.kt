package com.unifiedledger.ui.miuix

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Miuix 图标集里没有、外壳又需要的图标，按同样的 24dp 视口与圆头线条补画。
 * 每条是一段 SVG 路径，`stroke` 用 `Color.Black`，由 `Icon` 的 `tint` 上色。
 */
internal object MiuixShellIcons {
    /** 汉堡菜单：三条横线。 */
    val Menu: ImageVector by lazy { shellIcon("MiuixShell.Menu", "M3.5 6h17M3.5 12h17M3.5 18h17", 2.4f) }

    /** 分析：三根高低不同的柱子。 */
    val Chart: ImageVector by lazy { shellIcon("MiuixShell.Chart", "M6 19.5v-5M12 19.5v-13M18 19.5v-9", 4f) }
}

private fun shellIcon(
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
                addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
