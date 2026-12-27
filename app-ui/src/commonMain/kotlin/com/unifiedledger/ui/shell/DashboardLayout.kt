package com.unifiedledger.ui.shell

import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.AppearancePreferences

/**
 * Stable key of one independent Insights dashboard module. Only the four existing Insights
 * modules take part in [DashboardLayout]; the Assets theme renders current asset balances
 * directly and no layout entry ever stores an amount.
 */
internal enum class DashboardModule(
    val key: String,
    val title: String,
) {
    SUMMARY("summary", "洞察摘要"),
    TREND("trend", "近月趋势"),
    CATEGORY("category", "分类占比"),
    BUDGET("budget", "月度预算"),
    ;

    companion object {
        fun fromKey(key: String): DashboardModule? = entries.firstOrNull { module -> module.key == key }
    }
}

/** Top-level Insights themes in their fixed selector order. */
internal enum class DashboardTheme(
    val label: String,
) {
    OVERVIEW("总览"),
    EXPENSE("消费"),
    INCOME("收入"),
    ASSETS("资产"),
    BUDGET("预算"),
    ;

    companion object {
        val default: DashboardTheme = OVERVIEW
        val selectorLabels: List<String> get() = entries.map { theme -> theme.label }
    }
}

/**
 * The modules one theme can render. Assets is a dedicated current-balance theme and
 * intentionally has no layout module: it never consumes report or trend data and never
 * fabricates a historical asset series.
 */
internal fun dashboardThemeModules(theme: DashboardTheme): List<DashboardModule> =
    when (theme) {
        DashboardTheme.OVERVIEW -> listOf(DashboardModule.SUMMARY, DashboardModule.TREND)
        DashboardTheme.EXPENSE,
        DashboardTheme.INCOME,
        -> listOf(DashboardModule.CATEGORY)
        DashboardTheme.ASSETS -> emptyList()
        DashboardTheme.BUDGET -> listOf(DashboardModule.BUDGET)
    }

/** Trend reads a monthly series and budget is a natural-month limit; both only render in months. */
internal fun dashboardModuleSupportsPeriod(
    module: DashboardModule,
    periodKind: P806PeriodKind,
): Boolean =
    when (module) {
        DashboardModule.TREND,
        DashboardModule.BUDGET,
        -> periodKind == P806PeriodKind.MONTH
        DashboardModule.SUMMARY,
        DashboardModule.CATEGORY,
        -> true
    }

/** Visible modules that can actually render for [periodKind]; monthly-only modules drop out of years. */
internal fun dashboardPeriodVisibleModules(
    visibleModules: List<DashboardModule>,
    periodKind: P806PeriodKind,
): List<DashboardModule> = visibleModules.filter { module -> dashboardModuleSupportsPeriod(module, periodKind) }

/**
 * One persisted module preference: stable key plus explicit visibility. The list order in
 * [DashboardLayout] is the display order. No amount, currency or ledger data can be stored.
 */
internal data class DashboardModulePreference(
    val key: String,
    val visible: Boolean = true,
)

