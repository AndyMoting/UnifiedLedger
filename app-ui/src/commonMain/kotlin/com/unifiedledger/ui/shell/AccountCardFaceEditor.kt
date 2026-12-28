package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.CardFaceCommitOutcome
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSurface

/** Unified card-face editor: fixed live preview, tabbed controls and an explicit save/cancel bar. */
@Composable
internal fun AccountCardFaceDialog(
    target: WalletCardAccount,
    preferences: AppearancePreferences,
    ledgerId: String,
    onDismiss: () -> Unit,
    imageStore: AccountCardImageStore = LocalAccountCardImageStore.current,
) {
    val colors = DarkLedgerTheme.colors
    val nothing = LocalUiStylePreset.current == UiStylePreset.NOTHING
    val controller =
        remember(ledgerId, target.account.accountId, target.account.name, target.kind, preferences, imageStore) {
            CardFaceDraftController(
                accountName = target.account.name,
                accountKind = target.kind,
                ledgerId = ledgerId,
                accountId = target.account.accountId.value,
                preferences = preferences,
                imageStore = imageStore,
            )
        }
    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }
    LaunchedEffect(controller) {
        controller.validateStoredImage()
    }
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    val crop = controller.crop
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val face = controller.draft.face
    val draftControlsEnabled = !busy && !controller.saving
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val closeEditor: () -> Unit = {
        if (!busy) {
            controller.cancel()
            onDismiss()
        }
    }
    val startImagePick: (CardFaceImageCrop) -> Unit = { chosenCrop ->
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                val result = controller.pickAndApplyImage(chosenCrop)
                busy = false
                message = cardFaceImageResultMessage(result)
            }
        }
    }
    val startRecrop: (String, CardFaceImageCrop) -> Unit = { assetId, chosenCrop ->
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                val result = controller.recropAndApplyImage(assetId, chosenCrop)
                busy = false
                message = cardFaceImageResultMessage(result)
            }
        }
    }
    val chooseCrop: (CardFaceImageCrop) -> Unit = { next ->
        val assetId = controller.draft.face.imageAssetId
        if (!busy) {
            if (assetId != null && imageStore.available) {
                startRecrop(assetId, next)
            } else {
                controller.updateCrop(next)
            }
        }
    }
    val saveDraft: () -> Unit = {
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                val result = controller.save()
                busy = false
                when (result) {
                    is FaceSaveResult.Saved -> onDismiss()
                    FaceSaveResult.CommitFailed ->
                        message =
                            if (controller.lastCommitOutcome == CardFaceCommitOutcome.Uncertain) {
                                "保存结果未确认，已保留原图与新图，请稍后重试"
                            } else {
                                "保存失败，请重试"
                            }
                    FaceSaveResult.ImageAssetUnreadable -> message = "图片不可用，请重新选择或清除"
                    FaceSaveResult.LedgerScopeUnavailable -> message = "当前账本不可用，暂时无法保存卡面"
                }
            }
        }
    }
    Dialog(onDismissRequest = closeEditor) {
        BoxWithConstraints {
            val dialogMaxHeight = maxHeight
            val compactHeight = dialogMaxHeight < 460.dp
            val previewHeight: Dp = if (compactHeight) 78.dp else 150.dp
            val showPreview = !compactHeight || dialogMaxHeight >= 260.dp
            MochiSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = colors.surface,
                contentColor = colors.ink,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = dialogMaxHeight)
                            .padding(
                                horizontal = 16.dp,
                                vertical = if (compactHeight) 10.dp else 16.dp,
                            ),
                    verticalArrangement = Arrangement.spacedBy(if (compactHeight) 6.dp else 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "自定义卡面",
                                color = colors.ink,
                                style = DarkLedgerTheme.textStyles.titleMedium,
                            )
                            Text(
                                text = target.account.name,
                                color = colors.muted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        MochiIconButton(
                            onClick = closeEditor,
                            enabled = !busy,
                            style = if (nothing) MochiButtonStyle.Outlined else MochiButtonStyle.Tonal,
                            size = 32.dp,
                            cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
                        ) {
                            Icon(
                                imageVector = DarkShellIcons.Close,
                                contentDescription = "关闭",
                                tint = colors.ink2,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (showPreview) {
                        AccountCardLivePreview(
                            face = face,
                            name = target.account.name,
                            kindLabel = walletCardTypeLabel(target),
                            minorUnits = target.account.minorUnits,
                            currencyPrecision = target.account.currency.precision,
                            currencyCode = target.account.currency.code,
                            masked = masked,
                            objectKey = "card-face-editor-preview",
                            imageStore = imageStore,
                            height = previewHeight,
                        )
                    }
                    // The middle section owns the remaining height and scrolls; the action row
                    // below is always reserved so 保存 stays reachable in short landscape dialogs.
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 6.dp else 10.dp),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CARD_FACE_EDITOR_TABS.forEachIndexed { index, label ->
                                DarkChip(
                                    text = label,
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                )
                            }
                        }
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = if (compactHeight) 96.dp else 150.dp),
                        ) {
                            when (selectedTab) {
                                0 -> CardFaceTemplateTab(controller, enabled = draftControlsEnabled)
                                1 -> CardFaceIconTab(controller, enabled = draftControlsEnabled)
                                2 ->
                                    CardFaceImageTab(
                                        controller = controller,
                                        imageStore = imageStore,
                                        crop = crop,
                                        busy = busy || controller.saving,
                                        onCropChange = chooseCrop,
                                        onPick = { startImagePick(crop) },
                                        onClear = {
                                            controller.clearImage()
                                            message = null
                                        },
                                    )
                                3 -> CardFaceGradientTab(controller, enabled = draftControlsEnabled)
                                4 -> CardFaceTextureTab(controller, enabled = draftControlsEnabled)
                                else -> CardFaceLightingTab(controller, enabled = draftControlsEnabled)
                            }
                        }
                    }
                    message?.let { text ->
                        Text(
                            text = text,
                            color = colors.ink2,
                            fontSize = 12.sp,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "取消",
                                enabled = !busy,
                                onClick = closeEditor,
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "恢复默认",
                                enabled = !busy,
                                onClick = {
                                    controller.restoreDefault()
                                    message = "已恢复默认，保存后生效"
                                },
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkPrimaryButton(
                                text = if (busy) "保存中…" else "保存",
                                enabled = !busy,
                                onClick = saveDraft,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun cardFaceImageResultMessage(result: CardFaceImageImportResult): String? =
    when (result) {
        is CardFaceImageImportResult.Imported -> null
        CardFaceImageImportResult.Cancelled -> null
        is CardFaceImageImportResult.Rejected -> result.reason.message
        CardFaceImageImportResult.Unavailable -> CardFaceImageRejectReason.UNAVAILABLE.message
    }

@Composable
private fun CardFaceTemplateTab(
    controller: CardFaceDraftController,
    enabled: Boolean,
) {
    val face = controller.draft.face
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ACCOUNT_CARD_PRESETS.forEach { preset ->
            DarkChip(
                text = preset.displayName,
                selected = face.presetId == preset.id,
                enabled = enabled,
                onClick = { controller.selectPreset(preset.id) },
            )
        }
    }
}

@Composable
private fun CardFaceIconTab(
    controller: CardFaceDraftController,
    enabled: Boolean,
) {
    val face = controller.draft.face
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CardFaceIcon.entries.forEach { icon ->
            DarkChip(
                text = cardFaceIconLabel(icon),
                selected = face.icon == icon,
                enabled = enabled,
                onClick = { controller.selectIcon(icon) },
            )
        }
    }
}

@Composable
private fun CardFaceImageTab(
    controller: CardFaceDraftController,
    imageStore: AccountCardImageStore,
    crop: CardFaceImageCrop,
    busy: Boolean,
    onCropChange: (CardFaceImageCrop) -> Unit,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val face = controller.draft.face
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (face.imageAssetId != null) "已选择自定义图片" else "选择一张照片作为卡面",
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (!imageStore.available) {
            Text(
                text = "当前环境不支持选择图片，可继续使用模板和渐变",
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
        Text(
            text = "裁剪位置",
            color = colors.muted,
            fontSize = 11.sp,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CardFaceImageCropAnchor.entries.forEach { anchor ->
                DarkChip(
                    text = anchor.label,
                    selected = crop.anchor == anchor,
                    enabled = !busy,
                    onClick = { onCropChange(crop.copy(anchor = anchor)) },
                )
            }
        }
        Text(
            text = "缩放",
            color = colors.muted,
            fontSize = 11.sp,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CARD_FACE_ZOOM_OPTIONS.forEach { (zoom, label) ->
                DarkChip(
                    text = label,
                    selected = crop.normalized().zoomPercent == zoom,
                    enabled = !busy,
                    onClick = { onCropChange(crop.copy(zoomPercent = zoom)) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                DarkSecondaryButton(
                    text = "选择图片",
                    enabled = !busy && imageStore.available,
                    onClick = onPick,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                DarkSecondaryButton(
                    text = "清除图片",
                    enabled = !busy && face.imageAssetId != null,
                    onClick = onClear,
                )
            }
        }
    }
}

@Composable
private fun CardFaceGradientTab(
    controller: CardFaceDraftController,
    enabled: Boolean,
) {
    val face = controller.draft.face
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardFaceSwatchRow(
            title = "主色",
            options = CARD_FACE_GRADIENT_SWATCHES,
            selectedArgb = face.primaryArgb,
            enabled = enabled,
            onSelect = { argb -> controller.selectGradient(argb, face.secondaryArgb) },
        )
        CardFaceSwatchRow(
            title = "辅色",
            options = CARD_FACE_GRADIENT_SWATCHES,
            selectedArgb = face.secondaryArgb,
            enabled = enabled,
            onSelect = { argb -> controller.selectGradient(face.primaryArgb, argb) },
        )
    }
}

@Composable
private fun CardFaceTextureTab(
    controller: CardFaceDraftController,
    enabled: Boolean,
) {
    val face = controller.draft.face
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AccountCardTexture.entries.forEach { texture ->
            DarkChip(
                text = accountCardTextureLabel(texture),
                selected = face.texture == texture,
                enabled = enabled,
                onClick = { controller.selectTexture(texture) },
            )
        }
    }
}

@Composable
private fun CardFaceLightingTab(
    controller: CardFaceDraftController,
    enabled: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val material = controller.draft.face.material
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "材质", color = colors.muted, fontSize = 11.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CardMaterialKind.entries.forEach { kind ->
                DarkChip(
                    text = kind.label,
                    selected = material.kind == kind,
                    enabled = enabled,
                    onClick = { controller.selectMaterial(material.copy(kind = kind)) },
                )
            }
        }
        Text(text = "强度", color = colors.muted, fontSize = 11.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CARD_FACE_INTENSITY_OPTIONS.forEach { (percent, label) ->
                DarkChip(
                    text = label,
                    selected = material.intensityPercent == percent,
                    enabled = enabled,
                    onClick = { controller.selectMaterial(material.copy(intensityPercent = percent)) },
                )
            }
        }
        Text(text = "方向", color = colors.muted, fontSize = 11.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CARD_FACE_DIRECTION_OPTIONS.forEach { (angle, label) ->
                DarkChip(
                    text = label,
                    selected = material.angleDegrees == angle,
                    enabled = enabled,
                    onClick = { controller.selectMaterial(material.copy(angleDegrees = angle)) },
                )
            }
        }
        CardFaceSwatchRow(
            title = "光色",
            options = CARD_FACE_TINT_OPTIONS,
            selectedArgb = material.tintArgb,
            enabled = enabled,
            onSelect = { argb -> controller.selectMaterial(material.copy(tintArgb = argb)) },
        )
    }
}

@Composable
private fun CardFaceSwatchRow(
    title: String,
    options: List<CardFaceColorOption>,
    selectedArgb: Long,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = colors.muted, fontSize = 11.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                val selected = opaqueArgb(selectedArgb) == opaqueArgb(option.argb)
                Box(
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(option.argb))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) colors.accent else colors.line2,
                                shape = CircleShape,
                            ).clickable(enabled = enabled, role = Role.Button, onClickLabel = option.label) {
                                onSelect(option.argb)
                            }.alpha(if (enabled) 1f else 0.4f)
                            .semantics { contentDescription = option.label },
                )
            }
        }
    }
}
