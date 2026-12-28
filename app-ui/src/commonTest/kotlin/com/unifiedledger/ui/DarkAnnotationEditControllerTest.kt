package com.unifiedledger.ui

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DarkAnnotationEditController
import com.unifiedledger.ui.shell.DarkAnnotationUpdateOutcome
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantGateway
import com.unifiedledger.ui.shell.DarkTransactionAnnotation
import com.unifiedledger.ui.shell.DarkTransactionAnnotationResult
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkAnnotationFailureMessage
import com.unifiedledger.ui.shell.darkAnnotationMerchantLabel
import com.unifiedledger.ui.shell.darkAnnotationTagLabel
import com.unifiedledger.ui.shell.darkAnnotationVisibleMerchants
import com.unifiedledger.ui.shell.darkAnnotationVisibleTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkAnnotationEditControllerTest {
    private val transactionId = darkTagMerchantTransactionId
    private val versionId = darkTagMerchantVersionId

    private fun baseCatalog(): DarkTagMerchantCatalog = darkTagMerchantBaseCatalog()

    // ---- annotation edit controller ----

    private fun seedAnnotation(gateway: FakeDarkTagMerchantGateway) {
        gateway.seedAnnotation(
            DarkTransactionAnnotation(
                transactionId = transactionId,
                tagIds = setOf(TagId("tag-off")),
                merchantId = MerchantId("m-off"),
                annotationRevision = 2L,
                currentVersionId = versionId,
                retainedTagIds = setOf(TagId("tag-off")),
                retainedMerchantId = MerchantId("m-off"),
            ),
        )
    }

    @Test
    fun editLoadsAnnotationAndCatalogWithRetainedInactiveAssociation() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            assertTrue(controller.load(transactionId))
            val annotation = controller.annotation!!
            assertEquals(2L, annotation.annotationRevision)
            assertEquals(versionId, annotation.currentVersionId)
            assertEquals(setOf(TagId("tag-off")), annotation.retainedTagIds)
            assertEquals(MerchantId("m-off"), annotation.retainedMerchantId)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            val catalog = controller.catalog!!
            val visibleTags = darkAnnotationVisibleTags(catalog, annotation.retainedTagIds)
            assertEquals(setOf("tag-existing", "tag-off"), visibleTags.map { it.id }.toSet())
            assertTrue(visibleTags.none { it.tombstoned })
            val visibleMerchants = darkAnnotationVisibleMerchants(catalog, annotation.retainedMerchantId)
            assertEquals(setOf("m-existing", "m-off"), visibleMerchants.map { it.id }.toSet())

            val inactiveTag = catalog.tags.first { it.id == "tag-off" }
            assertEquals("停用标签（已停用）", darkAnnotationTagLabel(inactiveTag))
            assertEquals("日常", darkAnnotationTagLabel(catalog.tags.first { it.id == "tag-existing" }))
            assertEquals("停用商家（已停用）", darkAnnotationMerchantLabel(catalog.merchants.first { it.id == "m-off" }))
        }

    @Test
    fun editKeepsRetainedInactiveButRejectsNewlySelectingDeactivatedItems() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)

            controller.toggleTag(TagId("tag-active-missing"))
            assertTrue(controller.feedbackIsError)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)

            // New selection of a deactivated tag is disallowed in the controller and leaves selection unchanged.
            controller.clearFeedback()
            controller.toggleTag(TagId("tag-off-2"))
            assertTrue(controller.feedbackIsError)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已停用"))
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)

            // New selection of a deactivated merchant is disallowed too.
            controller.clearFeedback()
            controller.selectMerchant(MerchantId("m-off-2"))
            assertTrue(controller.feedbackIsError)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            // Retained inactive tag can be kept; an active tag/merchant can be selected.
            controller.toggleTag(TagId("tag-existing"))
            controller.selectMerchant(MerchantId("m-existing"))
            assertEquals(setOf(TagId("tag-off"), TagId("tag-existing")), controller.selectedTagIds)
            assertEquals(MerchantId("m-existing"), controller.selectedMerchantId)

            val result = controller.submit()
            val accepted = assertIs<DarkAnnotationUpdateOutcome.Accepted>(result)
            assertEquals(3L, accepted.newAnnotationRevision)
            val request = gateway.updateRequests.single()
            assertEquals(transactionId, request.transactionId)
            assertEquals(setOf(TagId("tag-off"), TagId("tag-existing")), request.tagIds)
            assertEquals(MerchantId("m-existing"), request.merchantId)
            assertEquals(2L, request.expectedAnnotationRevision)
            assertEquals(versionId, request.expectedCurrentVersionId)
            assertEquals(setOf(TagId("tag-off")), request.retainedTagIds)
            assertEquals(MerchantId("m-off"), request.retainedMerchantId)
            assertEquals(3L, controller.annotation?.annotationRevision)
            assertTrue(!controller.feedbackIsError)

            // The gateway itself rejects a newly selected deactivated tag/merchant not in the retained set.
            val rejectedTag =
                gateway.updateTransactionAnnotation(
                    transactionId = transactionId,
                    tagIds = setOf(TagId("tag-off-2")),
                    merchantId = null,
                    expectedAnnotationRevision = 3L,
                    expectedCurrentVersionId = versionId,
                    retainedTagIds = setOf(TagId("tag-off")),
                    retainedMerchantId = MerchantId("m-off"),
                )
            assertEquals(
                AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE,
                assertIs<DarkAnnotationUpdateOutcome.Rejected>(rejectedTag).failureCode,
            )
            val rejectedMerchant =
                gateway.updateTransactionAnnotation(
                    transactionId = transactionId,
                    tagIds = emptySet(),
                    merchantId = MerchantId("m-off-2"),
                    expectedAnnotationRevision = 3L,
                    expectedCurrentVersionId = versionId,
                    retainedTagIds = setOf(TagId("tag-off")),
                    retainedMerchantId = MerchantId("m-off"),
                )
            assertEquals(
                AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE,
                assertIs<DarkAnnotationUpdateOutcome.Rejected>(rejectedMerchant).failureCode,
            )
        }

    @Test
    fun editRevisionAndVersionConflictsReloadAndPromptRetry() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))
            val loadsBefore = gateway.annotationLoads to gateway.catalogLoads

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Conflict(
                    AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT),
                )
            val revisionConflict = assertIs<DarkAnnotationUpdateOutcome.Conflict>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT, revisionConflict.failureCode)
            assertEquals(loadsBefore.first + 1, gateway.annotationLoads)
            assertEquals(loadsBefore.second + 1, gateway.catalogLoads)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))
            assertTrue(controller.feedbackMessage.orEmpty().contains("重试"))
            assertTrue(controller.feedbackIsError)
            // The reload reset the pending selection to the freshly loaded snapshot.
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
            assertEquals(MerchantId("m-off"), controller.selectedMerchantId)

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Conflict(
                    AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT),
                )
            controller.toggleTag(TagId("tag-existing"))
            val versionConflict = assertIs<DarkAnnotationUpdateOutcome.Conflict>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT, versionConflict.failureCode)
            assertEquals(loadsBefore.first + 2, gateway.annotationLoads)
            assertEquals(loadsBefore.second + 2, gateway.catalogLoads)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))

            gateway.updateResultOverride = null
            controller.toggleTag(TagId("tag-existing"))
            val retried = assertIs<DarkAnnotationUpdateOutcome.Accepted>(controller.submit())
            assertEquals(3L, retried.newAnnotationRevision)
            assertEquals(3, gateway.updateRequests.size)
            assertEquals(2L, gateway.updateRequests.last().expectedAnnotationRevision)
        }

    @Test
    fun editRejectedOutcomeSurfacesMessageWithoutReload() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            val loadsBefore = gateway.annotationLoads to gateway.catalogLoads

            gateway.updateResultOverride =
                DarkAnnotationUpdateOutcome.Rejected(
                    AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE),
                )
            val rejected = assertIs<DarkAnnotationUpdateOutcome.Rejected>(controller.submit())
            assertEquals(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE, rejected.failureCode)
            assertTrue(controller.feedbackIsError)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已停用"))
            assertEquals(loadsBefore, gateway.annotationLoads to gateway.catalogLoads)
            assertEquals(setOf(TagId("tag-off")), controller.selectedTagIds)
        }

    @Test
    fun editFailsClosedWhenUnwiredOrReadsUnavailable() =
        runBlocking<Unit> {
            val unwired = DarkAnnotationEditController(null)
            assertTrue(!unwired.load(transactionId))
            assertNull(unwired.annotation)
            assertNull(unwired.catalog)
            assertEquals("当前暂不支持修改标签与商家", unwired.loadError)

            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            gateway.annotationAvailable = false
            val controller = DarkAnnotationEditController(gateway)
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertNull(controller.catalog)

            gateway.annotationAvailable = true
            gateway.annotationLoadError = "交易读取失败"
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertEquals("交易读取失败", controller.loadError)

            gateway.annotationLoadError = null
            gateway.catalogLoadError = "目录读取失败"
            assertTrue(!controller.load(transactionId))
            assertNull(controller.annotation)
            assertNull(controller.catalog)
            assertEquals("目录读取失败", controller.loadError)
        }

    @Test
    fun editRethrowsCancellationOnLoadAndSubmit() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(gateway)
            val loadToken = CancellationException("annot-load-cancel")
            val cancellingLoad =
                object : DarkTagMerchantGateway by gateway {
                    override suspend fun loadTransactionAnnotation(
                        transactionId: TransactionId,
                    ): DarkTransactionAnnotationResult = throw loadToken
                }
            val loadController = DarkAnnotationEditController(cancellingLoad)
            val loadError = assertFailsWith<CancellationException> { loadController.load(transactionId) }
            assertSame(loadToken, loadError)
            assertTrue(!loadController.loading)

            val controller = DarkAnnotationEditController(gateway)
            controller.load(transactionId)
            val submitToken = CancellationException("annot-submit-cancel")
            val cancellingUpdate =
                object : DarkTagMerchantGateway by gateway {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                        originalAmountInfo: OriginalAmountInfo?,
                    ): DarkAnnotationUpdateOutcome = throw submitToken
                }
            val submitController = DarkAnnotationEditController(cancellingUpdate)
            submitController.load(transactionId)
            val submitError = assertFailsWith<CancellationException> { submitController.submit() }
            assertSame(submitToken, submitError)
            assertTrue(!submitController.submitting)
        }

    @Test
    fun annotationSelectionFiltersTombstonedItemsAndKeepsRetainedOnlyItems() {
        val catalog = baseCatalog()
        val retained = setOf(TagId("tag-off"), TagId("tag-missing"))
        val visibleTags = darkAnnotationVisibleTags(catalog, retained)
        assertEquals(setOf("tag-existing", "tag-off"), visibleTags.map { it.id }.toSet())
        assertTrue(visibleTags.none { it.tombstoned })
        val visibleMerchants = darkAnnotationVisibleMerchants(catalog, MerchantId("m-off"))
        assertEquals(setOf("m-existing", "m-off"), visibleMerchants.map { it.id }.toSet())
        assertTrue(visibleMerchants.none { it.id == "m-off-2" })
    }

    // ---- overlapping cursor pages / write dismissal guards ----

    @Test
    fun annotationEditBlocksDismissWhileSubmitIsInFlight() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(base)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                        originalAmountInfo: OriginalAmountInfo?,
                    ): DarkAnnotationUpdateOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.updateTransactionAnnotation(
                            transactionId = transactionId,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            expectedAnnotationRevision = expectedAnnotationRevision,
                            expectedCurrentVersionId = expectedCurrentVersionId,
                            retainedTagIds = retainedTagIds,
                            retainedMerchantId = retainedMerchantId,
                            originalAmountInfo = originalAmountInfo,
                        )
                    }
                }
            val controller = DarkAnnotationEditController(gated)
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))
            assertTrue(controller.canDismiss)

            val pending = async(Dispatchers.Unconfined) { controller.submit() }
            started.await()
            assertFalse(controller.canDismiss)
            assertNull(controller.submit())
            gate.complete(Unit)
            assertIs<DarkAnnotationUpdateOutcome.Accepted>(pending.await())
            assertTrue(controller.canDismiss)
        }

    @Test
    fun annotationSubmittingCallbackFiresSynchronouslyAroundSuspension() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            seedAnnotation(base)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun updateTransactionAnnotation(
                        transactionId: TransactionId,
                        tagIds: Set<TagId>,
                        merchantId: MerchantId?,
                        expectedAnnotationRevision: Long,
                        expectedCurrentVersionId: TransactionVersionId,
                        retainedTagIds: Set<TagId>,
                        retainedMerchantId: MerchantId?,
                        originalAmountInfo: OriginalAmountInfo?,
                    ): DarkAnnotationUpdateOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.updateTransactionAnnotation(
                            transactionId = transactionId,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            expectedAnnotationRevision = expectedAnnotationRevision,
                            expectedCurrentVersionId = expectedCurrentVersionId,
                            retainedTagIds = retainedTagIds,
                            retainedMerchantId = retainedMerchantId,
                            originalAmountInfo = originalAmountInfo,
                        )
                    }
                }
            val events = mutableListOf<Boolean>()
            val controller = DarkAnnotationEditController(gated, onSubmittingChanged = { events += it })
            controller.load(transactionId)
            controller.toggleTag(TagId("tag-existing"))

            val pending = async(Dispatchers.Unconfined) { controller.submit() }
            started.await()
            assertEquals(listOf(true), events)
            assertTrue(controller.submitting)
            assertFalse(controller.canDismiss)

            gate.complete(Unit)
            assertIs<DarkAnnotationUpdateOutcome.Accepted>(pending.await())
            assertEquals(listOf(true, false), events)
            assertTrue(controller.canDismiss)
        }
}