internal data class DashboardLayout(
    val modules: List<DashboardModulePreference>,
) {
    val orderedKeys: List<String> get() = modules.map { preference -> preference.key }

    fun isVisible(module: DashboardModule): Boolean = modules.firstOrNull { preference -> preference.key == module.key }?.visible ?: true

    fun visibleModules(): List<DashboardModule> = modules.filter { preference -> preference.visible }.mapNotNull { preference -> DashboardModule.fromKey(preference.key) }

    fun visibleModulesFor(theme: DashboardTheme): List<DashboardModule> {
        val allowed = dashboardThemeModules(theme)
        if (allowed.isEmpty()) return emptyList()
        return visibleModules().filter { module -> module in allowed }
    }

    fun setVisible(
        module: DashboardModule,
        visible: Boolean,
    ): DashboardLayout =
        copy(
            modules =
                modules.map { preference ->
                    if (preference.key == module.key) preference.copy(visible = visible) else preference
                },
        )

    fun moveUp(module: DashboardModule): DashboardLayout = move(module, -1)

    fun moveDown(module: DashboardModule): DashboardLayout = move(module, 1)

    private fun move(
        module: DashboardModule,
        offset: Int,
    ): DashboardLayout {
        val index = modules.indexOfFirst { preference -> preference.key == module.key }
        val target = index + offset
        if (index < 0 || target !in modules.indices) return this
        val reordered = modules.toMutableList()
        val item = reordered.removeAt(index)
        reordered.add(target, item)
        return copy(modules = reordered)
    }

    /** Versioned key/visibility-only encoding; never carries amounts or ledger identity. */
    fun encode(): String {
        val body =
            DashboardLayout.reconcile(modules).modules.joinToString(separator = ",") { preference ->
                "${preference.key}=${if (preference.visible) "1" else "0"}"
            }
        return "$STORAGE_PREFIX$body"
    }

    companion object {
        const val STORAGE_VERSION: String = "v1"
        const val STORAGE_PREFIX: String = "$STORAGE_VERSION:"
        private const val VISIBLE_TOKEN: String = "1"
        private const val HIDDEN_TOKEN: String = "0"

        fun defaults(): DashboardLayout = DashboardLayout(DashboardModule.entries.map { module -> DashboardModulePreference(module.key, visible = true) })

        /**
         * Reconciles arbitrary decoded entries into a canonical layout: unknown keys are dropped,
         * duplicate keys keep the first occurrence, and missing known modules are appended in the
         * default order with default visibility. Never throws.
         */
        fun reconcile(modules: List<DashboardModulePreference>): DashboardLayout {
            val reconciled = ArrayList<DashboardModulePreference>(DashboardModule.entries.size)
            val seen = HashSet<String>()
            for (preference in modules) {
                val module = DashboardModule.fromKey(preference.key) ?: continue
                if (!seen.add(module.key)) continue
                reconciled.add(DashboardModulePreference(module.key, preference.visible))
            }
            for (module in DashboardModule.entries) {
                if (seen.add(module.key)) {
                    reconciled.add(DashboardModulePreference(module.key, visible = true))
                }
            }
            return DashboardLayout(reconciled)
        }

        /**
         * Defensive decode for the opaque preference string. A missing, unknown-version or corrupt
         * value falls back to [defaults] instead of throwing or blocking the Insights screen.
         */
        fun decode(stored: String?): DashboardLayout {
            val raw = stored?.trim().orEmpty()
            if (raw.isEmpty() || !raw.startsWith(STORAGE_PREFIX)) return defaults()
            val body = raw.removePrefix(STORAGE_PREFIX)
            if (body.isEmpty()) return defaults()
            val parsed = ArrayList<DashboardModulePreference>()
            for (token in body.split(',')) {
                val trimmed = token.trim()
                if (trimmed.isEmpty()) continue
                val separator = trimmed.indexOf('=')
                if (separator <= 0 || separator != trimmed.lastIndexOf('=')) continue
                val key = trimmed.substring(0, separator)
                val visibleToken = trimmed.substring(separator + 1)
                val visible =
                    when (visibleToken) {
                        VISIBLE_TOKEN -> true
                        HIDDEN_TOKEN -> false
                        else -> continue
                    }
                if (DashboardModule.fromKey(key) == null) continue
                parsed.add(DashboardModulePreference(key, visible))
            }
            if (parsed.isEmpty()) return defaults()
            return reconcile(parsed)
        }
    }
}

/** Immutable edit-dashboard draft: [current] changes never touch [original] until save. */
internal data class DashboardLayoutDraft(
    val original: DashboardLayout,
    val current: DashboardLayout,
) {
    val hasChanges: Boolean get() = current != original

    fun setVisible(
        module: DashboardModule,
        visible: Boolean,
    ): DashboardLayoutDraft = copy(current = current.setVisible(module, visible))

    fun toggleVisibility(module: DashboardModule): DashboardLayoutDraft = setVisible(module, !current.isVisible(module))

    fun moveUp(module: DashboardModule): DashboardLayoutDraft = copy(current = current.moveUp(module))

    fun moveDown(module: DashboardModule): DashboardLayoutDraft = copy(current = current.moveDown(module))

    fun restoreDefaults(): DashboardLayoutDraft = copy(current = DashboardLayout.defaults())

    /** Cancel drops every draft edit and yields the layout that was in force before editing. */
    fun cancel(): DashboardLayout = original

    /** Save yields the edited layout to persist. */
    fun save(): DashboardLayout = current

    companion object {
        fun of(layout: DashboardLayout): DashboardLayoutDraft = DashboardLayoutDraft(original = layout, current = layout)
    }
}

/** Reads the saved layout through the existing appearance/preferences port, fail-closed. */
internal fun loadDashboardLayout(preferences: AppearancePreferences): DashboardLayout = DashboardLayout.decode(preferences.dashboardLayout())

/** Persists only the encoded stable keys/order/visibility through the appearance preferences port. */
internal fun saveDashboardLayout(
    preferences: AppearancePreferences,
    layout: DashboardLayout,
) {
    preferences.setDashboardLayout(layout.encode())
}
