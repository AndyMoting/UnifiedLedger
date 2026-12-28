package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal fun darkAnnotationTagLabel(item: DarkTagMerchantItem): String = if (item.active) item.name else "${item.name}（已停用）"

internal fun darkAnnotationMerchantLabel(item: DarkTagMerchantItem): String = if (item.active) item.name else "${item.name}（已停用）"

internal fun darkAnnotationVisibleTags(
    catalog: DarkTagMerchantCatalog,
    retainedTagIds: Set<TagId>,
): List<DarkTagMerchantItem> = catalog.tags.filter { !it.tombstoned && (it.active || TagId(it.id) in retainedTagIds) }

internal fun darkAnnotationVisibleMerchants(
    catalog: DarkTagMerchantCatalog,
    retainedMerchantId: MerchantId?,
): List<DarkTagMerchantItem> = catalog.merchants.filter { !it.tombstoned && (it.active || MerchantId(it.id) == retainedMerchantId) }

internal class DarkAnnotationEditController(
    private val gateway: DarkTagMerchantGateway?,
    private val onSubmittingChanged: ((Boolean) -> Unit)? = null,
) {
    var annotation by mutableStateOf<DarkTransactionAnnotation?>(null)
        private set
    var catalog by mutableStateOf<DarkTagMerchantCatalog?>(null)
        private set
    var selectedTagIds by mutableStateOf<Set<TagId>>(emptySet())
        private set
    var selectedMerchantId by mutableStateOf<MerchantId?>(null)
        private set
    var originalAmountText by mutableStateOf("")
    var originalCurrencyCode by mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_CURRENCY)
    var originalCurrencyPrecisionText by mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION)
    var settlementAmountText by mutableStateOf("")
    var settlementCurrencyCode by mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY)
    var settlementCurrencyPrecisionText by mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION)
    var channelText by mutableStateOf("")
    var quotedRateText by mutableStateOf("")
    var quotedRateDirectionText by mutableStateOf("")
    var originalSource by mutableStateOf(OriginalAmountSource.USER_ENTERED)
    var originalNoteText by mutableStateOf("")
    var referenceIdText by mutableStateOf("")
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var submitting by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<DarkAnnotationUpdateOutcome?>(null)
        private set
    var feedbackMessage by mutableStateOf<String?>(null)
        private set
    var feedbackIsError by mutableStateOf(false)
        private set
    private var loadedTransactionId: TransactionId? = null

    /** Dismissal is blocked while an annotation write is in flight. */
    val canDismiss: Boolean
        get() = !submitting

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChanged?.invoke(value)
    }

    suspend fun load(transactionId: TransactionId): Boolean {
        loadedTransactionId = transactionId
        loading = true
        loadError = null
        outcome = null
        feedbackMessage = null
        feedbackIsError = false
        seedOriginalAmountDraft(null)
        val active = gateway
        if (active == null || !active.annotationAvailable || !active.catalogAvailable) {
            loading = false
            annotation = null
            catalog = null
            loadError = "当前暂不支持修改标签与商家"
            return false
        }
        val annotationResult =
            try {
                active.loadTransactionAnnotation(transactionId)
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkTransactionAnnotationResult.Unavailable("读取标签与商家失败，请稍后再试")
            }
        val catalogResult =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            }
        loading = false
        if (
            annotationResult !is DarkTransactionAnnotationResult.Loaded ||
            catalogResult !is DarkTagMerchantCatalogResult.Loaded
        ) {
            annotation = null
            catalog = null
            loadError =
                (annotationResult as? DarkTransactionAnnotationResult.Unavailable)?.message
                    ?: (catalogResult as? DarkTagMerchantCatalogResult.Unavailable)?.message
                    ?: "读取标签与商家失败，请稍后再试"
            return false
        }
        annotation = annotationResult.annotation
        catalog = catalogResult.catalog
        selectedTagIds = annotationResult.annotation.tagIds
        selectedMerchantId = annotationResult.annotation.merchantId
        seedOriginalAmountDraft(annotationResult.annotation.originalAmountInfo)
        loadError = null
        return true
    }

    fun toggleTag(tagId: TagId) {
        if (selectedTagIds.contains(tagId)) {
            selectedTagIds = selectedTagIds - tagId
            return
        }
        val currentCatalog = catalog
        val item = currentCatalog?.tags?.firstOrNull { it.id == tagId.value }
        if (item == null) {
            feedbackMessage = "所选标签不存在，请刷新后重试"
            feedbackIsError = true
            return
        }
        if (item.tombstoned) {
            feedbackMessage = "所选标签已删除，请重新选择"
            feedbackIsError = true
            return
        }
        val retained = annotation?.retainedTagIds?.contains(tagId) == true
        if (!item.active && !retained) {
            feedbackMessage = "该标签已停用，不能新选"
            feedbackIsError = true
            return
        }
        feedbackMessage = null
        feedbackIsError = false
        selectedTagIds = selectedTagIds + tagId
    }

    fun selectMerchant(merchantId: MerchantId?) {
        if (merchantId == null) {
            selectedMerchantId = null
            feedbackMessage = null
            feedbackIsError = false
            return
        }
        val item = catalog?.merchants?.firstOrNull { it.id == merchantId.value }
        if (item == null) {
            feedbackMessage = "所选商家不存在，请刷新后重试"
            feedbackIsError = true
            return
        }
        if (item.tombstoned) {
            feedbackMessage = "所选商家已删除，请重新选择"
            feedbackIsError = true
            return
        }
        val retained = annotation?.retainedMerchantId == merchantId
        if (!item.active && !retained) {
            feedbackMessage = "该商家已停用，不能新选"
            feedbackIsError = true
            return
        }
        feedbackMessage = null
        feedbackIsError = false
        selectedMerchantId = merchantId
    }

    suspend fun submit(): DarkAnnotationUpdateOutcome? {
        val current = annotation ?: return null
        val active = gateway ?: return null
        if (submitting) return null
        val resolvedOriginalAmountInfo =
            when (val form = originalAmountFormResult()) {
                DarkOriginalAmountFormResult.Absent -> null
                is DarkOriginalAmountFormResult.Valid -> form.info
                is DarkOriginalAmountFormResult.Invalid -> {
                    val rejected =
                        DarkAnnotationUpdateOutcome.Rejected(
                            AnnotationFailureCode.ANNOTATION_ORIGINAL_AMOUNT_INVALID,
                            form.message,
                        )
                    outcome = rejected
                    feedbackMessage = form.message
                    feedbackIsError = true
                    return rejected
                }
            }
        updateSubmitting(true)
        outcome = null
        feedbackMessage = null
        feedbackIsError = false
        val result =
            try {
                active.updateTransactionAnnotation(
                    transactionId = current.transactionId,
                    tagIds = selectedTagIds,
                    merchantId = selectedMerchantId,
                    expectedAnnotationRevision = current.annotationRevision,
                    expectedCurrentVersionId = current.currentVersionId,
                    retainedTagIds = current.retainedTagIds,
                    retainedMerchantId = current.retainedMerchantId,
                    originalAmountInfo = resolvedOriginalAmountInfo,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkAnnotationUpdateOutcome.Unavailable("保存标签与商家失败，请稍后再试")
            } finally {
                updateSubmitting(false)
            }
        outcome = result
        when (result) {
            is DarkAnnotationUpdateOutcome.Accepted -> {
                annotation =
                    current.copy(
                        tagIds = selectedTagIds,
                        merchantId = selectedMerchantId,
                        annotationRevision = result.newAnnotationRevision,
                        retainedTagIds = selectedTagIds,
                        retainedMerchantId = selectedMerchantId,
                        originalAmountInfo = resolvedOriginalAmountInfo,
                    )
                seedOriginalAmountDraft(resolvedOriginalAmountInfo)
                feedbackMessage = "已保存"
                feedbackIsError = false
            }
            is DarkAnnotationUpdateOutcome.NoChange -> {
                annotation =
                    current.copy(
                        tagIds = selectedTagIds,
                        merchantId = selectedMerchantId,
                        annotationRevision = result.newAnnotationRevision,
                        retainedTagIds = selectedTagIds,
                        retainedMerchantId = selectedMerchantId,
                        originalAmountInfo = resolvedOriginalAmountInfo,
                    )
                seedOriginalAmountDraft(resolvedOriginalAmountInfo)
                feedbackMessage = "没有变化"
                feedbackIsError = false
            }
            is DarkAnnotationUpdateOutcome.Rejected -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
            is DarkAnnotationUpdateOutcome.Conflict -> {
                if (
                    result.failureCode == AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT ||
                    result.failureCode == AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT
                ) {
                    reloadAfterConflict(result.failureCode)
                    outcome = result
                } else {
                    feedbackMessage = result.message
                    feedbackIsError = true
                }
            }
            is DarkAnnotationUpdateOutcome.Unavailable -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
        }
        return result
    }

    fun clearFeedback() {
        feedbackMessage = null
        feedbackIsError = false
    }

    fun clearOriginalAmount() {
        seedOriginalAmountDraft(null)
        feedbackMessage = null
        feedbackIsError = false
    }

    internal fun originalAmountFormResult(): DarkOriginalAmountFormResult =
        darkOriginalAmountFormResult(
            originalAmountText = originalAmountText,
            originalCurrencyCode = originalCurrencyCode,
            originalCurrencyPrecisionText = originalCurrencyPrecisionText,
            settlementAmountText = settlementAmountText,
            settlementCurrencyCode = settlementCurrencyCode,
            settlementCurrencyPrecisionText = settlementCurrencyPrecisionText,
            channel = channelText,
            quotedRateText = quotedRateText,
            quotedRateDirection = quotedRateDirectionText,
            source = originalSource,
            note = originalNoteText,
            referenceId = referenceIdText,
        )

    private fun seedOriginalAmountDraft(info: OriginalAmountInfo?) {
        originalAmountText = info?.originalAmount?.let(::darkMoneyInputText).orEmpty()
        originalCurrencyCode = info?.originalAmount?.currency?.code ?: DARK_ORIGINAL_AMOUNT_DEFAULT_CURRENCY
        originalCurrencyPrecisionText =
            info
                ?.originalAmount
                ?.currency
                ?.precision
                ?.toString() ?: DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION
        settlementAmountText =
            info?.sourceReportedSettlementAmount?.let(::darkMoneyInputText).orEmpty()
        settlementCurrencyCode =
            info?.sourceReportedSettlementAmount?.currency?.code ?: DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY
        settlementCurrencyPrecisionText =
            info
                ?.sourceReportedSettlementAmount
                ?.currency
                ?.precision
                ?.toString() ?: DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION
        channelText = info?.channel.orEmpty()
        quotedRateText = info?.quotedRate?.toExactString().orEmpty()
        quotedRateDirectionText = info?.quotedRateDirection.orEmpty()
        originalSource = info?.source ?: OriginalAmountSource.USER_ENTERED
        originalNoteText = info?.note.orEmpty()
        referenceIdText = info?.referenceId.orEmpty()
    }

    private suspend fun reloadAfterConflict(code: AnnotationFailureCode) {
        val transactionId = loadedTransactionId ?: annotation?.transactionId ?: return
        load(transactionId)
        feedbackMessage =
            when (code) {
                AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT -> "标签/商家已被修改，已刷新，请重试"
                AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT -> "交易金额或明细已变更，已刷新，请重试"
                else -> "${darkAnnotationFailureMessage(code)}，已刷新，请重试"
            }
        feedbackIsError = true
    }
}

