package com.unifiedledger.ui.components.hig.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** §9.20 强调线宽（＋ 与返回箭头用 2.4）. */
private const val HIG_ICON_EMPHASIS_STROKE_WIDTH: Float = 2.4f

/** §9.20 描边线宽（24×24 viewBox、round cap/join、无填充）. */
private const val HIG_ICON_STROKE_WIDTH: Float = 1.8f

/** §9.20 图标画板边长. */
private val HIG_ICON_SIZE = 24.dp

/**
 * The 35 spec icons as Compose vectors (spec §9.20; D-374 决定 6 — no icon library is added and no SF
 * Symbol is copied), plus the three emphasis variants §9.20 names for ＋ and 返回. Every path is the
 * preview sprite's own geometry, transcribed for a 24×24 viewBox with round caps/joins and no fill:
 * the base set draws at a 1.8 stroke, the emphasis set at 2.4.
 *
 * The stroke/fill brushes are opaque black on purpose: the caller's `Icon(tint = …)` applies a colour
 * filter over the rendered vector, so a brush value can never leak into the product's palette.
 */
object HigIcons {
    /** 列表 / 一览. */
    val list: ImageVector by lazy {
        higIcon("HigIcons.list") {
            higStroke("M9 6h11M9 12h11M9 18h11")
            higStroke("M4 6h.01M4 12h.01M4 18h.01")
        }
    }

    /** 卡片（银行卡）. */
    val card: ImageVector by lazy {
        higIcon("HigIcons.card") {
            higStroke(higRoundRectPath(x = 3f, y = 5f, width = 18f, height = 14f, radius = 3f))
            higStroke("M3 10h18")
        }
    }

    /** 柱状图 / 分析. */
    val chart: ImageVector by lazy {
        higIcon("HigIcons.chart") { higStroke("M5 20v-6M12 20V5M19 20v-9") }
    }

    /** 更多（三点）. */
    val more: ImageVector by lazy {
        higIcon("HigIcons.more") {
            higFill(
                higCirclePath(cx = 5f, cy = 12f, radius = 1.4f) +
                    higCirclePath(cx = 12f, cy = 12f, radius = 1.4f) +
                    higCirclePath(cx = 19f, cy = 12f, radius = 1.4f),
            )
        }
    }

    /** 菜单（抽屉入口）. */
    val menu: ImageVector by lazy {
        higIcon("HigIcons.menu") { higStroke("M4 7h16M4 12h16M4 17h16") }
    }

    /** 新增（＋）. */
    val plus: ImageVector by lazy {
        higIcon("HigIcons.plus") { higStroke("M12 5v14M5 12h14") }
    }

    /** 新增的强调变体（§9.20「强调 2.4（＋、返回）」）：几何与 [plus] 相同，线宽 2.4. */
    val plusBold: ImageVector by lazy {
        higIcon("HigIcons.plusBold") { higStroke("M12 5v14M5 12h14", HIG_ICON_EMPHASIS_STROKE_WIDTH) }
    }

    /** 搜索. */
    val search: ImageVector by lazy {
        higIcon("HigIcons.search") {
            higStroke(higCirclePath(cx = 11f, cy = 11f, radius = 6.5f))
            higStroke("M16 16l4.5 4.5")
        }
    }

    /** 左箭头（返回）. */
    val chevL: ImageVector by lazy {
        higIcon("HigIcons.chevL") { higStroke("M15 5l-7 7 7 7") }
    }

    /** 返回箭头的强调变体（§9.20「强调 2.4」）：几何与 [chevL] 相同，线宽 2.4. */
    val chevLBold: ImageVector by lazy {
        higIcon("HigIcons.chevLBold") { higStroke("M15 5l-7 7 7 7", HIG_ICON_EMPHASIS_STROKE_WIDTH) }
    }

    /** 右箭头（进入）. */
    val chevR: ImageVector by lazy {
        higIcon("HigIcons.chevR") { higStroke("M9 5l7 7-7 7") }
    }

    /** 右箭头的强调变体（§9.20「强调 2.4」）：几何与 [chevR] 相同，线宽 2.4. */
    val chevRBold: ImageVector by lazy {
        higIcon("HigIcons.chevRBold") { higStroke("M9 5l7 7-7 7", HIG_ICON_EMPHASIS_STROKE_WIDTH) }
    }

