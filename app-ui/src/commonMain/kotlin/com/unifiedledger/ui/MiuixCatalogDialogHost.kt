package com.unifiedledger.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.components.hig.HigSheet
import com.unifiedledger.ui.components.hig.HigSheetVariant
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The form sheet's absolute height cap (the short-screen leg uses a fraction of the viewport). */
private val MIUIX_CATALOG_SHEET_MAX_HEIGHT = 480.dp

/** The viewport fraction the sheet may occupy, so the top bar's 取消 stays visible above the IME. */
private const val MIUIX_CATALOG_SHEET_MAX_HEIGHT_FRACTION = 0.85f

/** The form's field rhythm: the same 6dp the budget sheet's precise-amount field uses. */
private val MIUIX_CATALOG_FIELD_VERTICAL = 6.dp

/**
 * The HIG variant of [CatalogDialogHost]: every catalog form in the component library's Medium
 * sheet, with the same fields, gates and events as the Material3 body. The Desktop P8 profile
 * keeps the Material3 host (`useMiuixStyle = false`, the default).
 *
 * The modal is a window-level [Dialog], so it stays above the `MiuixShell` chrome (the dock and
 * the floating buttons) instead of sitting inside `content()`. The dialog window supplies the
 * platform dim; the transparent full-screen scrim only turns an outside tap into the same close
 * as system back. `HigSheet` pads for the navigation bars, [imePadding] lifts the sheet above the
 * IME exactly once, and the bounded scrolling body keeps the field and the primary action
 * reachable while typing.
 */
@Composable
internal fun MiuixCatalogDialogHost(
    dialog: CatalogDialog,
    onEvent: (P503UiEvent) -> Unit,
    onSubmit: (CatalogDialog) -> Unit,
) {
    HigModalBackHandler(enabled = dialog != CatalogDialog.None) { onEvent(P503UiEvent.DismissCatalogDialog) }
    when (dialog) {
        CatalogDialog.None -> Unit
        is CatalogDialog.CreateAccount ->
            MiuixCatalogFormSheet(
                title = "新增账户",
                confirmText = "创建",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
                MiuixGroupHeader(
                    if (dialog.lockKind) "类型（当前槽位已锁定，不可切换）" else "类型（币种固定 CNY，初始余额为 0）",
                )
                MiuixCardGroup(modifier = Modifier.selectableGroup()) {
                    MiuixCatalogKindRow(
                        label = "资产",
                        selected = dialog.kind == AccountKind.ASSET,
                        enabled = !dialog.lockKind,
                        onSelect = { onEvent(P503UiEvent.UpdateCatalogFormKind(AccountKind.ASSET)) },
                    )
                    MiuixRowDivider()
                    MiuixCatalogKindRow(
                        label = "负债",
                        selected = dialog.kind == AccountKind.LIABILITY,
                        enabled = !dialog.lockKind,
                        onSelect = { onEvent(P503UiEvent.UpdateCatalogFormKind(AccountKind.LIABILITY)) },
                    )
                }
            }
        is CatalogDialog.RenameAccount ->
            MiuixCatalogFormSheet(
                title = "账户改名",
                confirmText = "保存",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "新名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.CreateCategoryGroup ->
            MiuixCatalogFormSheet(
                title = "新建一级分类",
                confirmText = "创建",
                confirmEnabled = dialog.groupNameText.isNotBlank() && dialog.firstChildNameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.groupNameText,
                    label = "一级分类名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
                MiuixCatalogTextField(
                    value = dialog.firstChildNameText,
                    label = "首个二级分类名称（必填）",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormSecondaryText(it)) },
                )
            }
        is CatalogDialog.AppendCategoryChild ->
            MiuixCatalogFormSheet(
                title = "追加二级分类",
                confirmText = "创建",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "二级分类名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.RenameCategory ->
            MiuixCatalogFormSheet(
                title = "分类改名",
                confirmText = "保存",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "新名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.ConfirmCategoryDelete ->
            MiuixCatalogDeleteSheet(
                title = "删除分类",
                message = "仅无任何引用的分类可以删除；已有引用时请改用停用。",
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            )
        is CatalogDialog.CreateTagItem ->
            MiuixCatalogFormSheet(
                title = "新建标签",
                confirmText = "创建",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.RenameTagItem ->
            MiuixCatalogFormSheet(
                title = "标签改名",
                confirmText = "保存",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "新名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.ConfirmTagItemDelete ->
            MiuixCatalogDeleteSheet(
                title = "删除标签",
                message = "仅无任何引用的标签可以删除；删除后不可恢复、名称不可再建。已有引用时请改用停用。",
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            )
        is CatalogDialog.CreateMerchantItem ->
            MiuixCatalogFormSheet(
                title = "新建商家",
                confirmText = "创建",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.RenameMerchantItem ->
            MiuixCatalogFormSheet(
                title = "商家改名",
                confirmText = "保存",
                confirmEnabled = dialog.nameText.isNotBlank(),
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            ) {
                MiuixCatalogTextField(
                    value = dialog.nameText,
                    label = "新名称",
                    onValueChange = { onEvent(P503UiEvent.UpdateCatalogFormText(it)) },
                )
            }
        is CatalogDialog.ConfirmMerchantItemDelete ->
            MiuixCatalogDeleteSheet(
                title = "删除商家",
                message = "仅无任何引用的商家可以删除；删除后不可恢复、名称不可再建。已有引用时请改用停用。",
                onDismiss = { onEvent(P503UiEvent.DismissCatalogDialog) },
                onConfirm = { onSubmit(dialog) },
            )
    }
}

/**
 * The window-level modal shared by every catalog form. The dialog window supplies the dim; the
 * transparent scrim only maps an outside tap to the same close as system back, and the sheet
 * wrapper swallows taps on its own surface so they cannot reach that scrim.
 */
@Composable
private fun MiuixCatalogModal(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
            // Lift the bottom-anchored sheet above the software keyboard exactly once.
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    content()
                }
            }
        }
    }
}

