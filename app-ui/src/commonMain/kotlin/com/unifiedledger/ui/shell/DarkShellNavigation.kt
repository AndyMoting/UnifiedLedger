package com.unifiedledger.ui.shell

enum class DarkShellTab(
    val label: String,
    val placeholderText: String,
) {
    LEDGER("账本", "账本（占位）"),
    CALENDAR("日历", "日历（占位）"),
    INSIGHTS("洞察", "洞察（占位）"),
    ASSETS("资产", "资产（占位）"),
}

internal const val DARK_MINE_LABEL = "我的"

internal const val DARK_MINE_PLACEHOLDER = "我的（占位）"

internal val darkShellMineAvatarTabs: Set<DarkShellTab> = DarkShellTab.entries.toSet()

/** Restores a saved tab name; an unknown legacy value falls back to the ledger instead of shifting indices. */
internal fun darkShellTabForName(name: String?): DarkShellTab = DarkShellTab.entries.firstOrNull { tab -> tab.name == name } ?: DarkShellTab.LEDGER

internal fun darkShellTabForDockIndex(index: Int): DarkShellTab? = DarkShellTab.entries.getOrNull(index)

/** The single top-right shell action for each tab; the calendar adds none of its own. */
internal enum class DarkShellTopAction {
    NONE,
    QUICK_ENTRY,
    CREATE_ACCOUNT,
}

internal fun darkShellTopAction(
    tab: DarkShellTab,
    assetsCanCreate: Boolean,
): DarkShellTopAction =
    when (tab) {
        DarkShellTab.LEDGER -> DarkShellTopAction.QUICK_ENTRY
        DarkShellTab.ASSETS -> if (assetsCanCreate) DarkShellTopAction.CREATE_ACCOUNT else DarkShellTopAction.NONE
        DarkShellTab.CALENDAR,
        DarkShellTab.INSIGHTS,
        -> DarkShellTopAction.NONE
    }

data class DarkShellNavigation(
    val selectedTab: DarkShellTab = DarkShellTab.LEDGER,
    val showMine: Boolean = false,
) {
    fun selectTab(tab: DarkShellTab): DarkShellNavigation = copy(selectedTab = tab, showMine = false)

    fun openMine(): DarkShellNavigation = copy(showMine = true)

    fun closeMine(): DarkShellNavigation = copy(showMine = false)
}
