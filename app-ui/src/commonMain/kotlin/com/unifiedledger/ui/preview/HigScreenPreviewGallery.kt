package com.unifiedledger.ui.preview

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.ActivityKindCount
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCategoryCurrencyTotal
import com.unifiedledger.application.MonthlyCategoryTotal
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.FlowRowsView
import com.unifiedledger.ui.InMemoryAppearancePreferences
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.hig.screens.HigAccountsScreen
import com.unifiedledger.ui.hig.screens.HigAnalysisScreen
import com.unifiedledger.ui.hig.screens.HigHomeScreen
import com.unifiedledger.ui.hig.settings.HigSettingsScreen
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.miuix.MiuixShell
import com.unifiedledger.ui.theme.HigShape
import com.unifiedledger.ui.theme.HigType
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.higColorScheme
import com.unifiedledger.ui.theme.uiTokensFor
import kotlinx.datetime.YearMonth
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.time.Instant

/**
 * Synthetic-only preview gallery for the four core HIG tabs.
 *
 * The fixtures below are deliberately generic: a sample ledger with 储蓄卡 / 现金 / 信用卡 and the
 * 餐饮 / 日用 / 交通 / 工资 categories. No real account, merchant, bank or personal data is used,
 * and every amount stays an exact `Long` minor-unit value (never a binary floating-point type).
 *
 * Each entry point composes the SAME screen the production HIG shell composes, under the Android
 * presentation profile and the HIG design family, so a Compose preview shows the current layout,
 * spacing and colours instead of a re-implementation of them.
 */

private val PREVIEW_CNY = CurrencyUnit("CNY", 2)
private val PREVIEW_LEDGER_ID = LedgerId("preview-ledger")
private val PREVIEW_MONTH = YearMonth(2026, 12)
private val PREVIEW_SELECTABLE_MONTHS =
    listOf(
        YearMonth(2026, 10),
        YearMonth(2026, 11),
        YearMonth(2026, 12),
    )

private val PREVIEW_ACCOUNT_NAMES: Map<AccountId, String> =
    mapOf(
        AccountId("asset-bank-card") to "储蓄卡",
        AccountId("asset-cash") to "现金",
        AccountId("liability-credit-card") to "信用卡",
        AccountId("expense-food") to "餐饮",
        AccountId("expense-daily") to "日用",
        AccountId("expense-transport") to "交通",
        AccountId("income-salary") to "工资",
    )

private val PREVIEW_ACCOUNTS: List<Account> =
    listOf(
        previewAccount("asset-bank-card", AccountKind.ASSET, realAccount = true, name = "储蓄卡"),
        previewAccount("asset-cash", AccountKind.ASSET, realAccount = true, name = "现金"),
        previewAccount("liability-credit-card", AccountKind.LIABILITY, realAccount = true, name = "信用卡"),
        previewAccount("expense-food", AccountKind.EXPENSE, realAccount = false, name = "餐饮"),
        previewAccount("expense-daily", AccountKind.EXPENSE, realAccount = false, name = "日用"),
        previewAccount("expense-transport", AccountKind.EXPENSE, realAccount = false, name = "交通"),
        previewAccount("income-salary", AccountKind.INCOME, realAccount = false, name = "工资"),
    )

private val PREVIEW_CATEGORIES: List<Category> =
    listOf(
        previewCategory("cat-food", "餐饮", "expense-food", CategoryKind.EXPENSE),
        previewCategory("cat-daily", "日用", "expense-daily", CategoryKind.EXPENSE),
        previewCategory("cat-transport", "交通", "expense-transport", CategoryKind.EXPENSE),
        previewCategory("cat-salary", "工资", "income-salary", CategoryKind.INCOME),
    )

private val PREVIEW_CATALOG: LedgerCatalog = previewCatalog()

private val PREVIEW_MANAGEABLE_ACCOUNTS: List<ManageableAccountView> =
    listOf(
        previewManageableAccount("asset-bank-card", "储蓄卡", AccountKind.ASSET),
        previewManageableAccount("asset-cash", "现金", AccountKind.ASSET),
        previewManageableAccount("liability-credit-card", "信用卡", AccountKind.LIABILITY),
    )

private val PREVIEW_CATALOG_SNAPSHOT: CatalogSnapshotView =
    CatalogSnapshotView(
        catalogVersion = 1,
        manageableAccounts = PREVIEW_MANAGEABLE_ACCOUNTS,
        categories =
            listOf(
                previewCategoryView("cat-food", "餐饮", "expense-food", CategoryKind.EXPENSE),
                previewCategoryView("cat-daily", "日用", "expense-daily", CategoryKind.EXPENSE),
                previewCategoryView("cat-transport", "交通", "expense-transport", CategoryKind.EXPENSE),
                previewCategoryView("cat-salary", "工资", "income-salary", CategoryKind.INCOME),
            ),
    )

