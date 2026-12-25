package com.unifiedledger.ui.shell

enum class DarkShellTab(
    val label: String,
    val placeholderText: String,
) {
    LEDGER("账本", "账本（占位）"),
    ASSETS("资产", "资产（占位）"),
    INSIGHTS("洞察", "洞察（占位）"),
}

internal const val DARK_MINE_LABEL = "我的"

internal const val DARK_MINE_PLACEHOLDER = "我的（占位）"

internal val darkShellMineAvatarTabs: Set<DarkShellTab> = DarkShellTab.entries.toSet()

data class DarkShellNavigation(
    val selectedTab: DarkShellTab = DarkShellTab.LEDGER,
    val showMine: Boolean = false,
) {
    fun selectTab(tab: DarkShellTab): DarkShellNavigation = copy(selectedTab = tab, showMine = false)

    fun openMine(): DarkShellNavigation = copy(showMine = true)

    fun closeMine(): DarkShellNavigation = copy(showMine = false)
}
