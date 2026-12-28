package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiTextField

internal enum class DarkDetailAnnotationField {
    TAGS,
    MERCHANT,
}

/**
 * Compact inline editor opened from the detail sheet's 「标签」 or 「商家」 row. It edits the
 * transaction annotation through the same gateway write contract as the full annotation sheet and
 * lets the user create a missing tag or merchant on the spot before saving.
 */
@Composable
internal fun DarkDetailAnnotationPickerDialog(
    field: DarkDetailAnnotationField,
    gateway: DarkTagMerchantGateway?,
    annotation: DarkTransactionAnnotation,
    catalog: DarkTagMerchantCatalog?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onReloadRequested: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    var localCatalog by remember { mutableStateOf(catalog) }
    var catalogLoading by remember { mutableStateOf(catalog == null) }
    var selectedTagIds by remember { mutableStateOf(annotation.tagIds) }
    var selectedMerchantId by remember { mutableStateOf(annotation.merchantId) }
    var nameInput by rememberSaveable(field.name) { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    LaunchedEffect(annotation.annotationRevision) {
        selectedTagIds = annotation.tagIds
        selectedMerchantId = annotation.merchantId
    }
    LaunchedEffect(catalog) {
        if (catalog != null) localCatalog = catalog
    }
    LaunchedEffect(gateway) {
        if (localCatalog != null) {
            catalogLoading = false
            return@LaunchedEffect
        }
        val active = gateway
        if (active == null || !active.catalogAvailable) {
            catalogLoading = false
            feedback = "当前暂不支持修改标签与商家"
            feedbackIsError = true
            return@LaunchedEffect
        }
        catalogLoading = true
        val result =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        catalogLoading = false
        when (result) {
            is DarkTagMerchantCatalogResult.Loaded -> localCatalog = result.catalog
            is DarkTagMerchantCatalogResult.Unavailable -> {
                feedback = result.message
                feedbackIsError = true
            }
            null -> {
                feedback = DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE
                feedbackIsError = true
            }
        }
    }

    val busy = submitting || creating
    val isTags = field == DarkDetailAnnotationField.TAGS
    val title = if (isTags) "编辑标签" else "编辑商家"
    val inputPlaceholder = if (isTags) "输入新标签名称" else "输入新商家名称"
    val addLabel = if (isTags) "添加标签" else "新建并关联"

    fun createAndSelect() {
        val name = nameInput.trim()
        if (name.isEmpty() || busy) return
        val active = gateway ?: return
        creating = true
        feedback = null
        feedbackIsError = false
        scope.launch {
            val kind = if (isTags) CatalogItemKind.TAG else CatalogItemKind.MERCHANT
            val outcome = darkCreateCatalogItemAction(active, kind, name)
            when (outcome) {
                DarkTagMerchantCommandOutcome.Accepted,
                DarkTagMerchantCommandOutcome.NoChange,
                -> {
                    val reloaded =
                        try {
                            active.loadCatalog()
                        } catch (cancelled: CancellationException) {
                            creating = false
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    if (reloaded is DarkTagMerchantCatalogResult.Loaded) {
                        localCatalog = reloaded.catalog
                        val item =
                            if (isTags) {
                                reloaded.catalog.tags.firstOrNull { it.name == name && !it.tombstoned }
                            } else {
                                reloaded.catalog.merchants.firstOrNull { it.name == name && !it.tombstoned }
                            }
                        if (item != null) {
                            if (isTags) {
                                selectedTagIds = selectedTagIds + TagId(item.id)
                            } else {
                                selectedMerchantId = MerchantId(item.id)
                            }
                            nameInput = ""
                            feedback = "已添加，点按保存生效"
                            feedbackIsError = false
                        } else {
                            feedback = "已创建，但未能找到该条目，请重试"
                            feedbackIsError = true
                        }
                    } else {
                        feedback = "已创建，但暂时读不到最新目录，请重试"
                        feedbackIsError = true
                    }
                }
                is DarkTagMerchantCommandOutcome.Rejected -> {
                    feedback = outcome.message
                    feedbackIsError = true
                }
                is DarkTagMerchantCommandOutcome.Conflict -> {
                    feedback = outcome.message
                    feedbackIsError = true
                }
                is DarkTagMerchantCommandOutcome.Unavailable -> {
                    feedback = outcome.message
                    feedbackIsError = true
                }
            }
            creating = false
        }
    }

    fun save() {
        if (busy) return
        val active = gateway ?: return
        submitting = true
        feedback = null
        feedbackIsError = false
        scope.launch {
            val outcome =
                darkSubmitAnnotationEditAction(
                    gateway = active,
                    transactionId = annotation.transactionId,
                    tagIds = selectedTagIds,
                    merchantId = selectedMerchantId,
                    expectedAnnotationRevision = annotation.annotationRevision,
                    expectedCurrentVersionId = annotation.currentVersionId,
                    retainedTagIds = annotation.retainedTagIds,
                    retainedMerchantId = annotation.retainedMerchantId,
                    // `annotation` is the version-gated snapshot loaded by the reader/store: after
                    // a financial correction the surviving revision's superseded original amount is
                    // already null, so a tag/merchant-only save never carries it into the corrected
                    // version's new annotation revision.
                    originalAmountInfo = annotation.originalAmountInfo,
                )
            submitting = false
            when (outcome) {
                is DarkAnnotationUpdateOutcome.Accepted,
                is DarkAnnotationUpdateOutcome.NoChange,
                -> onSaved()
                is DarkAnnotationUpdateOutcome.Rejected -> {
                    feedback = outcome.message
                    feedbackIsError = true
                }
                is DarkAnnotationUpdateOutcome.Conflict -> {
                    val conflict = outcome.failureCode
                    if (
                        conflict == AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT ||
                        conflict == AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT
                    ) {
                        feedback =
                            when (conflict) {
                                AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT -> "标签/商家已被修改，已刷新，请重试"
                                else -> "交易金额或明细已变更，已刷新，请重试"
                            }
                        feedbackIsError = true
                        onReloadRequested()
                    } else {
                        feedback = outcome.message
                        feedbackIsError = true
                    }
                }
                is DarkAnnotationUpdateOutcome.Unavailable -> {
                    feedback = outcome.message
                    feedbackIsError = true
                }
            }
        }
    }

    MochiDialog(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = title,
        actions =
            persistentListOf(
                MochiDialogAction(
                    label = "取消",
                    role = MochiDialogActionRole.Cancel,
                    enabled = !submitting && !creating,
                    onClick = { if (!busy) onDismiss() },
                ),
                MochiDialogAction(
                    label = if (submitting) "保存中…" else "保存",
                    role = MochiDialogActionRole.Primary,
                    enabled = !submitting && !creating,
                    onClick = { save() },
                ),
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isTags) "标签（可多选）" else "商家（单选）",
                color = colors.muted,
                style = DarkLedgerTheme.textStyles.titleSmall,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val currentCatalog = localCatalog
                if (currentCatalog == null) {
                    Text(
                        text = if (catalogLoading) "正在读取目录…" else "暂时读不到标签与商家目录",
                        color = colors.muted,
                        style = DarkLedgerTheme.textStyles.bodySmall,
                    )
                } else if (isTags) {
                    val visibleTags = darkAnnotationVisibleTags(currentCatalog, annotation.retainedTagIds)
                    if (visibleTags.isEmpty()) {
                        Text(
                            text = "还没有可选标签，输入名称新建一个吧。",
                            color = colors.muted,
                            style = DarkLedgerTheme.textStyles.bodySmall,
                        )
                    } else {
                        MochiChipGroup(
                            modifier = Modifier.fillMaxWidth(),
                            wrap = true,
                        ) {
                            visibleTags.forEach { item ->
                                val id = TagId(item.id)
                                MochiChip(
                                    label = darkAnnotationTagLabel(item),
                                    selected = id in selectedTagIds,
                                    enabled = !busy,
                                    showCheck = true,
                                    onClick = {
                                        selectedTagIds =
                                            if (id in selectedTagIds) selectedTagIds - id else selectedTagIds + id
                                        feedback = null
                                    },
                                )
                            }
                        }
                    }
                } else {
                    val visibleMerchants = darkAnnotationVisibleMerchants(currentCatalog, annotation.retainedMerchantId)
                    MochiChipGroup(
                        modifier = Modifier.fillMaxWidth(),
                        wrap = true,
                    ) {
                        MochiChip(
                            label = "不关联",
                            selected = selectedMerchantId == null,
                            enabled = !busy,
                            showCheck = true,
                            onClick = {
                                selectedMerchantId = null
                                feedback = null
                            },
                        )
                        visibleMerchants.forEach { item ->
                            val id = MerchantId(item.id)
                            MochiChip(
                                label = darkAnnotationMerchantLabel(item),
                                selected = selectedMerchantId == id,
                                enabled = !busy,
                                showCheck = true,
                                onClick = {
                                    selectedMerchantId = id
                                    feedback = null
                                },
                            )
                        }
                    }
                }
            }
            MochiTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = inputPlaceholder,
                enabled = !busy,
                singleLine = true,
                clearButton = true,
            )
            QuietPrimaryButton(
                text = if (creating) "添加中…" else addLabel,
                enabled = !busy && nameInput.isNotBlank(),
                onClick = { createAndSelect() },
                modifier = Modifier.fillMaxWidth(),
            )
            feedback?.let { message ->
                Text(
                    text = message,
                    color = if (feedbackIsError) colors.signalText else colors.ink2,
                    style = DarkLedgerTheme.textStyles.bodySmall,
                )
            }
        }
    }
}