    /** 下箭头（展开）. */
    val chevD: ImageVector by lazy {
        higIcon("HigIcons.chevD") { higStroke("M5 9l7 7 7-7") }
    }

    /** 转账. */
    val transfer: ImageVector by lazy {
        higIcon("HigIcons.transfer") { higStroke("M4 8h15l-3.5-3.5M20 16H5l3.5 3.5") }
    }

    /** 餐饮. */
    val food: ImageVector by lazy {
        higIcon("HigIcons.food") {
            higStroke("M4 11h16a8 8 0 0 1-16 0zM9 20h6M8 7c0-1.4 1-2 1-3.5M12 7c0-1.4 1-2 1-3.5M16 7c0-1.4 1-2 1-3.5")
        }
    }

    /** 购物车. */
    val cart: ImageVector by lazy {
        higIcon("HigIcons.cart") {
            higStroke("M3 4h2l2.2 11.2a1 1 0 0 0 1 .8h8.9a1 1 0 0 0 1-.8L20 7H6")
            higStroke(higCirclePath(cx = 9.5f, cy = 19.5f, radius = 1.2f))
            higStroke(higCirclePath(cx = 16.5f, cy = 19.5f, radius = 1.2f))
        }
    }

    /** 交通（车）. */
    val car: ImageVector by lazy {
        higIcon("HigIcons.car") {
            higStroke("M4 16v-5l2-5h12l2 5v5M4 16h16M4 11h16")
            higStroke(higCirclePath(cx = 7.5f, cy = 16f, radius = 1.5f))
            higStroke(higCirclePath(cx = 16.5f, cy = 16f, radius = 1.5f))
        }
    }

    /** 居住 / 首页. */
    val home: ImageVector by lazy {
        higIcon("HigIcons.home") { higStroke("M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z") }
    }

    /** 标签. */
    val tag: ImageVector by lazy {
        higIcon("HigIcons.tag") {
            higStroke("M3 12V4h8l10 10-8 8z")
            higStroke(higCirclePath(cx = 7.5f, cy = 7.5f, radius = 1.3f))
        }
    }

    /** 票据（账单）. */
    val receipt: ImageVector by lazy {
        higIcon("HigIcons.receipt") {
            higStroke("M6 3h12v18l-3-2-3 2-3-2-3 2z")
            higStroke("M9 8h6M9 12h6")
        }
    }

    /** 时间（时钟）. */
    val clock: ImageVector by lazy {
        higIcon("HigIcons.clock") {
            higStroke(higCirclePath(cx = 12f, cy = 12f, radius = 8.5f))
            higStroke("M12 7v5l3.5 2")
        }
    }

    /** 日历. */
    val calendar: ImageVector by lazy {
        higIcon("HigIcons.calendar") {
            higStroke(higRoundRectPath(x = 4f, y = 5f, width = 16f, height = 15f, radius = 3f))
            higStroke("M4 10h16M8 3v4M16 3v4")
        }
    }

    /** 文档. */
    val doc: ImageVector by lazy {
        higIcon("HigIcons.doc") {
            higStroke("M7 3h7l4 4v14H7z")
            higStroke("M14 3v4h4M10 12h5M10 16h5")
        }
    }

    /** 删除. */
    val trash: ImageVector by lazy {
        higIcon("HigIcons.trash") { higStroke("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v6M14 11v6") }
    }

    /** 编辑. */
    val pencil: ImageVector by lazy {
        higIcon("HigIcons.pencil") {
            higStroke("M4 20l1-4L16 5l3 3L8 19z")
            higStroke("M14 7l3 3")
        }
    }

    /** 信息. */
    val info: ImageVector by lazy {
        higIcon("HigIcons.info") {
            higStroke(higCirclePath(cx = 12f, cy = 12f, radius = 8.5f))
            higStroke("M12 11v6")
            higStroke("M12 7.6h.01")
        }
    }

    /** 警告. */
    val warn: ImageVector by lazy {
        higIcon("HigIcons.warn") {
            higStroke("M12 4l9 16H3z")
            higStroke("M12 10v5")
            higStroke("M12 17.6h.01")
        }
    }

    /** 复制. */
    val copy: ImageVector by lazy {
        higIcon("HigIcons.copy") {
            higStroke(higRoundRectPath(x = 8f, y = 8f, width = 12f, height = 13f, radius = 2f))
            higStroke("M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h2")
        }
    }

