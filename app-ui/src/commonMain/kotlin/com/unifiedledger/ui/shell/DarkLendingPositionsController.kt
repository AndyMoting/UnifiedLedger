package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.domain.CounterpartyId
import kotlinx.coroutines.CancellationException

internal class DarkLendingPositionsController(
    private val gateway: DarkLendingGateway?,
) {
    var positions by mutableStateOf<List<LendingPositionView>?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var selectedCounterpartyId by mutableStateOf<CounterpartyId?>(null)
        private set
    var detail by mutableStateOf<LendingPositionView?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailError by mutableStateOf<String?>(null)
        private set
    var detailRequestToken: Int by mutableStateOf(0)
        private set

    suspend fun load(): DarkLendingPositionsResult {
        // Invalidate any in-flight detail lookup so its stale response cannot overwrite the
        // reloaded positions. Clear detailLoading immediately so a cancelled/failed reload can
        // never leave the expanded row spinning forever.
        detailRequestToken += 1
        val invalidatedToken = detailRequestToken
        detailLoading = false
        loading = true
        loadError = null
        val active = gateway
        if (active == null) {
            loading = false
            positions = null
            loadError = DARK_LENDING_POSITIONS_UNWIRED_TEXT
            return DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
        }
        val result =
            try {
                active.listPositions()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
            } finally {
                loading = false
            }
        when (result) {
            is DarkLendingPositionsResult.Loaded -> {
                positions = result.positions
                loadError = null
                val selected = selectedCounterpartyId
                if (selected != null && detailRequestToken == invalidatedToken) {
                    // Re-run the detail lookup for the still-expanded counterparty after reload.
                    inspect(selected)
                }
            }
            is DarkLendingPositionsResult.Unavailable -> {
                positions = null
                loadError = result.message
                clearSelection()
            }
        }
        return result
    }

    suspend fun inspect(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
        selectedCounterpartyId = counterpartyId
        val token = ++detailRequestToken
        detailLoading = true
        detailError = null
        val active = gateway
        if (active == null) {
            if (isCurrentDetailRequest(token, counterpartyId)) {
                detailLoading = false
                detail = null
                detailError = DARK_LENDING_POSITIONS_UNWIRED_TEXT
            }
            return DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
        }
        val result =
            try {
                active.findPosition(counterpartyId)
            } catch (cancelled: CancellationException) {
                if (isCurrentDetailRequest(token, counterpartyId)) detailLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
            }
        if (!isCurrentDetailRequest(token, counterpartyId)) return result
        detailLoading = false
        when (result) {
            is DarkLendingPositionLookupResult.Found -> {
                detail = result.position
                detailError = null
            }
            DarkLendingPositionLookupResult.NotFound -> {
                detail = null
                detailError = DARK_LENDING_POSITION_DETAIL_NOT_FOUND_TEXT
            }
            is DarkLendingPositionLookupResult.Unavailable -> {
                detail = null
                detailError = result.message
            }
        }
        return result
    }

    fun clearSelection() {
        detailRequestToken += 1
        selectedCounterpartyId = null
        detail = null
        detailLoading = false
        detailError = null
    }

    private fun isCurrentDetailRequest(
        token: Int,
        counterpartyId: CounterpartyId,
    ): Boolean = token == detailRequestToken && selectedCounterpartyId == counterpartyId
}
