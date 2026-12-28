package com.unifiedledger.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.CardFaceCommitOutcome
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardImageStore
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.CARD_FACE_EDITOR_TABS
import com.unifiedledger.ui.shell.CARD_FACE_INTENSITY_OPTIONS
import com.unifiedledger.ui.shell.CARD_FACE_TINT_OPTIONS
import com.unifiedledger.ui.shell.CardFaceDraftController
import com.unifiedledger.ui.shell.CardFaceIcon
import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageCropAnchor
import com.unifiedledger.ui.shell.CardFaceImageImportResult
import com.unifiedledger.ui.shell.CardMaterialKind
import com.unifiedledger.ui.shell.FaceSaveResult
import com.unifiedledger.ui.shell.MaterialSpec
import com.unifiedledger.ui.shell.autoAccountCardFace
import com.unifiedledger.ui.shell.encodeAccountCardFace
import com.unifiedledger.ui.shell.resolveAccountCardFace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeCardImageStore(
    override val available: Boolean = true,
) : AccountCardImageStore {
    private val readableIds = mutableSetOf<String>()
    private val corruptIds = mutableSetOf<String>()
    private val crops = mutableMapOf<String, CardFaceImageCrop>()
    val deletedIds = mutableListOf<String>()
    val verifyCalls = mutableListOf<String>()
    var verifyGate: CompletableDeferred<Unit>? = null
    val verifyStarted = CompletableDeferred<Unit>()
    val verifyFinished = CompletableDeferred<Unit>()
    var isReadableCalls: Int = 0
        private set
    var pickResult: CardFaceImageImportResult = CardFaceImageImportResult.Unavailable
    var recropResult: CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    fun markReadable(assetId: String) {
        readableIds += assetId
    }

    fun markUnreadable(assetId: String) {
        readableIds -= assetId
    }

    /** Header check says readable, but the full decode rejects the corrupt payload. */
    fun markCorruptWithValidHeader(assetId: String) {
        readableIds += assetId
        corruptIds += assetId
    }

    fun markCrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ) {
        crops[assetId] = crop.normalized()
    }

    override suspend fun pickAndImport(crop: CardFaceImageCrop): CardFaceImageImportResult = pickResult

    override suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult {
        val result = recropResult
        if (result is CardFaceImageImportResult.Imported) {
            markCrop(result.assetId, crop)
        }
        return result
    }

    override fun isReadable(assetId: String): Boolean {
        isReadableCalls += 1
        return available && assetId in readableIds
    }

    override suspend fun verifyCandidate(assetId: String): Boolean {
        verifyCalls += assetId
        verifyStarted.complete(Unit)
        try {
            verifyGate?.await()
            return available && assetId in readableIds && assetId !in corruptIds
        } finally {
            verifyFinished.complete(Unit)
        }
    }

    override suspend fun loadImage(assetId: String): ImageBitmap? = null

    override fun cropMetadata(assetId: String): CardFaceImageCrop? = crops[assetId]

    override fun delete(assetId: String) {
        deletedIds += assetId
        readableIds -= assetId
        corruptIds -= assetId
        crops -= assetId
    }
}

private class SwitchableCardFacePreferences(
    private val delegate: InMemoryAppearancePreferences = InMemoryAppearancePreferences(),
) : AppearancePreferences by delegate {
    var failCommit: Boolean = false
    var ignoreWrites: Boolean = false
    var commitOutcomeOverride: CardFaceCommitOutcome? = null

    override fun setAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): Boolean {
        if (failCommit) return false
        if (ignoreWrites) return true
        return delegate.setAccountCardFace(ledgerId, accountId, encoded)
    }

    override fun commitAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): CardFaceCommitOutcome {
        commitOutcomeOverride?.let { outcome ->
            if (outcome == CardFaceCommitOutcome.ConfirmedSuccess && !failCommit && !ignoreWrites) {
                delegate.setAccountCardFace(ledgerId, accountId, encoded)
            }
            return outcome
        }
        if (failCommit) return CardFaceCommitOutcome.ConfirmedRolledBack
        return if (setAccountCardFace(ledgerId, accountId, encoded)) {
            CardFaceCommitOutcome.ConfirmedSuccess
        } else {
            CardFaceCommitOutcome.ConfirmedRolledBack
        }
    }

    fun raw(
        ledgerId: String,
        accountId: String,
    ): String? = delegate.accountCardFace(ledgerId, accountId)

    fun seed(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): Boolean = delegate.setAccountCardFace(ledgerId, accountId, encoded)
}