private val PREVIEW_BALANCES: List<AccountCurrencyBalance> =
    listOf(
        previewBalance("asset-bank-card", ledgerSignedMinorUnits = 1_245_000L, displayMinorUnits = 1_245_000L),
        previewBalance("asset-cash", ledgerSignedMinorUnits = 32_000L, displayMinorUnits = 32_000L),
        previewBalance("liability-credit-card", ledgerSignedMinorUnits = -128_400L, displayMinorUnits = 128_400L),
    )

private val PREVIEW_STATE: LedgerCurrentState =
    LedgerCurrentState(
        ledgerId = PREVIEW_LEDGER_ID,
        transactions = emptyList(),
        balances = PREVIEW_BALANCES,
        accountNames = PREVIEW_ACCOUNT_NAMES,
        transactionTotal = 4,
        activityKindCounts =
            listOf(
                ActivityKindCount(TransactionKind.EXPENSE, 3),
                ActivityKindCount(TransactionKind.INCOME, 1),
            ),
    )

private val PREVIEW_EXPENSE_CATEGORIES: List<MonthlyCategoryTotal> =
    listOf(
        previewCategoryTotal("cat-food", "餐饮", 3_500L),
        previewCategoryTotal("cat-daily", "日用", 12_800L),
        previewCategoryTotal("cat-transport", "交通", 600L),
    )

private val PREVIEW_INCOME_CATEGORIES: List<MonthlyCategoryTotal> =
    listOf(previewCategoryTotal("cat-salary", "工资", 1_200_000L))

private val PREVIEW_MONTHLY_ACTIVITY: MonthlyActivity = previewMonthlyActivity(PREVIEW_MONTH, 16_900L)

private val PREVIEW_TREND: MonthlyTrend =
    MonthlyTrend(
        ledgerId = PREVIEW_LEDGER_ID,
        window =
            listOf(
                YearMonth(2026, 10),
                YearMonth(2026, 11),
                YearMonth(2026, 12),
            ),
        months =
            listOf(
                previewMonthlyActivity(YearMonth(2026, 10), 42_000L),
                previewMonthlyActivity(YearMonth(2026, 11), 28_500L),
                previewMonthlyActivity(YearMonth(2026, 12), 16_900L),
            ),
    )

private val PREVIEW_FLOW_ROWS: FlowRowsView =
    FlowRowsView(
        rows =
            listOf(
                previewExpenseRow(
                    id = "tx-lunch",
                    note = "午餐",
                    day = 14,
                    amountMinorUnits = 3_500L,
                    paymentAccountId = "asset-bank-card",
                    expenseAccountId = "expense-food",
                ),
                previewExpenseRow(
                    id = "tx-groceries",
                    note = "超市采购",
                    day = 13,
                    amountMinorUnits = 12_800L,
                    paymentAccountId = "liability-credit-card",
                    expenseAccountId = "expense-daily",
                ),
                previewExpenseRow(
                    id = "tx-commute",
                    note = "通勤地铁",
                    day = 12,
                    amountMinorUnits = 600L,
                    paymentAccountId = "asset-cash",
                    expenseAccountId = "expense-transport",
                ),
                previewIncomeRow(
                    id = "tx-salary",
                    note = "工资",
                    day = 10,
                    amountMinorUnits = 1_200_000L,
                    depositAccountId = "asset-bank-card",
                ),
            ),
        total = 4,
        nextCursor = null,
    )

private val PREVIEW_SUMMARIZER: SummarizeLedgerActivity = SummarizeLedgerActivity(PREVIEW_CATALOG)

