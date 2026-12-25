package com.unifiedledger.ui.shell

import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.domain.CounterpartyId

internal const val DARK_LENDING_POSITIONS_TITLE = "借贷往来"
internal const val DARK_LENDING_POSITIONS_LOADING_TEXT = "正在读取借贷往来…"
internal const val DARK_LENDING_POSITIONS_FAILED_TEXT = "借贷往来读取失败，请稍后再试"
internal const val DARK_LENDING_POSITIONS_UNWIRED_TEXT = "当前版本暂不支持借贷往来"
internal const val DARK_LENDING_POSITIONS_EMPTY_TEXT = "暂无借贷往来。"
internal const val DARK_LENDING_POSITION_DETAIL_LOADING_TEXT = "正在读取往来记录…"
internal const val DARK_LENDING_POSITION_DETAIL_NOT_FOUND_TEXT = "未找到该往来对象的借贷记录"
internal const val DARK_LENDING_HISTORY_EMPTY_TEXT = "暂无往来记录"
internal const val DARK_LENDING_START_LEND_TEXT = "去借出"
internal const val DARK_LENDING_START_COLLECT_TEXT = "去收回"
internal const val DARK_LENDING_MASKED_AMOUNT_TEXT = "••••"

sealed interface DarkLendingPositionsResult {
    data class Loaded(
        val positions: List<LendingPositionView>,
    ) : DarkLendingPositionsResult

    data class Unavailable(
        val message: String,
    ) : DarkLendingPositionsResult
}

sealed interface DarkLendingPositionLookupResult {
    data class Found(
        val position: LendingPositionView,
    ) : DarkLendingPositionLookupResult

    data object NotFound : DarkLendingPositionLookupResult

    data class Unavailable(
        val message: String,
    ) : DarkLendingPositionLookupResult
}

interface DarkLendingGateway {
    /** True when the active ledger facade exposes the lending read port (pure probe, never a read). */
    val available: Boolean
        get() = true

    suspend fun listPositions(): DarkLendingPositionsResult

    suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult
}