/** FaceDraft editor vectors: cancel, restore-default, commit failure, restart, isolation, fallback. */
class CardFaceEditorDraftTest {
    private val savedFace =
        AccountCardFace(
            primaryArgb = 0xFFC8161DL,
            secondaryArgb = 0xFF8E0E14L,
            texture = AccountCardTexture.RINGS,
            presetId = "cmb",
            isCreditDarkened = false,
            icon = CardFaceIcon.BANK,
            imageAssetId = "cf_saved_asset_01",
            material = MaterialSpec(CardMaterialKind.BRUSHED, 45, 80, 0xFFFFD7A3L),
        )

    @Test
    fun cancelDiscardsDraftAndReclaimsOnlyPendingImportedAssets() {
        val preferences = InMemoryAppearancePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markReadable("cf_new_asset_01")
        val controller =
            CardFaceDraftController(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                ledgerId = "ledger-a",
                accountId = "acc-1",
                preferences = preferences,
                imageStore = store,
            )
        assertEquals(savedFace, controller.draft.face)
        assertFalse(controller.hasUnsavedChanges)
        controller.selectTexture(AccountCardTexture.DOTS)
        controller.selectMaterial(MaterialSpec(CardMaterialKind.HOLO, 315, 100, 0xFFFFCFE0L))
        assertTrue(controller.hasUnsavedChanges)
        assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
        assertEquals("cf_new_asset_01", controller.draft.face.imageAssetId)
        assertEquals(setOf("cf_new_asset_01"), controller.pendingAssets)
        controller.cancel()
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(savedFace, controller.draft.face)
        assertEquals(listOf("cf_new_asset_01"), store.deletedIds)
        assertTrue(store.isReadable("cf_saved_asset_01"))
        assertFalse(store.isReadable("cf_new_asset_01"))
        assertTrue(controller.pendingAssets.isEmpty())
        assertFalse(controller.hasUnsavedChanges)
    }

