package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 抽屉：宽 326，右侧圆角 38，头部 padding `16 16 2`. */
private val HIG_DRAWER_WIDTH = 326.dp
private val HIG_DRAWER_CORNER = 38.dp
private val HIG_DRAWER_HEADER_HORIZONTAL_PADDING = 16.dp
private val HIG_DRAWER_HEADER_TOP_PADDING = 16.dp
private val HIG_DRAWER_HEADER_BOTTOM_PADDING = 2.dp
private val HIG_DRAWER_CONTENT_BOTTOM_PADDING = 24.dp

/**
 * §9.5 的抽屉投影 `14 0 40 rgba(0,0,0,.22)`。Compose 的 `Modifier.shadow` 没有水平偏移参数，所以这里用
 * 40dp 的全向黑色近似投影落地，**偏移量 14 无法表达**；报告里已登记为「近似」（P3-14）。
 */
private val HIG_DRAWER_SHADOW_ELEVATION = 40.dp
private const val HIG_DRAWER_SHADOW_ALPHA = 0.22f

/** §9.5/§6.3 条目图标底 30×30 圆角 9，图标 18；行最小高 52. */
private val HIG_DRAWER_ICON_BOX = 30.dp
private val HIG_DRAWER_ICON_RADIUS = 9.dp
private val HIG_DRAWER_ICON_SIZE = 18.dp
private val HIG_DRAWER_ROW_MIN_HEIGHT = 52.dp

/** §9.5 的行标识：每一行唯一对应一个既有事件/回调，界面只负责把它派发出去. */
internal enum class HigDrawerAction {
    /** 账户与分类管理 → ACCOUNTS 管理面. */
    ACCOUNTS,

    /** 新建账本：禁用的静态说明行（§17 残余 5）. */
    NEW_LEDGER_PLACEHOLDER,

    /** 备份与恢复 → 既有备份导出承载面. */
    BACKUP_RESTORE,

    /** 导出账目 → 既有可读导出面. */
    READABLE_EXPORT,

    /** 回收站 → 既有回收站. */
    RECYCLE_BIN,

    /** 导入账单 → 状态内导入面（OpenImportSurface）. */
    IMPORT_BILLS,

    /** 外观与显示 → 设置推入页（仅 HIG）. */
    SETTINGS,

    /** 版本与许可 → 关于推入页（仅 HIG）. */
    ABOUT,

    /** 关闭菜单. */
    CLOSE,
}

/** One drawer row: its action, the visible label, whether it can be clicked and the §9.5 suffix. */
internal data class HigDrawerEntry(
    val action: HigDrawerAction,
    val label: String,
    val enabled: Boolean,
    val suffix: String? = null,
)

/** One drawer group: the §9.5 header and its rows in order. */
internal data class HigDrawerSection(
    val title: String,
    val entries: List<HigDrawerEntry>,
)

/** §9.5 数据组的三个「暂未开放」后缀（与既有 P8 抽屉的三态接线口径同源）. */
internal const val HIG_DRAWER_UNAVAILABLE_SUFFIX: String = "暂未开放"

/** §9.5 账本组静态说明行的后缀（多账本未启用）. */
internal const val HIG_DRAWER_NEW_LEDGER_SUFFIX: String = "专项另行设计"

/**
 * The §9.5 drawer projection: four groups (账本 / 数据 / 设置 / 关于) in that order, then the close row
 * appended by the caller. Pure, so G3's "四组、每组的行、禁用行" is asserted without a composition.
 *
 * The settings group renders ONLY under the HIG design family, which is why this shape has no
 * `settingsVisible` flag: the component is the HIG drawer, so its two shell-page rows always exist,
 * and the P8 drawer is a different composable that S2 does not touch.
 *
 * `新建账本` is the frozen disabled static row: no ledger-management program exists, so it carries the
 * honest suffix instead of a dead button. The three data rows keep the P8 drawer's three-state wiring
 * discipline: wired renders the clickable row, unwired renders the honest disabled shape, and a wired
 * carrier with an unwired restore degrades to the `导出` suffix.
 */
