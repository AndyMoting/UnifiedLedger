package com.unifiedledger.ui

import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.ui.shell.DarkCounterpartyCommandOutcome
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantCatalogResult
import com.unifiedledger.ui.shell.DarkTagMerchantCommandOutcome
import com.unifiedledger.ui.shell.DarkTagMerchantGateway
import com.unifiedledger.ui.shell.DarkTagMerchantManagerController
import com.unifiedledger.ui.shell.DarkTagMerchantManagerTab
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkManagerSupportsDelete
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

class DarkTagMerchantManagerControllerTest {
    private fun baseCatalog(): DarkTagMerchantCatalog = darkTagMerchantBaseCatalog()

    // ---- manager controller ----

    @Test
    fun managerLoadsCatalogAndFailsClosedWhenUnavailable() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            assertIs<DarkTagMerchantCatalogResult.Loaded>(controller.load())
            assertEquals(baseCatalog(), controller.catalog)
            assertNull(controller.loadError)

            gateway.catalogAvailable = false
            assertEquals(
                DarkTagMerchantCatalogResult.Unavailable(com.unifiedledger.ui.shell.DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE),
                controller.load(),
            )
            assertNull(controller.catalog)
            assertTrue(controller.loadError != null)

            gateway.catalogAvailable = true
            gateway.catalogLoadError = "读取失败"
            assertEquals(DarkTagMerchantCatalogResult.Unavailable("读取失败"), controller.load())
            assertNull(controller.catalog)
            assertEquals("读取失败", controller.loadError)