    /** 资产（菱形）. */
    val diamond: ImageVector by lazy {
        higIcon("HigIcons.diamond") { higFill("M12 3l9 9-9 9-9-9z") }
    }

    /** 完成（勾）. */
    val check: ImageVector by lazy {
        higIcon("HigIcons.check") { higStroke("M5 12.5l4.5 4.5L19 7.5") }
    }

    /** 银行 / 机构. */
    val bank: ImageVector by lazy {
        higIcon("HigIcons.bank") { higStroke("M3 9l9-5 9 5M5 9v9M10 9v9M14 9v9M19 9v9M3 20h18") }
    }

    /** 钱包. */
    val wallet: ImageVector by lazy {
        higIcon("HigIcons.wallet") {
            higStroke("M4 7h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4z")
            higStroke("M4 7V6a2 2 0 0 1 2-2h10")
            higStroke("M16 13h.01")
        }
    }

    /** 目标 / 预算. */
    val target: ImageVector by lazy {
        higIcon("HigIcons.target") {
            higStroke(higCirclePath(cx = 12f, cy = 12f, radius = 8.5f))
            higStroke(higCirclePath(cx = 12f, cy = 12f, radius = 4.5f))
            higStroke("M12 12h.01")
        }
    }

    /** 设置（滑杆）. */
    val sliders: ImageVector by lazy {
        higIcon("HigIcons.sliders") {
            higStroke("M4 7h10M18 7h2M4 17h4M12 17h8")
            higStroke(higCirclePath(cx = 16f, cy = 7f, radius = 2f))
            higStroke(higCirclePath(cx = 10f, cy = 17f, radius = 2f))
        }
    }

    /** 分享 / 导出. */
    val share: ImageVector by lazy {
        higIcon("HigIcons.share") { higStroke("M12 15V4M8 8l4-4 4 4M5 12v7h14v-7") }
    }

    /** 关闭. */
    val x: ImageVector by lazy {
        higIcon("HigIcons.x") { higStroke("M6 6l12 12M18 6L6 18") }
    }

    /** 提醒（铃）. */
    val bell: ImageVector by lazy {
        higIcon("HigIcons.bell") {
            higStroke("M6 16V11a6 6 0 0 1 12 0v5l1.5 2.5H4.5z")
            higStroke("M10 19.5a2 2 0 0 0 4 0")
        }
    }

    /** 收件（待处理）. */
    val inbox: ImageVector by lazy {
        higIcon("HigIcons.inbox") {
            higStroke("M4 13l2-7h12l2 7v5H4z")
            higStroke("M4 13h4l1.5 2.5h5L16 13h4")
        }
    }
}

/** One icon on the §9.20 canvas: 24×24 viewBox, constant size and no intrinsic tint. */
private fun higIcon(
    name: String,
    block: ImageVector.Builder.() -> Unit,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = HIG_ICON_SIZE,
            defaultHeight = HIG_ICON_SIZE,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block)
        .build()

/** Adds one stroked sub-path: round cap/join, no fill (§9.20); the width picks base or emphasis. */
private fun ImageVector.Builder.higStroke(
    pathData: String,
    strokeWidth: Float = HIG_ICON_STROKE_WIDTH,
) {
    addPath(
        addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}

/** Adds one filled sub-path — only the sprite symbols that are filled shapes themselves use this. */
private fun ImageVector.Builder.higFill(pathData: String) {
    addPath(addPathNodes(pathData), fill = SolidColor(Color.Black))
}

/** An SVG-equivalent circle path: two 180° arcs from the leftmost point. */
private fun higCirclePath(
    cx: Float,
    cy: Float,
    radius: Float,
): String =
    "M${cx - radius},${cy}A$radius,$radius 0 1,1 ${cx + radius},$cy" +
        "A$radius,$radius 0 1,1 ${cx - radius},${cy}Z"

/** An SVG-equivalent rounded-rectangle path, four corners at [radius]. */
private fun higRoundRectPath(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    radius: Float,
): String {
    val right = x + width
    val bottom = y + height
    return "M${x + radius},${y}H${right - radius}A$radius,$radius 0 0,1 $right,${y + radius}" +
        "V${bottom - radius}A$radius,$radius 0 0,1 ${right - radius},$bottom" +
        "H${x + radius}A$radius,$radius 0 0,1 $x,${bottom - radius}" +
        "V${y + radius}A$radius,$radius 0 0,1 ${x + radius},${y}Z"
}
