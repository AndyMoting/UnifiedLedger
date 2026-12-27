package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.P806AccountRequest
import com.unifiedledger.application.P806AccountSnapshot
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * Verifies that `p806AccountPostingsPage` projects `category_name` deterministically for
 * categorized expense and income transactions and leaves it `null` for transfers.
 */
class P806AccountFlowCategoryNameTest {
    private val ledgerId = LedgerId("ledger-p806-account-cat")
    private val cny = CurrencyUnit("CNY", 2)
    private val cash = AccountId("asset-cash")
    private val savings = AccountId("asset-savings")
    private val breakfast = AccountId("expense-breakfast")
    private val salary = AccountId("income-salary")
    private val foodParent = CategoryId("cat-food")
    private val breakfastLeaf = CategoryId("cat-breakfast")
    private val salaryParent = CategoryId("cat-salary")
    private val salaryLeaf = CategoryId("cat-salary-leaf")

    @Test
    fun accountPostingsPageReturnsCategoryNameForExpenseAndIncomeAndNullForTransfer() {
        val path: Path = Files.createTempFile("p806-account-category-", ".db")
        Files.deleteIfExists(path)
        val driver = JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}")
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val version = 7L
            database.transaction {
                seedCatalog(driver, version)
                insertTransaction(
                    driver = driver,
                    id = "tx-expense",
                    kind = "EXPENSE",
                    stamp = "2026-12-01T08:00:00Z",
                    postings = listOf(breakfast to 1_800L, cash to -1_800L),
                )
                insertTransaction(
                    driver = driver,
                    id = "tx-income",
                    kind = "INCOME",
                    stamp = "2026-12-02T09:00:00Z",
                    postings = listOf(salary to -50_000L, cash to 50_000L),
                )
                insertTransaction(
                    driver = driver,
                    id = "tx-transfer",
                    kind = "ACCOUNT_TRANSFER",
                    stamp = "2026-12-03T10:00:00Z",
                    postings = listOf(savings to 10_000L, cash to -10_000L),
                )
            }

            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            val result =
                adapter.readAccountPostingsSnapshot(
                    P806AccountRequest(ledgerId = ledgerId, accountId = cash, expectedCatalogVersion = version),
                )
            val snapshot = assertIs<P806SnapshotResult.Success<P806AccountSnapshot>>(result).snapshot
            val byTx = snapshot.page.rows.associateBy { it.transactionId.value }
            assertEquals(3, byTx.size)
            assertEquals("早餐", byTx.getValue("tx-expense").categoryName)
            assertEquals("工资", byTx.getValue("tx-income").categoryName)
            assertNull(byTx.getValue("tx-transfer").categoryName)
        } finally {
            driver.close()
            Files.deleteIfExists(path)
        }
    }

    private fun seedCatalog(
        driver: SqlDriver,
        version: Long,
    ) {
        exec(driver, "INSERT INTO catalog_version (ledger_id, version) VALUES ('${ledgerId.value}', $version)")
        val accounts =
            listOf(
                Triple(cash, "现金", "ASSET") to (1 to 1),
                Triple(savings, "储蓄卡", "ASSET") to (1 to 1),
                Triple(breakfast, "早餐账户", "EXPENSE") to (0 to 0),
                Triple(salary, "工资账户", "INCOME") to (0 to 0),
            )
        accounts.forEach { (triple, flags) ->
            val (id, name, kind) = triple
            val (owned, real) = flags
            exec(
                driver,
                "INSERT INTO catalog_account (ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                    "VALUES ('${ledgerId.value}', '${id.value}', '$name', '$kind', '${cny.code}', ${cny.precision}, $owned, $real, NULL, 0, 1)",
            )
        }
        exec(
            driver,
            "INSERT INTO catalog_category (ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('${ledgerId.value}', '${foodParent.value}', 'EXPENSE', NULL, NULL, 1)",
        )
        exec(
            driver,
            "INSERT INTO catalog_category (ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('${ledgerId.value}', '${breakfastLeaf.value}', 'EXPENSE', '${foodParent.value}', '${breakfast.value}', 1)",
        )
        exec(
            driver,
            "INSERT INTO catalog_category (ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('${ledgerId.value}', '${salaryParent.value}', 'INCOME', NULL, NULL, 1)",
        )
        exec(
            driver,
            "INSERT INTO catalog_category (ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('${ledgerId.value}', '${salaryLeaf.value}', 'INCOME', '${salaryParent.value}', '${salary.value}', 1)",
        )
        exec(
            driver,
            "INSERT INTO catalog_name_history (ledger_id, owner_kind, owner_id, version_number, name, status) " +
                "VALUES ('${ledgerId.value}', 'category', '${breakfastLeaf.value}', 1, '早餐', 'CURRENT')",
        )
        exec(
            driver,
            "INSERT INTO catalog_name_history (ledger_id, owner_kind, owner_id, version_number, name, status) " +
                "VALUES ('${ledgerId.value}', 'category', '${salaryLeaf.value}', 1, '工资', 'CURRENT')",
        )
    }

    private fun insertTransaction(
        driver: SqlDriver,
        id: String,
        kind: String,
        stamp: String,
        postings: List<Pair<AccountId, Long>>,
    ) {
        exec(driver, "INSERT INTO ledger_transaction (transaction_id, ledger_id, kind, canonical_kind) VALUES ('$id', '${ledgerId.value}', '$kind', NULL)")
        exec(driver, "INSERT INTO posting_set (posting_set_id, ledger_id) VALUES ('ps-$id', '${ledgerId.value}')")
        val nanos = Instant.parse(stamp).toEpochMilliseconds() * 1_000_000L
        exec(
            driver,
            "INSERT INTO transaction_version (version_id, transaction_id, ledger_id, version_number, posting_set_id, occurred_at, statistics_at, effective_at, note, statistics_at_epoch_nanos) " +
                "VALUES ('v-$id', '$id', '${ledgerId.value}', 1, 'ps-$id', '$stamp', '$stamp', '$stamp', '', $nanos)",
        )
        postings.forEachIndexed { index, (accountId, amount) ->
            exec(
                driver,
                "INSERT INTO posting (posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, currency_code, currency_precision) " +
                    "VALUES ('p$index-$id', 'ps-$id', '${ledgerId.value}', $index, '${accountId.value}', $amount, '${cny.code}', ${cny.precision})",
            )
        }
        exec(driver, "INSERT INTO ledger_transaction_current_version (transaction_id, ledger_id, current_version_id) VALUES ('$id', '${ledgerId.value}', 'v-$id')")
    }

    private fun exec(
        driver: SqlDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }
}
