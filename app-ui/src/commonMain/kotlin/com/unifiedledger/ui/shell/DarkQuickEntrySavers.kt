package com.unifiedledger.ui.shell

import androidx.compose.runtime.saveable.Saver

/** Persists the frozen UnknownCommit identity alongside the rememberSaveable entry draft. */
internal val DARK_FROZEN_SNAPSHOT_SAVER: Saver<DarkEntryFrozenSnapshot?, String> =
    Saver(
        save = { snapshot -> snapshot?.encode() ?: "" },
        restore = { encoded -> if (encoded.isEmpty()) null else DarkEntryFrozenSnapshot.decodeOrNull(encoded) },
    )

/** String-list saver for the quick-entry selected tag ids. */
internal val DARK_SELECTED_TAG_IDS_SAVER: Saver<Set<String>, ArrayList<String>> =
    Saver(
        save = { ids -> ArrayList<String>().apply { addAll(ids) } },
        restore = { saved -> saved.toSet() },
    )