internal fun higDrawerSections(
    backupRestoreWired: Boolean,
    restoreWired: Boolean,
    readableExportWired: Boolean,
    recycleBinWired: Boolean,
): List<HigDrawerSection> =
    listOf(
        HigDrawerSection(
            title = "账本",
            entries =
                listOf(
                    HigDrawerEntry(HigDrawerAction.ACCOUNTS, "账户与分类管理", enabled = true),
                    HigDrawerEntry(HigDrawerAction.NEW_LEDGER_PLACEHOLDER, "新建账本", enabled = false, suffix = HIG_DRAWER_NEW_LEDGER_SUFFIX),
                ),
        ),
        HigDrawerSection(
            title = "数据",
            entries =
                listOf(
                    HigDrawerEntry(
                        HigDrawerAction.BACKUP_RESTORE,
                        "备份与恢复",
                        enabled = backupRestoreWired,
                        suffix =
                            when {
                                backupRestoreWired && restoreWired -> "导出 · 恢复备份"
                                backupRestoreWired -> "导出"
                                else -> HIG_DRAWER_UNAVAILABLE_SUFFIX
                            },
                    ),
                    HigDrawerEntry(
                        HigDrawerAction.READABLE_EXPORT,
                        "导出账目",
                        enabled = readableExportWired,
                        suffix = if (readableExportWired) null else HIG_DRAWER_UNAVAILABLE_SUFFIX,
                    ),
                    HigDrawerEntry(
                        HigDrawerAction.RECYCLE_BIN,
                        "回收站",
                        enabled = recycleBinWired,
                        suffix = if (recycleBinWired) null else HIG_DRAWER_UNAVAILABLE_SUFFIX,
                    ),
                    HigDrawerEntry(HigDrawerAction.IMPORT_BILLS, "导入账单", enabled = true),
                ),
        ),
        HigDrawerSection(title = "设置", entries = listOf(HigDrawerEntry(HigDrawerAction.SETTINGS, "外观与显示", enabled = true))),
        HigDrawerSection(title = "关于", entries = listOf(HigDrawerEntry(HigDrawerAction.ABOUT, "版本与许可", enabled = true))),
    )

/** The §9.5 close row, appended below the four groups. */
internal val HIG_DRAWER_CLOSE_ENTRY: HigDrawerEntry = HigDrawerEntry(HigDrawerAction.CLOSE, "关闭菜单", enabled = true)

/** The icon one drawer action paints (the §9.20 set). */
private fun higDrawerIcon(action: HigDrawerAction): ImageVector =
    when (action) {
        HigDrawerAction.ACCOUNTS -> HigIcons.list
        HigDrawerAction.NEW_LEDGER_PLACEHOLDER -> HigIcons.plus
        HigDrawerAction.BACKUP_RESTORE -> HigIcons.doc
        HigDrawerAction.READABLE_EXPORT -> HigIcons.share
        HigDrawerAction.RECYCLE_BIN -> HigIcons.trash
        HigDrawerAction.IMPORT_BILLS -> HigIcons.inbox
        HigDrawerAction.SETTINGS -> HigIcons.sliders
        HigDrawerAction.ABOUT -> HigIcons.info
        HigDrawerAction.CLOSE -> HigIcons.x
    }

/**
 * The §9.5 drawer: 326 wide, `grouped` background, the 38 radius on the trailing edge only, a
 * `账本与数据` large title over the `当前账本 · {name}` subtitle (`16 16 2` header padding) and the four
 * projection groups plus the close row. Its §9.5 projection (`14 0 40 rgba(0,0,0,.22)`) is painted as
 * a 40dp black shadow on the sheet's own shape; `Modifier.shadow` cannot carry the 14dp horizontal
 * offset, so the offset is registered as an approximation (P3-14) rather than silently dropped.
 *
 * Every row is an icon row: a 30×30 `fill3` tile with an 18dp `label2` glyph, the label in `body`, the
 * optional §9.5 suffix in `footnote label2`, 52 minimum height. A disabled row is inert and reads in
 * `label2`; its suffix is NOT a dead click target either. Each action maps to exactly one callback the
 * host already owns, so the drawer never invents a route: 账户与分类管理 → the ACCOUNTS management
 * surface, 备份与恢复 → the existing backup-export carrier, 导出账目 → the readable export,
 * 回收站 → the existing bin, 导入账单 → the state-internal import surface, 外观与显示/版本与许可 → the
 * shell pages, 关闭菜单 → the drawer close.
 */