/** One bottom-anchored Medium sheet with the form body and its single primary action. */
@Composable
private fun MiuixCatalogFormSheet(
    title: String,
    confirmText: String,
    confirmEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    MiuixCatalogModal(onDismiss = onDismiss) {
        HigSheet(
            title = title,
            variant = HigSheetVariant.Medium,
            cancelLabel = "取消",
            onCancel = onDismiss,
        ) {
            BoxWithConstraints {
                val maxSheetHeight =
                    minOf(maxHeight * MIUIX_CATALOG_SHEET_MAX_HEIGHT_FRACTION, MIUIX_CATALOG_SHEET_MAX_HEIGHT)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxSheetHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                ) {
                    content()
                    Spacer(Modifier.height(8.dp))
                    MiuixPrimaryButton(
                        text = confirmText,
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                    )
                }
            }
        }
    }
}

/** One destructive confirmation: the reason, the cancel key and the final danger action. */
@Composable
private fun MiuixCatalogDeleteSheet(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    MiuixCatalogModal(onDismiss = onDismiss) {
        HigSheet(title = title, variant = HigSheetVariant.Medium) {
            BoxWithConstraints {
                val maxSheetHeight =
                    minOf(maxHeight * MIUIX_CATALOG_SHEET_MAX_HEIGHT_FRACTION, MIUIX_CATALOG_SHEET_MAX_HEIGHT)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxSheetHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                ) {
                    MiuixCardGroup {
                        MiuixCardNote(message)
                    }
                    Spacer(Modifier.height(8.dp))
                    MiuixTextKey(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                    )
                    Spacer(Modifier.height(4.dp))
                    MiuixTextKey(
                        text = "确认删除",
                        onClick = onConfirm,
                        danger = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                    )
                }
            }
        }
    }
}

/** One labelled name field with the form's shared rhythm. */
@Composable
private fun MiuixCatalogTextField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = MIUIX_CATALOG_FIELD_VERTICAL),
    )
}

/** One selectable account-kind row: the label plus the component library's radio mark. */
@Composable
private fun MiuixCatalogKindRow(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onSelect: () -> Unit,
) {
    BasicComponent(
        title = label,
        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
        onClick = if (enabled) onSelect else null,
        enabled = enabled,
        endActions = { RadioButton(selected = selected, onClick = null, enabled = enabled) },
    )
}
