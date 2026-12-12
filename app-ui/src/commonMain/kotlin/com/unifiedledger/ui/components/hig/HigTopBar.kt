package com.unifiedledger.ui.components.hig

/**
 * §9.1 的返回态文案 `‹ 首页`.
 *
 * **D-375 批 3（2026-12-12）：顶栏本体已退役。** The top-bar composable, its glass icon buttons and its
 * inline-toolbar fill had no call sites left once every page moved to the new family, so they are gone.
 * This one-word projection survives because two callers still read it: the catalogue page's 返回 row
 * ([com.unifiedledger.ui.hig.screens.higCatalogManagementBackText]) and `HigShellPresentationTest`,
 * which both pin the §9.1 wording against the shell's tab label.
 */
internal fun higTopBarBackText(backLabel: String): String = "‹ $backLabel"
