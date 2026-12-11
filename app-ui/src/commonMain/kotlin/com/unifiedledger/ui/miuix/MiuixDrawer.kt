package com.unifiedledger.ui.miuix

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Backup
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Import
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 抽屉宽 240，右侧圆角 16。 */
private val MIUIX_DRAWER_WIDTH = 240.dp
private val MIUIX_DRAWER_CORNER = 16.dp
private val MIUIX_DRAWER_HORIZONTAL_PADDING = 16.dp

/** 抽屉行的动作：每一行唯一对应宿主已有的一个回调。 */
internal enum class MiuixDrawerAction {
    ACCOUNTS,
    BACKUP_RESTORE,
    READABLE_EXPORT,
    RECYCLE_BIN,
    IMPORT_BILLS,
    SETTINGS,
    ABOUT,
    CLOSE,
}

/** 一行抽屉条目：动作和标签。 */
internal data class MiuixDrawerEntry(
    val action: MiuixDrawerAction,
    val label: String,
)

/** 一组抽屉条目：组标题和按顺序排列的行。 */
internal data class MiuixDrawerSection(
    val title: String,
    val entries: List<MiuixDrawerEntry>,
)

/**
 * 抽屉的纯投影：账本 / 数据 / 设置 / 关于四组，关闭行由调用方追加。
 * 只列已接线的入口；未接线的功能和说明性后缀都不进应用（计划 D13）。
 */
internal fun miuixDrawerSections(
    backupRestoreWired: Boolean,
    readableExportWired: Boolean,
    recycleBinWired: Boolean,
): List<MiuixDrawerSection> =
    listOf(
        MiuixDrawerSection(
            title = "账本",
            entries = listOf(MiuixDrawerEntry(MiuixDrawerAction.ACCOUNTS, "账户与分类管理")),
        ),
        MiuixDrawerSection(
            title = "数据",
            entries =
                buildList {
                    if (backupRestoreWired) add(MiuixDrawerEntry(MiuixDrawerAction.BACKUP_RESTORE, "备份与恢复"))
                    if (readableExportWired) add(MiuixDrawerEntry(MiuixDrawerAction.READABLE_EXPORT, "导出账目"))
                    if (recycleBinWired) add(MiuixDrawerEntry(MiuixDrawerAction.RECYCLE_BIN, "回收站"))
                    add(MiuixDrawerEntry(MiuixDrawerAction.IMPORT_BILLS, "导入账单"))
                },
        ),
        MiuixDrawerSection(
            title = "设置",
            entries = listOf(MiuixDrawerEntry(MiuixDrawerAction.SETTINGS, "外观与显示")),
        ),
        MiuixDrawerSection(
            title = "关于",
            entries = listOf(MiuixDrawerEntry(MiuixDrawerAction.ABOUT, "版本与许可")),
        ),
    )

/** 四组之下的关闭行。 */
internal val MIUIX_DRAWER_CLOSE_ENTRY: MiuixDrawerEntry = MiuixDrawerEntry(MiuixDrawerAction.CLOSE, "关闭菜单")

private fun miuixDrawerIcon(action: MiuixDrawerAction): ImageVector =
    when (action) {
        MiuixDrawerAction.ACCOUNTS -> MiuixIcons.ListView
        MiuixDrawerAction.BACKUP_RESTORE -> MiuixIcons.Backup
        MiuixDrawerAction.READABLE_EXPORT -> MiuixIcons.Share
        MiuixDrawerAction.RECYCLE_BIN -> MiuixIcons.Delete
        MiuixDrawerAction.IMPORT_BILLS -> MiuixIcons.Import
        MiuixDrawerAction.SETTINGS -> MiuixIcons.Settings
        MiuixDrawerAction.ABOUT -> MiuixIcons.Info
        MiuixDrawerAction.CLOSE -> MiuixIcons.Close
    }

/**
 * Miuix 风格的抽屉：240 宽，面用 `surface`，右侧圆角 16。
 * 标题「账本与数据」加当前账本副标题，四组条目用 Miuix 的行组件，每行一个 24dp 图标。
 */
@Composable
internal fun MiuixDrawer(
    ledgerTitle: String,
    onOpenLedgerManagement: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    backupRestoreWired: Boolean,
    onOpenReadableExport: () -> Unit,
    readableExportWired: Boolean,
    onOpenRecycleBin: () -> Unit,
    recycleBinWired: Boolean,
    onOpenImportBills: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onClose: () -> Unit,
) {
    val sections =
        miuixDrawerSections(
            backupRestoreWired = backupRestoreWired,
            readableExportWired = readableExportWired,
            recycleBinWired = recycleBinWired,
        )
    val shape = RoundedCornerShape(topEnd = MIUIX_DRAWER_CORNER, bottomEnd = MIUIX_DRAWER_CORNER)
    ModalDrawerSheet(
        modifier = Modifier.width(MIUIX_DRAWER_WIDTH),
        drawerShape = shape,
        drawerContainerColor = MiuixTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(MIUIX_DRAWER_HORIZONTAL_PADDING))
            Text(
                text = "账本与数据",
                style = MiuixTheme.textStyles.title2,
                color = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = MIUIX_DRAWER_HORIZONTAL_PADDING),
            )
            Text(
                text = "当前账本 · $ledgerTitle",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = MIUIX_DRAWER_HORIZONTAL_PADDING),
            )
            sections.forEach { section ->
                SmallTitle(
                    text = section.title,
                    insideMargin = PaddingValues(start = MIUIX_DRAWER_HORIZONTAL_PADDING, end = MIUIX_DRAWER_HORIZONTAL_PADDING, top = 12.dp, bottom = 4.dp),
                )
                section.entries.forEach { entry ->
                    MiuixDrawerRow(
                        entry = entry,
                        onClick = {
                            when (entry.action) {
                                MiuixDrawerAction.ACCOUNTS -> onOpenLedgerManagement()
                                MiuixDrawerAction.BACKUP_RESTORE -> onOpenBackupRestore()
                                MiuixDrawerAction.READABLE_EXPORT -> onOpenReadableExport()
                                MiuixDrawerAction.RECYCLE_BIN -> onOpenRecycleBin()
                                MiuixDrawerAction.IMPORT_BILLS -> onOpenImportBills()
                                MiuixDrawerAction.SETTINGS -> onOpenSettings()
                                MiuixDrawerAction.ABOUT -> onOpenAbout()
                                MiuixDrawerAction.CLOSE -> Unit
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            MiuixDrawerRow(entry = MIUIX_DRAWER_CLOSE_ENTRY, onClick = onClose)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MiuixDrawerRow(
    entry: MiuixDrawerEntry,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = entry.label,
        startAction = {
            Icon(
                imageVector = miuixDrawerIcon(entry.action),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.size(24.dp),
            )
        },
        onClick = onClick,
        onClickLabel = entry.label,
    )
}