    @Test
    fun restoreDefaultUpdatesDraftOnlyAndRequiresExplicitSave() {
        val preferences = InMemoryAppearancePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        val controller =
            CardFaceDraftController(
                accountName = "招商银行",
                accountKind = AccountKind.ASSET,
                ledgerId = "ledger-a",
                accountId = "acc-1",
                preferences = preferences,
                imageStore = store,
            )
        val autoFace = autoAccountCardFace("招商银行", AccountKind.ASSET)
        controller.restoreDefault()
        assertEquals(autoFace, controller.draft.face)
        assertTrue(controller.hasUnsavedChanges)
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertTrue(store.deletedIds.isEmpty())
        controller.cancel()
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(savedFace, controller.draft.face)
        assertTrue(store.isReadable("cf_saved_asset_01"))
        controller.restoreDefault()
        val saveResult = runBlocking { controller.save() }
        assertTrue(saveResult is FaceSaveResult.Saved)
        val expectedEncoded = encodeAccountCardFace(autoFace)
        assertEquals(expectedEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(autoFace, controller.savedFace)
        assertEquals(autoFace, controller.draft.face)
        assertEquals(listOf("cf_saved_asset_01"), store.deletedIds)
        assertFalse(store.isReadable("cf_saved_asset_01"))
        val restarted =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertEquals(autoFace, restarted.draft.face)
        assertFalse(restarted.hasUnsavedChanges)
    }

    @Test
    fun commitFailureAndReadbackMismatchKeepOldFaceAndAllowRetry() {
        val preferences = SwitchableCardFacePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.seed("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markReadable("cf_new_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        controller.selectMaterial(MaterialSpec(CardMaterialKind.HOLO, 90, 100, 0xFFDDE8FFL))
        assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
        preferences.failCommit = true
        assertEquals(FaceSaveResult.CommitFailed, runBlocking { controller.save() })
        assertEquals(oldEncoded, preferences.raw("ledger-a", "acc-1"))
        assertTrue(store.deletedIds.isEmpty())
        assertEquals("cf_new_asset_01", controller.draft.face.imageAssetId)
        assertEquals(savedFace, controller.savedFace)
        preferences.failCommit = false
        preferences.ignoreWrites = true
        assertEquals(FaceSaveResult.CommitFailed, runBlocking { controller.save() })
        assertEquals(oldEncoded, preferences.raw("ledger-a", "acc-1"))
        assertTrue(store.deletedIds.isEmpty())
        assertTrue(store.isReadable("cf_saved_asset_01"))
        preferences.ignoreWrites = false
        val saved = runBlocking { controller.save() }
        assertTrue(saved is FaceSaveResult.Saved)
        val expectedEncoded = encodeAccountCardFace(controller.draft.face)
        assertEquals(expectedEncoded, preferences.raw("ledger-a", "acc-1"))
        assertEquals(listOf("cf_saved_asset_01"), store.deletedIds)
        assertTrue(store.isReadable("cf_new_asset_01"))
        assertFalse(store.isReadable("cf_saved_asset_01"))
    }

    @Test
    fun cancelAfterCommitFailureReclaimsPendingImageButKeepsOldAsset() {
        val preferences = SwitchableCardFacePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.seed("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markReadable("cf_new_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
        preferences.failCommit = true
        assertEquals(FaceSaveResult.CommitFailed, runBlocking { controller.save() })
        controller.cancel()
        assertEquals(oldEncoded, preferences.raw("ledger-a", "acc-1"))
        assertEquals(listOf("cf_new_asset_01"), store.deletedIds)
        assertTrue(store.isReadable("cf_saved_asset_01"))
        assertFalse(store.isReadable("cf_new_asset_01"))
    }

    @Test
    fun unreadableImageAndMissingLedgerScopeNeverTouchStoredFace() {
        val preferences = InMemoryAppearancePreferences()
        val autoFace = resolveAccountCardFace("招商银行", AccountKind.ASSET)
        val oldEncoded = encodeAccountCardFace(autoFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_gone_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(controller.applyImportedAsset("cf_gone_asset_01"))
        store.markUnreadable("cf_gone_asset_01")
        controller.selectTexture(AccountCardTexture.DOTS)
        assertEquals(FaceSaveResult.ImageAssetUnreadable, runBlocking { controller.save() })
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertTrue(store.deletedIds.isEmpty())
        assertFalse(controller.applyImportedAsset("../not-an-asset"))
        assertEquals("cf_gone_asset_01", controller.draft.face.imageAssetId)
        val unscoped = CardFaceDraftController("招商银行", AccountKind.ASSET, "", "acc-1", preferences, store)
        assertEquals(FaceSaveResult.LedgerScopeUnavailable, runBlocking { unscoped.save() })
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(null, preferences.accountCardFace("acc-1"))
    }

    @Test
    fun corruptOrMissingImagesFallBackSafelyAndRestartReloadsSavedFace() {
        val preferences = InMemoryAppearancePreferences()
        val imageFace =
            AccountCardFace(
                primaryArgb = 0xFF2E6F63L,
                secondaryArgb = 0xFF1D4A42L,
                texture = AccountCardTexture.WAVES,
                presetId = null,
                icon = CardFaceIcon.CHART,
                imageAssetId = "cf_missing_asset_01",
                material = MaterialSpec(CardMaterialKind.MATTE, 45, 60, 0xFFFFFFFFL),
            )
        val encoded = encodeAccountCardFace(imageFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", encoded))
        val store = FakeCardImageStore()
        val controller =
            CardFaceDraftController("任意账户", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        // Construction never performs a synchronous readability inspection; validation is async.
        assertEquals(0, store.isReadableCalls)
        assertTrue(store.verifyCalls.isEmpty())
        assertEquals("cf_missing_asset_01", controller.draft.face.imageAssetId)
        assertFalse(runBlocking { controller.validateStoredImage() })
        assertTrue(store.verifyCalls.contains("cf_missing_asset_01"))
        assertEquals(encoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(imageFace.copy(imageAssetId = null), controller.draft.face)
        assertEquals(imageFace.primaryArgb, controller.draft.face.primaryArgb)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-2", "v9|future|garbage"))
        val corrupt =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-2", preferences, store)
        assertTrue(runBlocking { corrupt.validateStoredImage() })
        assertEquals("cmb", corrupt.draft.face.presetId)
        assertEquals("v9|future|garbage", preferences.accountCardFace("ledger-a", "acc-2"))
        corrupt.cancel()
        assertEquals("v9|future|garbage", preferences.accountCardFace("ledger-a", "acc-2"))
        val store2 = FakeCardImageStore()
        store2.markReadable("cf_saved_asset_01")
        val encodedSaved = encodeAccountCardFace(savedFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-3", encodedSaved))
        val restarted =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-3", preferences, store2)
        assertTrue(runBlocking { restarted.validateStoredImage() })
        assertEquals(savedFace, restarted.draft.face)
        assertEquals("cf_saved_asset_01", restarted.draft.face.imageAssetId)
        assertFalse(restarted.hasUnsavedChanges)
    }

    @Test
    fun sameAccountIdInAnotherLedgerDoesNotInheritFaceOrImage() {
        val preferences = InMemoryAppearancePreferences()
        val faceA =
            AccountCardFace(
                primaryArgb = 0xFFC61D23L,
                secondaryArgb = 0xFF8F1318L,
                texture = AccountCardTexture.LINES,
                presetId = "icbc",
                isCreditDarkened = false,
                imageAssetId = "cf_ledger_a_asset_01",
            )
        val encodedA = encodeAccountCardFace(faceA)
        assertTrue(preferences.setAccountCardFace("ledger-a", "same-account", encodedA))
        assertTrue(preferences.setAccountCardFace("same-account", "legacy raw untouched"))
        val store = FakeCardImageStore()
        store.markReadable("cf_ledger_a_asset_01")
        store.markReadable("cf_ledger_b_asset_01")
        val ledgerB =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-b", "same-account", preferences, store)
        assertEquals("cmb", ledgerB.draft.face.presetId)
        assertNull(ledgerB.draft.face.imageAssetId)
        assertTrue(ledgerB.applyImportedAsset("cf_ledger_b_asset_01"))
        ledgerB.selectTexture(AccountCardTexture.DOTS)
        val savedB = runBlocking { ledgerB.save() }
        assertTrue(savedB is FaceSaveResult.Saved)
        assertEquals(encodedA, preferences.accountCardFace("ledger-a", "same-account"))
        assertEquals("legacy raw untouched", preferences.accountCardFace("same-account"))
        val rawB = preferences.accountCardFace("ledger-b", "same-account")
        assertTrue(rawB != null && rawB.contains("cf_ledger_b_asset_01"))
        assertTrue(store.deletedIds.isEmpty())
        assertTrue(store.isReadable("cf_ledger_a_asset_01"))
        val ledgerAAgain =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "same-account", preferences, store)
        assertEquals(faceA, ledgerAAgain.draft.face)
    }

    @Test
    fun corruptAssetWithValidHeaderIsRejectedBeforePreferenceCutover() {
        val preferences = InMemoryAppearancePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markCorruptWithValidHeader("cf_corrupt_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(controller.applyImportedAsset("cf_corrupt_asset_01"))
        assertTrue(store.isReadable("cf_corrupt_asset_01"), "header bounds still look valid")
        assertEquals(FaceSaveResult.ImageAssetUnreadable, runBlocking { controller.save() })
        assertEquals(oldEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(listOf("cf_corrupt_asset_01"), store.verifyCalls)
        assertTrue(store.deletedIds.isEmpty())
        assertEquals(savedFace, controller.savedFace)
    }

    @Test
    fun uncertainCommitRetainsBothOldAndNewAssetsOnCancelUntilConfirmedOutcome() {
        val preferences = SwitchableCardFacePreferences()
        val oldEncoded = encodeAccountCardFace(savedFace)
        assertTrue(preferences.seed("ledger-a", "acc-1", oldEncoded))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markReadable("cf_new_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
        preferences.commitOutcomeOverride = CardFaceCommitOutcome.Uncertain
        assertEquals(FaceSaveResult.CommitFailed, runBlocking { controller.save() })
        assertEquals(CardFaceCommitOutcome.Uncertain, controller.lastCommitOutcome)
        assertTrue(store.deletedIds.isEmpty())
        assertTrue(store.isReadable("cf_saved_asset_01"))
        assertTrue(store.isReadable("cf_new_asset_01"))
        controller.cancel()
        assertEquals(oldEncoded, preferences.raw("ledger-a", "acc-1"))
        assertTrue(store.deletedIds.isEmpty(), "uncertain commit must retain both old and new assets on cancel")
        assertTrue(store.isReadable("cf_saved_asset_01"))
        assertTrue(store.isReadable("cf_new_asset_01"))
        val retry =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(retry.applyImportedAsset("cf_new_asset_01"))
        preferences.commitOutcomeOverride = CardFaceCommitOutcome.ConfirmedSuccess
        val saved = runBlocking { retry.save() }
        assertTrue(saved is FaceSaveResult.Saved)
        assertEquals(CardFaceCommitOutcome.ConfirmedSuccess, retry.lastCommitOutcome)
        assertFalse(store.isReadable("cf_saved_asset_01"))
        assertTrue(store.isReadable("cf_new_asset_01"))
        assertEquals(listOf("cf_saved_asset_01"), store.deletedIds)
    }

    @Test
    fun restoredCropControlsRepresentSavedPhotoAndOnlyPublishAfterRecropSucceeds() {
        val preferences = InMemoryAppearancePreferences()
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", encodeAccountCardFace(savedFace)))
        val store = FakeCardImageStore()
        store.markReadable("cf_saved_asset_01")
        store.markReadable("cf_recropped_asset_01")
        val storedCrop = CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, zoomPercent = 200)
        store.markCrop("cf_saved_asset_01", storedCrop)
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertEquals(storedCrop, controller.crop)
        store.recropResult =
            CardFaceImageImportResult.Rejected(com.unifiedledger.ui.shell.CardFaceImageRejectReason.UNREADABLE)
        val rejected =
            runBlocking {
                controller.recropAndApplyImage("cf_saved_asset_01", CardFaceImageCrop(CardFaceImageCropAnchor.TOP, 150))
            }
        assertTrue(rejected is CardFaceImageImportResult.Rejected)
        assertEquals(storedCrop, controller.crop, "failed recrop must not publish the new crop")
        assertEquals("cf_saved_asset_01", controller.draft.face.imageAssetId)
        store.recropResult = CardFaceImageImportResult.Imported("cf_recropped_asset_01", 960, 540, 900)
        val nextCrop = CardFaceImageCrop(CardFaceImageCropAnchor.TOP, zoomPercent = 150)
        val accepted = runBlocking { controller.recropAndApplyImage("cf_saved_asset_01", nextCrop) }
        assertTrue(accepted is CardFaceImageImportResult.Imported)
        assertEquals(nextCrop, controller.crop)
        assertEquals("cf_recropped_asset_01", controller.draft.face.imageAssetId)
        controller.clearImage()
        assertEquals(CardFaceImageCrop(), controller.crop)
        store.pickResult =
            CardFaceImageImportResult.Rejected(com.unifiedledger.ui.shell.CardFaceImageRejectReason.UNREADABLE)
        assertTrue(
            runBlocking {
                controller.pickAndApplyImage(CardFaceImageCrop(CardFaceImageCropAnchor.RIGHT, 200))
            } is CardFaceImageImportResult.Rejected,
        )
        assertEquals(CardFaceImageCrop(), controller.crop)
        store.pickResult = CardFaceImageImportResult.Imported("cf_recropped_asset_01", 960, 540, 900)
        assertTrue(
            runBlocking {
                controller.pickAndApplyImage(CardFaceImageCrop(CardFaceImageCropAnchor.RIGHT, 200))
            } is CardFaceImageImportResult.Imported,
        )
        assertEquals(CardFaceImageCrop(CardFaceImageCropAnchor.RIGHT, 200), controller.crop)
    }

    @Test
    fun replacingPendingImageAndClearingImageReclaimOnlyDraftAssets() {
        val preferences = InMemoryAppearancePreferences()
        val store = FakeCardImageStore()
        store.markReadable("cf_new_asset_01")
        store.markReadable("cf_new_asset_02")
        store.markReadable("cf_picked_asset_01")
        store.markReadable("cf_recropped_asset_01")
        val controller =
            CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
        assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
        assertTrue(controller.applyImportedAsset("cf_new_asset_02"))
        assertEquals(listOf("cf_new_asset_01"), store.deletedIds)
        assertEquals(setOf("cf_new_asset_02"), controller.pendingAssets)
        controller.clearImage()
        assertNull(controller.draft.face.imageAssetId)
        assertEquals(listOf("cf_new_asset_01", "cf_new_asset_02"), store.deletedIds)
        assertTrue(controller.pendingAssets.isEmpty())
        val crop = CardFaceImageCrop(CardFaceImageCropAnchor.TOP, 150)
        store.pickResult = CardFaceImageImportResult.Unavailable
        assertEquals(CardFaceImageImportResult.Unavailable, runBlocking { controller.pickAndApplyImage(crop) })
        assertNull(controller.draft.face.imageAssetId)
        store.pickResult = CardFaceImageImportResult.Imported("cf_picked_asset_01", 960, 540, 1000)
        assertTrue(runBlocking { controller.pickAndApplyImage(crop) } is CardFaceImageImportResult.Imported)
        assertEquals("cf_picked_asset_01", controller.draft.face.imageAssetId)
        store.recropResult = CardFaceImageImportResult.Imported("cf_recropped_asset_01", 960, 540, 900)
        assertTrue(
            runBlocking {
                controller.recropAndApplyImage(
                    "cf_picked_asset_01",
                    CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, 200),
                )
            } is CardFaceImageImportResult.Imported,
        )
        assertEquals("cf_recropped_asset_01", controller.draft.face.imageAssetId)
        assertEquals(listOf("cf_new_asset_01", "cf_new_asset_02", "cf_picked_asset_01"), store.deletedIds)
        assertEquals(setOf("cf_recropped_asset_01"), controller.pendingAssets)
        controller.cancel()
        assertEquals(listOf("cf_new_asset_01", "cf_new_asset_02", "cf_picked_asset_01", "cf_recropped_asset_01"), store.deletedIds)
    }

    @Test
    fun unreadableSavedAssetIsReclaimedOnlyAfterConfirmedReplacementOrRestoreDefaultSave() =
        runBlocking {
            val preferences = InMemoryAppearancePreferences()
            val oldEncoded = encodeAccountCardFace(savedFace)
            assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
            val store = FakeCardImageStore()
            store.markReadable("cf_new_asset_01")
            val controller =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            assertFalse(controller.validateStoredImage())
            assertNull(controller.savedFace.imageAssetId)
            assertNull(controller.draft.face.imageAssetId)
            assertTrue(store.deletedIds.isEmpty(), "validation alone must not reclaim the persisted asset")
            controller.cancel()
            assertTrue(store.deletedIds.isEmpty(), "cancellation must preserve the previously persisted asset")
            assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
            val saved = controller.save()
            assertTrue(saved is FaceSaveResult.Saved)
            assertEquals(listOf("cf_saved_asset_01"), store.deletedIds, "confirmed replacement must reclaim the unreadable persisted asset")
            assertTrue(store.isReadable("cf_new_asset_01"))
            assertTrue(preferences.accountCardFace("ledger-a", "acc-1")!!.contains("cf_new_asset_01"))

            val restorePreferences = InMemoryAppearancePreferences()
            assertTrue(restorePreferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
            val restoreStore = FakeCardImageStore()
            val restoreController =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", restorePreferences, restoreStore)
            assertFalse(restoreController.validateStoredImage())
            restoreController.restoreDefault()
            val restored = restoreController.save()
            assertTrue(restored is FaceSaveResult.Saved)
            assertEquals(listOf("cf_saved_asset_01"), restoreStore.deletedIds, "restore-default save must reclaim the unreadable persisted asset")
            val autoFace = autoAccountCardFace("招商银行", AccountKind.ASSET)
            assertEquals(autoFace, restoreController.savedFace)
            assertEquals(encodeAccountCardFace(autoFace), restorePreferences.accountCardFace("ledger-a", "acc-1"))
        }

    @Test
    fun uncertainCommitAfterUnreadableSavedAssetPreservesPersistedAssetUntilConfirmedRetry() =
        runBlocking {
            val preferences = SwitchableCardFacePreferences()
            val oldEncoded = encodeAccountCardFace(savedFace)
            assertTrue(preferences.seed("ledger-a", "acc-1", oldEncoded))
            val store = FakeCardImageStore()
            store.markReadable("cf_new_asset_01")
            val controller =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            assertFalse(controller.validateStoredImage())
            assertTrue(controller.applyImportedAsset("cf_new_asset_01"))
            preferences.commitOutcomeOverride = CardFaceCommitOutcome.Uncertain
            assertEquals(FaceSaveResult.CommitFailed, controller.save())
            assertTrue(store.deletedIds.isEmpty(), "uncertain commit must protect the old persisted asset")
            controller.cancel()
            assertTrue(store.deletedIds.isEmpty(), "cancel after uncertain commit keeps both old and new assets")
            assertTrue(store.isReadable("cf_new_asset_01"))
            val retry =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            assertTrue(retry.applyImportedAsset("cf_new_asset_01"))
            preferences.commitOutcomeOverride = CardFaceCommitOutcome.ConfirmedSuccess
            val saved = retry.save()
            assertTrue(saved is FaceSaveResult.Saved)
            assertEquals(listOf("cf_saved_asset_01"), store.deletedIds)
            assertTrue(store.isReadable("cf_new_asset_01"))
        }

    @Test
    fun failedAsyncValidationStripsOnlyImageIdAndKeepsConcurrentDraftEdits() =
        runBlocking {
            val preferences = InMemoryAppearancePreferences()
            assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", encodeAccountCardFace(savedFace)))
            val store = FakeCardImageStore()
            val gate = CompletableDeferred<Unit>()
            store.verifyGate = gate
            val controller =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            val validation = async(Dispatchers.Default) { controller.validateStoredImage() }
            withTimeout(5_000) { store.verifyStarted.await() }
            assertTrue(controller.selectPreset("icbc"))
            assertEquals("icbc", controller.draft.face.presetId)
            controller.selectIcon(CardFaceIcon.CHART)
            controller.selectGradient(0xFF123456L, 0xFF654321L)
            val material = MaterialSpec(CardMaterialKind.HOLO, 90, 100, 0xFFDDE8FFL)
            controller.selectMaterial(material)
            val edited = controller.draft.face
            gate.complete(Unit)
            withTimeout(5_000) { store.verifyFinished.await() }
            assertFalse(withTimeout(5_000) { validation.await() })
            assertEquals(edited.copy(imageAssetId = null), controller.draft.face)
            // Custom gradient replaced the preset selection, so neither may fall back to savedFace.
            assertNull(controller.draft.face.presetId)
            assertEquals(CardFaceIcon.CHART, controller.draft.face.icon)
            assertEquals(0xFF123456L, controller.draft.face.primaryArgb)
            assertEquals(0xFF654321L, controller.draft.face.secondaryArgb)
            assertEquals(material, controller.draft.face.material)
            assertEquals(CardFaceImageCrop(), controller.crop)
            assertNull(controller.savedFace.imageAssetId)
        }

    @Test
    fun failedAsyncValidationDoesNotClobberReplacementImageOrCropControls() =
        runBlocking {
            val preferences = InMemoryAppearancePreferences()
            assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", encodeAccountCardFace(savedFace)))
            val store = FakeCardImageStore()
            val storedCrop = CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, zoomPercent = 200)
            store.markCrop("cf_saved_asset_01", storedCrop)
            store.markReadable("cf_replacement_asset_01")
            store.recropResult = CardFaceImageImportResult.Imported("cf_replacement_asset_01", 960, 540, 900)
            val gate = CompletableDeferred<Unit>()
            store.verifyGate = gate
            val controller =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            assertEquals(storedCrop, controller.crop)
            val validation = async(Dispatchers.Default) { controller.validateStoredImage() }
            withTimeout(5_000) { store.verifyStarted.await() }
            val nextCrop = CardFaceImageCrop(CardFaceImageCropAnchor.TOP, zoomPercent = 150)
            assertTrue(controller.recropAndApplyImage("cf_saved_asset_01", nextCrop) is CardFaceImageImportResult.Imported)
            assertEquals("cf_replacement_asset_01", controller.draft.face.imageAssetId)
            gate.complete(Unit)
            withTimeout(5_000) { store.verifyFinished.await() }
            assertFalse(withTimeout(5_000) { validation.await() })
            assertEquals("cf_replacement_asset_01", controller.draft.face.imageAssetId)
            assertEquals(nextCrop, controller.crop, "replacement crop controls must not be reset by the failed old asset")
            assertEquals(setOf("cf_replacement_asset_01"), controller.pendingAssets)
            assertNull(controller.savedFace.imageAssetId)
        }

    @Test
    fun draftMutationsAreIgnoredWhileSaveIsInFlight() =
        runBlocking {
            val preferences = InMemoryAppearancePreferences()
            assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", encodeAccountCardFace(savedFace)))
            val store = FakeCardImageStore()
            store.markReadable("cf_saved_asset_01")
            store.markReadable("cf_new_asset_01")
            val storedCrop = CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, zoomPercent = 200)
            store.markCrop("cf_saved_asset_01", storedCrop)
            val gate = CompletableDeferred<Unit>()
            store.verifyGate = gate
            val controller =
                CardFaceDraftController("招商银行", AccountKind.ASSET, "ledger-a", "acc-1", preferences, store)
            controller.selectTexture(AccountCardTexture.DOTS)
            val pendingFace = controller.draft.face
            val saving = async(Dispatchers.Default) { controller.save() }
            withTimeout(5_000) { store.verifyStarted.await() }
            assertTrue(controller.saving)
            assertFalse(controller.selectPreset("icbc"))
            controller.selectIcon(CardFaceIcon.CHART)
            controller.selectTexture(AccountCardTexture.LINES)
            controller.selectGradient(0xFF123456L, 0xFF654321L)
            controller.selectMaterial(MaterialSpec(CardMaterialKind.HOLO, 90, 100, 0xFFDDE8FFL))
            controller.updateFace(pendingFace.copy(primaryArgb = 0xFF000000L, secondaryArgb = 0xFF000001L))
            controller.restoreDefault()
            assertFalse(controller.applyImportedAsset("cf_new_asset_01"))
            controller.clearImage()
            controller.updateCrop(CardFaceImageCrop(CardFaceImageCropAnchor.TOP, zoomPercent = 150))
            assertEquals(pendingFace, controller.draft.face)
            assertEquals(storedCrop, controller.crop)
            gate.complete(Unit)
            withTimeout(5_000) { store.verifyFinished.await() }
            val result = withTimeout(5_000) { saving.await() }
            assertTrue(result is FaceSaveResult.Saved)
            assertFalse(controller.saving)
            assertEquals(pendingFace, controller.savedFace)
            assertEquals(pendingFace, controller.draft.face)
            controller.selectTexture(AccountCardTexture.LINES)
            assertEquals(AccountCardTexture.LINES, controller.draft.face.texture)
        }

    @Test
    fun editorTabsAndOptionLabelsAreConciseChinese() {
        assertEquals(listOf("模板", "图标", "图片", "渐变", "纹理", "光照"), CARD_FACE_EDITOR_TABS)
        assertTrue(CARD_FACE_INTENSITY_OPTIONS.isNotEmpty())
        assertTrue(CARD_FACE_TINT_OPTIONS.any { it.argb == 0xFFFFFFFFL })
        assertTrue(CARD_FACE_INTENSITY_OPTIONS.all { it.second.isNotBlank() })
    }
}