/**
 * Compact inline category picker opened from the detail amount card or a swipe action. Selecting
 * only stages the choice; saving submits it through the same correction contract as the full form.
 */
@Composable
internal fun DarkDetailInlineCategoryPickerDialog(
    options: List<Pair<CategoryId, String>>,
    selectedId: CategoryId?,
    saving: Boolean,
    feedback: String?,
    feedbackIsError: Boolean,
    onSelect: (CategoryId) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    MochiDialog(
        visible = true,
        onDismissRequest = { if (!saving) onDismiss() },
        title = "修改分类",
        actions =
            persistentListOf(
                MochiDialogAction(
                    label = "取消",
                    role = MochiDialogActionRole.Cancel,
                    enabled = !saving,
                    onClick = { if (!saving) onDismiss() },
                ),
                MochiDialogAction(
                    label = if (saving) "保存中…" else "保存",
                    role = MochiDialogActionRole.Primary,
                    enabled = !saving && selectedId != null,
                    onClick = { if (!saving) onSave() },
                ),
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (options.isEmpty()) {
                Text(
                    text = "暂无可选分类",
                    color = colors.muted,
                    style = DarkLedgerTheme.textStyles.bodySmall,
                )
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (id, label) ->
                        val isSelected = id == selectedId
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(if (isSelected) colors.accentSoft else colors.surface2)
                                    .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                                    .selectable(
                                        selected = isSelected,
                                        enabled = !saving,
                                        role = Role.RadioButton,
                                        onClick = { onSelect(id) },
                                    ).padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) colors.accentText else colors.ink2,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = DarkShellIcons.Check,
                                    contentDescription = null,
                                    tint = colors.accentText,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            feedback?.let { message ->
                Text(
                    text = message,
                    color = if (feedbackIsError) colors.signalText else colors.ink2,
                    style = DarkLedgerTheme.textStyles.bodySmall,
                )
            }
        }
    }
}