            val unwired = DarkTagMerchantManagerController(null)
            assertIs<DarkTagMerchantCatalogResult.Unavailable>(unwired.load())
            assertNull(unwired.catalog)
            assertEquals("当前暂不支持标签与商家管理", unwired.loadError)
        }

    @Test
    fun managerCreateRenameToggleAndTombstoneDeleteHonorsCasAndReferences() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()
            val loadsAfterLoad = gateway.catalogLoads

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.createTag("  新标签  "))
            assertTrue(controller.feedbackMessage == "已保存" && !controller.feedbackIsError)
            assertEquals(loadsAfterLoad + 1, gateway.catalogLoads)
            val created = controller.catalog!!.tags.first { it.name == "新标签" }
            assertTrue(created.active && !created.tombstoned)

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.renameItem(created, "重命名标签"))
            val renamed = controller.catalog!!.tags.first { it.id == created.id }
            assertEquals("重命名标签", renamed.name)
            assertEquals(created.revision + 1, renamed.revision)

            val loadsBeforeConflict = gateway.catalogLoads
            val stale = controller.renameItem(created, "过期修改")
            val conflict = assertIs<DarkTagMerchantCommandOutcome.Conflict>(stale)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT, conflict.failureCode)
            assertTrue(controller.feedbackMessage.orEmpty().contains("已刷新"))
            assertTrue(controller.feedbackMessage.orEmpty().contains("重试"))
            assertTrue(controller.feedbackIsError)
            assertEquals(loadsBeforeConflict + 1, gateway.catalogLoads)

            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.setItemActive(renamed, false))
            val disabled = controller.catalog!!.tags.first { it.id == created.id }
            assertTrue(!disabled.active && !disabled.tombstoned)

            gateway.referencedCatalogItemIds = setOf(created.id)
            val referenced = controller.deleteItem(disabled)
            val rejected = assertIs<DarkTagMerchantCommandOutcome.Rejected>(referenced)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_HAS_REFERENCES, rejected.failureCode)
            assertEquals("已有交易引用，不能删除，请改用停用", rejected.message)
            assertTrue(controller.feedbackIsError)
            assertTrue(
                !controller.catalog!!
                    .tags
                    .first { it.id == created.id }
                    .tombstoned,
            )

            gateway.referencedCatalogItemIds = emptySet()
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.deleteItem(disabled))
            val deleted = controller.catalog!!.tags.first { it.id == created.id }
            assertTrue(deleted.tombstoned && !deleted.active)
        }

    @Test
    fun managerCreateMerchantRejectsDuplicateNameAndSupportsDeleteCapability() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, controller.createMerchant("新商家"))
            val duplicate = controller.createMerchant("新商家")
            val rejected = assertIs<DarkTagMerchantCommandOutcome.Rejected>(duplicate)
            assertEquals(TagMerchantFailureCode.TAG_MERCHANT_NAME_CONFLICT, rejected.failureCode)
            assertTrue(rejected.message.contains("名称已存在"))
            assertTrue(controller.feedbackIsError)

            assertTrue(darkManagerSupportsDelete(DarkTagMerchantManagerTab.TAGS))
            assertTrue(darkManagerSupportsDelete(DarkTagMerchantManagerTab.MERCHANTS))
            assertTrue(!darkManagerSupportsDelete(DarkTagMerchantManagerTab.COUNTERPARTIES))
            assertTrue(darkManagerSupportsDelete(CatalogItemKind.TAG))
            assertTrue(darkManagerSupportsDelete(CatalogItemKind.MERCHANT))
            assertTrue(!darkManagerSupportsDelete(null))
        }

    @Test
    fun managerCounterpartyIsAppendOnlyAndNeverHardDeleted() =
        runBlocking<Unit> {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val controller = DarkTagMerchantManagerController(gateway)
            controller.load()

            val created = assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.createCounterparty("新往来"))
            val newItem = created.counterparty!!
            assertEquals("新往来", newItem.name)
            assertTrue(controller.catalog!!.counterparties.any { it.id == newItem.id })

            assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.renameCounterparty(newItem, "改名往来"))
            val renamed = controller.catalog!!.counterparties.first { it.id == newItem.id }
            assertEquals("改名往来", renamed.name)
            assertEquals("名称不能为空", assertIs<DarkCounterpartyCommandOutcome.Rejected>(controller.renameCounterparty(renamed, " ")).message)

            assertIs<DarkCounterpartyCommandOutcome.Accepted>(controller.setCounterpartyActive(renamed, false))
            val disabled = controller.catalog!!.counterparties.first { it.id == newItem.id }
            assertTrue(!disabled.active)
            // Append-only: no counterparty was removed or tombstoned.
            assertTrue(controller.catalog!!.counterparties.any { it.id == newItem.id && it.name == "改名往来" })
            assertEquals(2, controller.catalog!!.counterparties.size)

            gateway.counterpartyAvailable = false
            val unavailable = assertIs<DarkCounterpartyCommandOutcome.Unavailable>(controller.createCounterparty("x"))
            assertTrue(unavailable.message.contains("往来对象"))
        }

    @Test
    fun managerRethrowsCancellationAndClearsBusyFlag() =
        runBlocking<Unit> {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val loadToken = CancellationException("load-cancel")
            val cancellingLoad =
                object : DarkTagMerchantGateway by base {
                    override suspend fun loadCatalog(): DarkTagMerchantCatalogResult = throw loadToken
                }
            val loadController = DarkTagMerchantManagerController(cancellingLoad)
            val loadError = assertFailsWith<CancellationException> { loadController.load() }
            assertSame(loadToken, loadError)
            assertTrue(!loadController.loading)

            base.catalogAvailable = true
            val createToken = CancellationException("create-cancel")
            val cancellingCreate =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome = throw createToken
                }
            val createController = DarkTagMerchantManagerController(cancellingCreate)
            createController.load()
            val createError = assertFailsWith<CancellationException> { createController.createTag("取消") }
            assertSame(createToken, createError)
            assertTrue(!createController.busy)
        }

    @Test
    fun managerBlocksDismissWhileCatalogWriteIsInFlight() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.createCatalogItem(kind, name)
                    }
                }
            val controller = DarkTagMerchantManagerController(gated)
            controller.load()
            assertTrue(controller.canDismiss)

            val pending = async(Dispatchers.Unconfined) { controller.createTag("新标签") }
            started.await()
            assertFalse(controller.canDismiss)
            assertEquals(
                DarkTagMerchantCommandOutcome.Unavailable("正在处理，请稍候"),
                controller.createTag("另一个"),
            )
            gate.complete(Unit)
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, pending.await())
            assertTrue(controller.canDismiss)
        }

    @Test
    fun managerBusyCallbackFiresSynchronouslyAroundSuspension() =
        runBlocking {
            val base = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : DarkTagMerchantGateway by base {
                    override suspend fun createCatalogItem(
                        kind: CatalogItemKind,
                        name: String,
                    ): DarkTagMerchantCommandOutcome {
                        started.complete(Unit)
                        gate.await()
                        return base.createCatalogItem(kind, name)
                    }
                }
            val events = mutableListOf<Boolean>()
            val controller = DarkTagMerchantManagerController(gated, onBusyChanged = { events += it })
            controller.load()

            val pending = async(Dispatchers.Unconfined) { controller.createTag("新标签") }
            started.await()
            assertEquals(listOf(true), events)
            assertTrue(controller.busy)
            assertFalse(controller.canDismiss)

            gate.complete(Unit)
            assertEquals(DarkTagMerchantCommandOutcome.Accepted, pending.await())
            assertEquals(listOf(true, false), events)
            assertTrue(controller.canDismiss)
        }
}