/** The shared preview shell: Android presentation profile, HIG design family and the asked appearance. */
@Composable
private fun HigPreviewFrame(
    appearance: AppearanceMode,
    content: @Composable () -> Unit,
) {
    val dark = isDarkAppearance(appearance)
    val tokens = uiTokensFor(UiDesignFamily.HIG, dark)
    val colorSchemeMode =
        when (appearance) {
            AppearanceMode.FollowSystem -> ColorSchemeMode.System
            AppearanceMode.Light -> ColorSchemeMode.Light
            AppearanceMode.Dark -> ColorSchemeMode.Dark
        }
    val controller = remember(appearance) { ThemeController(colorSchemeMode = colorSchemeMode) }
    CompositionLocalProvider(
        LocalUiPresentationProfile provides UiPresentationProfile.ANDROID,
        LocalAmountMask provides false,
        LocalAppearancePreferences provides remember(appearance) { InMemoryAppearancePreferences(appearance = appearance) },
        LocalUiTokens provides tokens,
    ) {
        MiuixTheme(controller = controller) {
            MaterialTheme(
                colorScheme = higColorScheme(tokens, dark),
                typography = HigType.typography,
                shapes = HigShape.shapes,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun HigTabbedPreviewFrame(
    selectedTab: P503Tab,
    appearance: AppearanceMode,
    content: @Composable () -> Unit,
) {
    HigPreviewFrame(appearance) {
        MiuixShell(
            selectedTab = selectedTab,
            onSelectTab = {},
            onStartNewExpense = {},
            shellPage = null,
            pendingReconciliationCount = null,
            onAddAccount = if (selectedTab == P503Tab.ACCOUNTS) ({}) else null,
            drawerState = rememberDrawerState(DrawerValue.Closed),
            drawerContent = {},
            content = content,
        )
    }
}

/** The HIG home tab inside the real Miuix floating shell, with all wired controls visible. */
@Composable
fun HigHomePreviewContent(appearance: AppearanceMode = AppearanceMode.Light) {
    HigTabbedPreviewFrame(selectedTab = P503Tab.HOME, appearance = appearance) {
        HigHomeScreen(
            state = PREVIEW_STATE,
            showMonthlyRegion = true,
            selectedMonth = PREVIEW_MONTH,
            resolvedCurrentMonth = PREVIEW_MONTH,
            selectableMonths = PREVIEW_SELECTABLE_MONTHS,
            monthlyActivity = PREVIEW_MONTHLY_ACTIVITY,
            flowRows = PREVIEW_FLOW_ROWS,
            onOpenSearch = {},
            onOpenCalendar = {},
            onOpenTags = {},
            onOpenMerchants = {},
            catalogSnapshot = PREVIEW_CATALOG_SNAPSHOT,
            ledgerCatalog = PREVIEW_CATALOG,
            onOpenLedgerPicker = {},
            targetCurrency = PREVIEW_CNY,
        )
    }
}

/** The HIG accounts tab inside the real Miuix floating shell. */
@Composable
fun HigAccountsPreviewContent(appearance: AppearanceMode = AppearanceMode.Light) {
    HigTabbedPreviewFrame(selectedTab = P503Tab.ACCOUNTS, appearance = appearance) {
        HigAccountsScreen(
            state =
                P503AppState.OverviewEmpty(
                    state = PREVIEW_STATE,
                    catalogSnapshot = PREVIEW_CATALOG_SNAPSHOT,
                ),
            onEvent = {},
        )
    }
}

/** The HIG analysis tab inside the real Miuix floating shell. */
@Composable
fun HigAnalysisPreviewContent(appearance: AppearanceMode = AppearanceMode.Light) {
    HigTabbedPreviewFrame(selectedTab = P503Tab.ANALYSIS, appearance = appearance) {
        HigAnalysisScreen(
            state = PREVIEW_STATE,
            summarizeActivity = PREVIEW_SUMMARIZER,
            showMonthlyRegion = true,
            selectedMonth = PREVIEW_MONTH,
            resolvedCurrentMonth = PREVIEW_MONTH,
            selectableMonths = PREVIEW_SELECTABLE_MONTHS,
            monthlyActivity = PREVIEW_MONTHLY_ACTIVITY,
            trend = PREVIEW_TREND,
            targetCurrency = PREVIEW_CNY,
            onOpenReportDrilldown = {},
            onOpenCalendar = {},
            onOpenBudgetConfig = {},
            onOpenMerchantAccumulation = {},
            scrollState = rememberScrollState(),
        )
    }
}

/** The HIG settings page (外观与显示) with the asked appearance selected. */
@Composable
fun HigSettingsPreviewContent(appearance: AppearanceMode = AppearanceMode.Light) {
    HigPreviewFrame(appearance) {
        HigSettingsScreen(
            onBack = {},
            onSelectAppearanceMode = {},
            onToggleAmountMask = {},
        )
    }
}

private fun previewAccount(
    id: String,
    kind: AccountKind,
    realAccount: Boolean,
    name: String,
): Account =
    Account(
        id = AccountId(id),
        ledgerId = PREVIEW_LEDGER_ID,
        kind = kind,
        currency = PREVIEW_CNY,
        ownedByUser = true,
        realAccount = realAccount,
        name = name,
    )

private fun previewCategory(
    id: String,
    name: String,
    postingAccountId: String,
    kind: CategoryKind,
): Category =
    Category(
        id = CategoryId(id),
        ledgerId = PREVIEW_LEDGER_ID,
        parentId = null,
        postingAccountId = AccountId(postingAccountId),
        active = true,
        kind = kind,
        name = name,
    )

private fun previewCategoryView(
    id: String,
    name: String,
    postingAccountId: String,
    kind: CategoryKind,
): CategoryTreeView =
    CategoryTreeView(
        categoryId = CategoryId(id),
        parentId = null,
        name = name,
        kind = kind,
        active = true,
        postingAccountId = AccountId(postingAccountId),
    )

private fun previewManageableAccount(
    id: String,
    name: String,
    kind: AccountKind,
): ManageableAccountView =
    ManageableAccountView(
        accountId = AccountId(id),
        name = name,
        kind = kind,
        currency = PREVIEW_CNY,
        active = true,
        balanceMinorUnits = null,
    )

private fun previewBalance(
    accountId: String,
    ledgerSignedMinorUnits: Long,
    displayMinorUnits: Long,
): AccountCurrencyBalance =
    AccountCurrencyBalance(
        accountId = AccountId(accountId),
        currency = PREVIEW_CNY,
        ledgerSignedMinorUnits = ledgerSignedMinorUnits,
        displayMinorUnits = displayMinorUnits,
    )

private fun previewCatalog(): LedgerCatalog =
    when (val result = LedgerCatalog.create(accounts = PREVIEW_ACCOUNTS, categories = PREVIEW_CATEGORIES)) {
        is DomainResult.Success -> result.value
        is DomainResult.Failure -> error("synthetic preview catalog is inconsistent")
    }

private fun previewCategoryTotal(
    id: String,
    name: String,
    positiveMinorUnits: Long,
): MonthlyCategoryTotal =
    MonthlyCategoryTotal(
        categoryId = CategoryId(id),
        categoryName = name,
        totals = listOf(MonthlyCategoryCurrencyTotal(PREVIEW_CNY, positiveMinorUnits, 0L)),
        children = emptyList(),
    )

private fun previewMonthlyActivity(
    month: YearMonth,
    netExpenseMinorUnits: Long,
): MonthlyActivity =
    MonthlyActivity(
        ledgerId = PREVIEW_LEDGER_ID,
        month = month,
        currencies =
            listOf(
                MonthlyCurrencyActivity(
                    currency = PREVIEW_CNY,
                    ordinaryIncomeMinorUnits = 1_200_000L,
                    netExpenseMinorUnits = netExpenseMinorUnits,
                    balanceMinorUnits = 1_200_000L - netExpenseMinorUnits,
                    positiveExpenseMinorUnits = netExpenseMinorUnits,
                    refundMinorUnits = 0L,
                    transactionCount = 4,
                    countByKind =
                        mapOf(
                            TransactionKind.EXPENSE to 3,
                            TransactionKind.INCOME to 1,
                        ),
                ),
            ),
        expenseCategories = PREVIEW_EXPENSE_CATEGORIES,
        incomeCategories = PREVIEW_INCOME_CATEGORIES,
    )

private fun previewExpenseRow(
    id: String,
    note: String,
    day: Int,
    amountMinorUnits: Long,
    paymentAccountId: String,
    expenseAccountId: String,
): LedgerEntryRow =
    LedgerEntryRow(
        transactionId = TransactionId(id),
        currentVersionId = TransactionVersionId("$id-v1"),
        kind = TransactionKind.EXPENSE,
        occurredAt = previewInstant(day),
        statisticsAt = previewInstant(day),
        note = note,
        postings =
            listOf(
                Posting(
                    id = PostingId("$id-payment"),
                    accountId = AccountId(paymentAccountId),
                    amount = Money.ofMinor(-amountMinorUnits, PREVIEW_CNY),
                ),
                Posting(
                    id = PostingId("$id-expense"),
                    accountId = AccountId(expenseAccountId),
                    amount = Money.ofMinor(amountMinorUnits, PREVIEW_CNY),
                ),
            ),
    )

private fun previewIncomeRow(
    id: String,
    note: String,
    day: Int,
    amountMinorUnits: Long,
    depositAccountId: String,
): LedgerEntryRow =
    LedgerEntryRow(
        transactionId = TransactionId(id),
        currentVersionId = TransactionVersionId("$id-v1"),
        kind = TransactionKind.INCOME,
        occurredAt = previewInstant(day),
        statisticsAt = previewInstant(day),
        note = note,
        postings =
            listOf(
                Posting(
                    id = PostingId("$id-income"),
                    accountId = AccountId("income-salary"),
                    amount = Money.ofMinor(-amountMinorUnits, PREVIEW_CNY),
                ),
                Posting(
                    id = PostingId("$id-deposit"),
                    accountId = AccountId(depositAccountId),
                    amount = Money.ofMinor(amountMinorUnits, PREVIEW_CNY),
                ),
            ),
    )

private fun previewInstant(day: Int): Instant {
    val paddedDay = day.toString().padStart(2, '0')
    return Instant.parse("2026-12-${paddedDay}T04:30:00Z")
}
