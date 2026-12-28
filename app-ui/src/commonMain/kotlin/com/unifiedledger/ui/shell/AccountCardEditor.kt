package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.CardFaceCommitOutcome

/** Draft isolated from the saved card face; cancelling discards it without touching preferences. */
data class FaceDraft(
    val face: AccountCardFace,
    val savedEncoded: String? = null,
    val savedFace: AccountCardFace? = null,
) {
    val hasUnsavedChanges: Boolean get() = savedFace == null || face != savedFace

    val imageAssetId: String? get() = face.imageAssetId
}

sealed interface FaceSaveResult {
    data class Saved(
        val face: AccountCardFace,
        val encoded: String,
    ) : FaceSaveResult

    data object CommitFailed : FaceSaveResult

    data object ImageAssetUnreadable : FaceSaveResult

    data object LedgerScopeUnavailable : FaceSaveResult
}

/**
 * Pure draft controller for the unified card-face editor.
 *
 * Restore-default only replaces [FaceDraft.face]; persistence happens exclusively in [save].
 * A new private image asset stays pending until the versioned preference commit is verified; the
 * previous saved asset is reclaimed only after that successful cutover, so an interruption always
 * leaves either the old face or the complete new face.
 */
class CardFaceDraftController(
    val accountName: String,
    val accountKind: AccountKind,
    val ledgerId: String,
    val accountId: String,
    private val preferences: AppearancePreferences,
    private val imageStore: AccountCardImageStore? = null,
    private val legacyOwnershipProven: Boolean = false,
) {
    private val initialScopedEncoded: String? =
        if (ledgerId.isNotBlank() && accountId.isNotBlank()) {
            preferences.accountCardFace(ledgerId, accountId)
        } else {
            null
        }
    private val initialLegacyEncoded: String? = if (accountId.isNotBlank()) preferences.accountCardFace(accountId) else null
    private val initialResolution: ResolvedAccountCardFace =
        resolveAccountCardFaceForScope(
            accountName = accountName,
            accountKind = accountKind,
            scopedEncoded = initialScopedEncoded,
            legacyEncoded = initialLegacyEncoded,
            isImageAssetReadable = { true },
            legacyOwnershipProven = legacyOwnershipProven,
        )

    var savedFace: AccountCardFace by mutableStateOf(initialResolution.face)
        private set

    var draft: FaceDraft by
        mutableStateOf(
            FaceDraft(
                face = initialResolution.face,
                savedEncoded = initialScopedEncoded,
                savedFace = initialResolution.face,
            ),
        )
        private set

    private val pendingAssetIds = linkedSetOf<String>()

    /** Assets that may still be referenced by an uncertain commit; never reclaimed. */
    private val protectedAssetIds = linkedSetOf<String>()

    /**
     * Raw asset id still referenced by stored preferences, tracked independently of the sanitized
     * [savedFace] so an unreadable saved asset can still be reclaimed after a later confirmed save.
     */
    private var persistedAssetId: String? = initialResolution.face.imageAssetId

    val pendingAssets: Set<String> get() = pendingAssetIds.toSet()

    val hasUnsavedChanges: Boolean get() = draft.hasUnsavedChanges

    /** True while [save] is suspending; draft mutations are ignored until the save settles. */
    var saving: Boolean by mutableStateOf(false)
        private set

    /** Last preference commit outcome, or null before any save attempt. */
    var lastCommitOutcome: CardFaceCommitOutcome? = null
        private set

    /** Normalized crop represented by the current draft photograph (restored on reopen). */
    var crop: CardFaceImageCrop by mutableStateOf(initialCropFor(initialResolution.face))
        private set

    fun updateFace(face: AccountCardFace) {
        if (saving) return
        draft = draft.copy(face = face)
    }

    fun selectPreset(presetId: String): Boolean {
        if (saving) return false
        val base =
            accountCardFaceFromPreset(
                presetId = presetId,
                accountName = accountName,
                accountKind = accountKind,
                texture = draft.face.texture,
            ) ?: return false
        updateFace(
            draft.face.copy(
                primaryArgb = base.primaryArgb,
                secondaryArgb = base.secondaryArgb,
                presetId = base.presetId,
                isCreditDarkened = base.isCreditDarkened,
            ),
        )
        return true
    }

    fun selectIcon(icon: CardFaceIcon) {
        if (saving) return
        updateFace(draft.face.copy(icon = icon))
    }

    fun selectTexture(texture: AccountCardTexture) {
        if (saving) return
        updateFace(accountCardFaceWithTexture(draft.face, texture))
    }

    fun selectGradient(
        primaryArgb: Long,
        secondaryArgb: Long,
    ) {
        if (saving) return
        updateFace(
            draft.face.copy(
                primaryArgb = opaqueArgb(primaryArgb),
                secondaryArgb = opaqueArgb(secondaryArgb),
                presetId = null,
            ),
        )
    }

    fun selectMaterial(spec: MaterialSpec) {
        if (saving) return
        updateFace(draft.face.copy(material = spec.normalized()))
    }

    /** "恢复默认": updates the draft to the auto preset; still requires [save] to persist. */
    fun restoreDefault() {
        if (saving) return
        updateFace(autoAccountCardFace(accountName, accountKind))
        crop = CardFaceImageCrop()
    }

    fun applyImportedAsset(assetId: String): Boolean {
        if (saving) return false
        if (!isValidCardFaceAssetId(assetId)) return false
        val previous = draft.face.imageAssetId
        if (previous != null && previous != assetId && previous in pendingAssetIds && previous !in protectedAssetIds) {
            deleteAsset(previous)
            pendingAssetIds.remove(previous)
        }
        pendingAssetIds.add(assetId)
        updateFace(draft.face.copy(imageAssetId = assetId))
        return true
    }

    fun clearImage() {
        if (saving) return
        val current = draft.face.imageAssetId
        if (current != null && current in pendingAssetIds && current !in protectedAssetIds) {
            deleteAsset(current)
            pendingAssetIds.remove(current)
        }
        updateFace(draft.face.copy(imageAssetId = null))
        crop = CardFaceImageCrop()
    }

    /** Updates crop controls before a photograph exists; saved photographs only move via recrop. */
    fun updateCrop(next: CardFaceImageCrop) {
        if (saving) return
        if (draft.face.imageAssetId == null) {
            crop = next.normalized()
        }
    }

    /**
     * Validates the saved face's image off the composition thread. An unreadable asset is dropped
     * from the draft/saved face while its raw preference bytes stay untouched.
     */
    suspend fun validateStoredImage(): Boolean {
        val assetId = savedFace.imageAssetId ?: return true
        val readable = imageStore?.verifyCandidate(assetId) == true
        if (readable) return true
        if (savedFace.imageAssetId == assetId) {
            savedFace = savedFace.copy(imageAssetId = null)
        }
        val sanitizedSaved = savedFace
        val current = draft
        val stillReferencesFailedAsset = current.face.imageAssetId == assetId
        draft =
            if (stillReferencesFailedAsset) {
                current.copy(
                    face = current.face.copy(imageAssetId = null),
                    savedFace = sanitizedSaved,
                )
            } else {
                current.copy(savedFace = sanitizedSaved)
            }
        if (stillReferencesFailedAsset) {
            crop = initialCropFor(sanitizedSaved)
        }
        return false
    }

    suspend fun pickAndApplyImage(crop: CardFaceImageCrop): CardFaceImageImportResult {
        if (saving) return CardFaceImageImportResult.Unavailable
        val store = imageStore ?: return CardFaceImageImportResult.Unavailable
        val chosen = crop.normalized()
        val result = store.pickAndImport(chosen)
        if (result is CardFaceImageImportResult.Imported && applyImportedAsset(result.assetId)) {
            this.crop = chosen
        }
        return result
    }

    suspend fun recropAndApplyImage(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult {
        if (saving) return CardFaceImageImportResult.Unavailable
        val store = imageStore ?: return CardFaceImageImportResult.Unavailable
        val chosen = crop.normalized()
        val result = store.recrop(assetId, chosen)
        if (result is CardFaceImageImportResult.Imported) {
            if (applyImportedAsset(result.assetId)) {
                this.crop = chosen
            } else {
                deleteAsset(result.assetId)
            }
        }
        return result
    }

    /** Discards the draft and reclaims private assets that were imported only for this draft. */
    fun cancel() {
        reclaimPendingAssets()
        val currentSaved = preferences.accountCardFace(ledgerId, accountId)
        draft =
            FaceDraft(
                face = savedFace,
                savedEncoded = currentSaved,
                savedFace = savedFace,
            )
        crop = initialCropFor(savedFace)
    }

    private fun initialCropFor(face: AccountCardFace): CardFaceImageCrop {
        val assetId = face.imageAssetId ?: return CardFaceImageCrop()
        return imageStore?.cropMetadata(assetId)?.normalized() ?: CardFaceImageCrop()
    }

    suspend fun save(): FaceSaveResult {
        if (saving) return FaceSaveResult.CommitFailed
        saving = true
        return try {
            performSave()
        } finally {
            saving = false
        }
    }

    private suspend fun performSave(): FaceSaveResult {
        if (ledgerId.isBlank() || accountId.isBlank()) return FaceSaveResult.LedgerScopeUnavailable
        val candidate = draft.face
        val assetId = candidate.imageAssetId
        if (assetId != null) {
            if (!isValidCardFaceAssetId(assetId)) return FaceSaveResult.ImageAssetUnreadable
            if (imageStore == null || !imageStore.verifyCandidate(assetId)) {
                return FaceSaveResult.ImageAssetUnreadable
            }
        }
        val encoded = encodeAccountCardFace(candidate)
        val outcome =
            runCatching {
                preferences.commitAccountCardFace(ledgerId, accountId, encoded)
            }.getOrDefault(CardFaceCommitOutcome.Uncertain)
        lastCommitOutcome = outcome
        return when (outcome) {
            CardFaceCommitOutcome.ConfirmedSuccess -> {
                val readBack = runCatching { preferences.accountCardFace(ledgerId, accountId) }.getOrNull()
                if (readBack != encoded) {
                    protectInFlightAssets()
                    FaceSaveResult.CommitFailed
                } else {
                    val previousAsset = persistedAssetId
                    savedFace = candidate
                    persistedAssetId = assetId
                    draft =
                        FaceDraft(
                            face = candidate,
                            savedEncoded = encoded,
                            savedFace = candidate,
                        )
                    val reclaim =
                        (pendingAssetIds + protectedAssetIds)
                            .filter { it != assetId }
                            .toSet()
                    reclaim.forEach { stale -> deleteAsset(stale) }
                    pendingAssetIds.clear()
                    protectedAssetIds.clear()
                    if (previousAsset != null && previousAsset != assetId && previousAsset !in reclaim) {
                        deleteAsset(previousAsset)
                    }
                    FaceSaveResult.Saved(face = candidate, encoded = encoded)
                }
            }
            CardFaceCommitOutcome.ConfirmedRolledBack -> FaceSaveResult.CommitFailed
            CardFaceCommitOutcome.Uncertain -> {
                protectInFlightAssets()
                FaceSaveResult.CommitFailed
            }
        }
    }

    /** An uncertain commit may still reference either side: retain old and new assets. */
    private fun protectInFlightAssets() {
        pendingAssetIds.forEach { assetId -> protectedAssetIds.add(assetId) }
        persistedAssetId?.let { assetId -> protectedAssetIds.add(assetId) }
        savedFace.imageAssetId?.let { assetId -> protectedAssetIds.add(assetId) }
    }

    private fun reclaimPendingAssets(keep: String? = null) {
        val reclaim = pendingAssetIds.filter { it != keep && it !in protectedAssetIds }
        reclaim.forEach { assetId -> deleteAsset(assetId) }
        pendingAssetIds.removeAll(reclaim.toSet())
    }

    private fun deleteAsset(assetId: String) {
        val store = imageStore ?: return
        store.delete(assetId)
        SharedCardFaceImageLoader.invalidate(store, assetId)
    }
}

/** Concise Chinese labels for the editor tabs and option groups (shared by UI and tests). */
internal val CARD_FACE_EDITOR_TABS: List<String> = listOf("模板", "图标", "图片", "渐变", "纹理", "光照")

data class CardFaceColorOption(
    val label: String,
    val argb: Long,
)

internal val CARD_FACE_GRADIENT_SWATCHES: List<CardFaceColorOption> =
    listOf(
        CardFaceColorOption("朱砂", 0xFFC8161DL),
        CardFaceColorOption("赤陶", 0xFFB85C3EL),
        CardFaceColorOption("琥珀", 0xFFC98A2EL),
        CardFaceColorOption("松绿", 0xFF2E6F63L),
        CardFaceColorOption("竹青", 0xFF4F7A56L),
        CardFaceColorOption("靛蓝", 0xFF1C3F8CL),
        CardFaceColorOption("天青", 0xFF1677FFL),
        CardFaceColorOption("紫藤", 0xFF6B2D8BL),
        CardFaceColorOption("石墨", 0xFF3A4352L),
        CardFaceColorOption("暖纸", 0xFFF4F1EAL),
    )

internal val CARD_FACE_INTENSITY_OPTIONS: List<Pair<Int, String>> =
    listOf(30 to "轻柔", 60 to "适中", 100 to "强烈")

internal val CARD_FACE_DIRECTION_OPTIONS: List<Pair<Int, String>> =
    listOf(
        MaterialSpec.DEFAULT_ANGLE_DEGREES to "标准",
        0 to "上",
        45 to "右上",
        90 to "右",
        135 to "右下",
        180 to "下",
        225 to "左下",
        270 to "左",
        315 to "左上",
    )

internal val CARD_FACE_TINT_OPTIONS: List<CardFaceColorOption> =
    listOf(
        CardFaceColorOption("清透", 0xFFFFFFFFL),
        CardFaceColorOption("香槟", 0xFFFFD7A3L),
        CardFaceColorOption("冷银", 0xFFDDE8FFL),
        CardFaceColorOption("玫瑰", 0xFFFFCFE0L),
        CardFaceColorOption("薄荷", 0xFFCFF7E4L),
        CardFaceColorOption("紫晶", 0xFFDCCBFFL),
    )

internal val CARD_FACE_ZOOM_OPTIONS: List<Pair<Int, String>> =
    listOf(
        100 to "标准",
        150 to "放大",
        200 to "特写",
    )