@Composable
internal fun DarkAnnotationEditSheet(
    gateway: DarkTagMerchantGateway?,
    transactionId: TransactionId,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    onSubmittingChange: (Boolean) -> Unit = {},
    onBusyChanged: (Boolean) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val latestOnSubmittingChange = rememberUpdatedState(onSubmittingChange)
    val latestOnBusyChanged = rememberUpdatedState(onBusyChanged)
    val controller =
        remember(gateway, transactionId) {
            DarkAnnotationEditController(
                gateway = gateway,
                onSubmittingChanged = { busy ->
                    latestOnSubmittingChange.value(busy)
                    latestOnBusyChanged.value(busy)
                },
            )
        }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        onDispose {
            latestOnSubmittingChange.value(false)
            latestOnBusyChanged.value(false)
        }
    }
    LaunchedEffect(gateway, transactionId, reloadKey) {
        controller.load(transactionId)
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.surface2)
                        .border(1.dp, colors.line2, CircleShape)
                        .clickable(
                            enabled = controller.canDismiss,
                            role = Role.Button,
                            onClick = { if (controller.canDismiss) onDismiss() },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = DarkShellIcons.Close,
                    contentDescription = "关闭",
                    tint = if (controller.canDismiss) colors.ink else colors.faint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "标签与商家",
                color = colors.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val annotation = controller.annotation
        val catalog = controller.catalog
        when {
            annotation != null && catalog != null -> {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "本次选择会替换该交易的标签与商家，不影响金额与余额。",
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                        controller.feedbackMessage?.let { message ->
                            Text(
                                text = message,
                                color = if (controller.feedbackIsError) colors.signal else colors.ink2,
                                fontSize = 12.sp,
                            )
                        }
                        val originalError =
                            (controller.originalAmountFormResult() as? DarkOriginalAmountFormResult.Invalid)?.message
                        DarkOriginalAmountFormFields(
                            originalAmountText = controller.originalAmountText,
                            onOriginalAmountChange = { controller.originalAmountText = it },
                            originalCurrencyCode = controller.originalCurrencyCode,
                            onOriginalCurrencyCodeChange = { controller.originalCurrencyCode = it },
                            originalCurrencyPrecisionText = controller.originalCurrencyPrecisionText,
                            onOriginalCurrencyPrecisionChange = { controller.originalCurrencyPrecisionText = it },
                            settlementAmountText = controller.settlementAmountText,
                            onSettlementAmountChange = { controller.settlementAmountText = it },
                            settlementCurrencyCode = controller.settlementCurrencyCode,
                            onSettlementCurrencyCodeChange = { controller.settlementCurrencyCode = it },
                            settlementCurrencyPrecisionText = controller.settlementCurrencyPrecisionText,
                            onSettlementCurrencyPrecisionChange = { controller.settlementCurrencyPrecisionText = it },
                            channel = controller.channelText,
                            onChannelChange = { controller.channelText = it },
                            quotedRateText = controller.quotedRateText,
                            onQuotedRateChange = { controller.quotedRateText = it },
                            quotedRateDirection = controller.quotedRateDirectionText,
                            onQuotedRateDirectionChange = { controller.quotedRateDirectionText = it },
                            source = controller.originalSource,
                            onSourceChange = { controller.originalSource = it },
                            note = controller.originalNoteText,
                            onNoteChange = { controller.originalNoteText = it },
                            referenceId = controller.referenceIdText,
                            onReferenceIdChange = { controller.referenceIdText = it },
                            enabled = !controller.submitting,
                            onClear = { controller.clearOriginalAmount() },
                            error = originalError,
                        )
                        Text(
                            text = "标签（选填，可多选）",
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val visibleTags = darkAnnotationVisibleTags(catalog, annotation.retainedTagIds)
                        if (visibleTags.isEmpty()) {
                            Text(
                                text = "当前没有可选的标签。",
                                color = colors.muted,
                                fontSize = 12.sp,
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(visibleTags, key = { it.id }) { item ->
                                    val id = TagId(item.id)
                                    DarkChip(
                                        text = darkAnnotationTagLabel(item),
                                        selected = id in controller.selectedTagIds,
                                        enabled = !controller.submitting,
                                        onClick = { controller.toggleTag(id) },
                                    )
                                }
                            }
                        }
                        Text(
                            text = "商家（选填，最多一个）",
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val visibleMerchants =
                            darkAnnotationVisibleMerchants(catalog, annotation.retainedMerchantId)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item(key = "none") {
                                DarkChip(
                                    text = "不关联",
                                    selected = controller.selectedMerchantId == null,
                                    enabled = !controller.submitting,
                                    onClick = { controller.selectMerchant(null) },
                                )
                            }
                            items(visibleMerchants, key = { it.id }) { item ->
                                val id = MerchantId(item.id)
                                DarkChip(
                                    text = darkAnnotationMerchantLabel(item),
                                    selected = controller.selectedMerchantId == id,
                                    enabled = !controller.submitting,
                                    onClick = { controller.selectMerchant(id) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "取消",
                                enabled = controller.canDismiss,
                                onClick = { if (controller.canDismiss) onDismiss() },
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkPrimaryButton(
                                text = if (controller.submitting) "提交中…" else "确认修改",
                                enabled = !controller.submitting,
                                onClick = {
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        val result = controller.submit()
                                        if (
                                            result is DarkAnnotationUpdateOutcome.Accepted ||
                                            result is DarkAnnotationUpdateOutcome.NoChange
                                        ) {
                                            onSaved()
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            controller.loading ->
                DarkAnnotationNotice(
                    text = "正在读取标签与商家…",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            else ->
                DarkAnnotationError(
                    message = controller.loadError ?: "暂时无法读取标签与商家",
                    onRetry = { scope.launch { controller.load(transactionId) } },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
        }
    }
}

@Composable
private fun DarkAnnotationNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = DarkLedgerTheme.colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkAnnotationError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkSecondaryButton(
            text = "重试",
            enabled = true,
            onClick = onRetry,
            modifier = Modifier.width(120.dp),
        )
    }
}