@Composable
fun HigDrawer(
    ledgerTitle: String,
    onOpenLedgerManagement: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    backupRestoreWired: Boolean,
    restoreWired: Boolean,
    onOpenReadableExport: () -> Unit,
    readableExportWired: Boolean,
    onOpenRecycleBin: () -> Unit,
    recycleBinWired: Boolean,
    onOpenImportBills: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val sections =
        higDrawerSections(
            backupRestoreWired = backupRestoreWired,
            restoreWired = restoreWired,
            readableExportWired = readableExportWired,
            recycleBinWired = recycleBinWired,
        )
    val shape = RoundedCornerShape(topEnd = HIG_DRAWER_CORNER, bottomEnd = HIG_DRAWER_CORNER)
    ModalDrawerSheet(
        modifier =
            Modifier
                .width(HIG_DRAWER_WIDTH)
                .shadow(
                    elevation = HIG_DRAWER_SHADOW_ELEVATION,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = HIG_DRAWER_SHADOW_ALPHA),
                    spotColor = Color.Black.copy(alpha = HIG_DRAWER_SHADOW_ALPHA),
                ),
        drawerShape = shape,
        drawerContainerColor = tokens.grouped,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(HIG_DRAWER_HEADER_TOP_PADDING))
            Text(
                text = "账本与数据",
                style = tokens.type.largeTitle,
                color = tokens.label,
                modifier = Modifier.padding(horizontal = HIG_DRAWER_HEADER_HORIZONTAL_PADDING),
            )
            Text(
                text = "当前账本 · $ledgerTitle",
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier =
                    Modifier.padding(
                        start = HIG_DRAWER_HEADER_HORIZONTAL_PADDING,
                        end = HIG_DRAWER_HEADER_HORIZONTAL_PADDING,
                        bottom = HIG_DRAWER_HEADER_BOTTOM_PADDING,
                    ),
            )
            Spacer(Modifier.height(tokens.spacing.s8))
            sections.forEach { section ->
                Text(
                    text = section.title,
                    style = tokens.type.caption1,
                    color = tokens.label2,
                    modifier =
                        Modifier.padding(
                            start = HIG_DRAWER_HEADER_HORIZONTAL_PADDING,
                            top = tokens.spacing.s12,
                            bottom = tokens.spacing.s4,
                        ),
                )
                section.entries.forEach { entry ->
                    HigDrawerRow(
                        entry = entry,
                        onClick = {
                            when (entry.action) {
                                HigDrawerAction.ACCOUNTS -> onOpenLedgerManagement()
                                HigDrawerAction.BACKUP_RESTORE -> onOpenBackupRestore()
                                HigDrawerAction.READABLE_EXPORT -> onOpenReadableExport()
                                HigDrawerAction.RECYCLE_BIN -> onOpenRecycleBin()
                                HigDrawerAction.IMPORT_BILLS -> onOpenImportBills()
                                HigDrawerAction.SETTINGS -> onOpenSettings()
                                HigDrawerAction.ABOUT -> onOpenAbout()
                                // The host owns the close and the placeholder row is never clickable,
                                // so neither action can reach this dispatch.
                                HigDrawerAction.CLOSE, HigDrawerAction.NEW_LEDGER_PLACEHOLDER -> Unit
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(tokens.spacing.s16))
            HigDrawerRow(entry = HIG_DRAWER_CLOSE_ENTRY, onClick = onClose)
            Spacer(Modifier.height(HIG_DRAWER_CONTENT_BOTTOM_PADDING))
        }
    }
}

@Composable
private fun HigDrawerRow(
    entry: HigDrawerEntry,
    onClick: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val clickable = entry.enabled
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = HIG_DRAWER_ROW_MIN_HEIGHT)
                .then(if (clickable) Modifier.clickable(onClickLabel = entry.label, onClick = onClick) else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = higDrawerRowDescription(entry) }
                .padding(horizontal = HIG_DRAWER_HEADER_HORIZONTAL_PADDING, vertical = tokens.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(HIG_DRAWER_ICON_BOX)
                    .clip(RoundedCornerShape(HIG_DRAWER_ICON_RADIUS))
                    .background(tokens.fill3),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = higDrawerIcon(entry.action),
                contentDescription = null,
                tint = tokens.label2,
                modifier = Modifier.size(HIG_DRAWER_ICON_SIZE),
            )
        }
        Box(Modifier.size(tokens.spacing.s12))
        Text(
            text = entry.label,
            style = tokens.type.body,
            color = if (entry.enabled) tokens.label else tokens.label2,
            modifier = Modifier.weight(1f),
        )
        if (entry.suffix != null) {
            Text(
                text = entry.suffix,
                style = tokens.type.footnote,
                color = tokens.label2,
            )
        }
    }
}

/**
 * The one announcement of a drawer row (§9.5/§13): the label plus the suffix it paints, so the
 * disabled rows' honest explanation is spoken instead of being a visual-only note.
 */
internal fun higDrawerRowDescription(entry: HigDrawerEntry): String = listOfNotNull(entry.label, entry.suffix).filter { it.isNotBlank() }.joinToString("，")
