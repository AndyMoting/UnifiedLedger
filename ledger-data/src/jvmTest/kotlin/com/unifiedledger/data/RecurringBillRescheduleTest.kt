package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.CreateRecurringBillPlan
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimantKind
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOperationResult
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RefreshRecurringBillOccurrences
import com.unifiedledger.application.RefreshRecurringBillOccurrencesRequest
import com.unifiedledger.application.UpdateRecurringBillPlan
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B14 F02 recurring-bill reschedule evidence against real SQLite: an unprocessed occurrence
 * keeps its persisted v2 key while its scheduled_date moves under a revised anchor, the same
 * period never yields a second active occurrence, protected/processed rows are untouched,
 * cadence changes supersede old-period rows without deleting them, and legacy v1 duplicate
 * rows converge with v1 keys preserved.
 */
class RecurringBillRescheduleTest {
    private val ledgerId = LedgerId("ledger-reschedule")
    private val planId = RecurringBillPlanId("plan-reschedule")
    private val cny = CurrencyUnit("CNY", 2)
    private val paymentAccount = AccountId("account-pay")
    private val category = CategoryId("category-food")

    private inner class Harness(
        nowText: String = "2026-03-15T04:00:00Z",
    ) : AutoCloseable {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val database: LedgerDatabase
        val store: SqlDelightRecurringBillStore
        var now: Instant = Instant.parse(nowText)
        val clock = LedgerClock { now }

        init {
            LedgerDatabase.Schema.create(driver)
            configureSqliteConnection(driver)
            database = LedgerDatabase(driver)
            store = SqlDelightRecurringBillStore(database)
            driver.execute(
                null,
                "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, " +
                    "currency_precision, owned_by_user, real_account, system_role, hidden, active) VALUES " +
                    "('${ledgerId.value}','${paymentAccount.value}','支付账户','ASSET','CNY',2,1,1,NULL,0,1)," +
                    "('${ledgerId.value}','account-expense','费用账户','EXPENSE','CNY',2,0,0,NULL,0,1)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                    "VALUES ('${ledgerId.value}','${category.value}','EXPENSE',NULL,NULL,1)",
                0,
            )
        }

        override fun close() = driver.close()

        fun input(
            planId: RecurringBillPlanId = this@RecurringBillRescheduleTest.planId,
            cadence: RecurringBillCadence = RecurringBillCadence.MONTHLY,
            anchorDate: RecurringBillDate,
            effectiveFrom: RecurringBillDate,
            effectiveUntil: RecurringBillDate? = null,
            handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
            paused: Boolean = false,
        ): RecurringBillPlanInput =
            RecurringBillPlanInput(
                ledgerId = ledgerId,
                planId = planId,
                name = "房租",
                cadence = cadence,
                anchorDate = anchorDate,
                amountKind = RecurringBillAmountKind.FIXED,
                fixedAmount = Money.ofMinor(358_000L, cny),
                currency = cny,
                handlingMode = handlingMode,
                autoPostAuthorized = false,
                paused = paused,
                effectiveFrom = effectiveFrom,
                effectiveUntil = effectiveUntil,
                paymentAccountId = paymentAccount,
                categoryId = category,
                note = "",
            )

        fun create(input: RecurringBillPlanInput): RecurringBillPlanRecord = success(CreateRecurringBillPlan(store, clock).execute(input))

        fun update(
            input: RecurringBillPlanInput,
            expectedRevision: Int,
        ): RecurringBillPlanRecord = success(UpdateRecurringBillPlan(store, clock).execute(input, expectedRevision))

        fun refresh(
            windowStart: RecurringBillDate,
            windowEnd: RecurringBillDate,
            today: RecurringBillDate,
            planId: RecurringBillPlanId = this@RecurringBillRescheduleTest.planId,
        ): List<RecurringBillOccurrenceRecord> =
            success(
                RefreshRecurringBillOccurrences(store, clock).execute(
                    RefreshRecurringBillOccurrencesRequest(
                        ledgerId = ledgerId,
                        planId = planId,
                        windowStart = windowStart,
                        windowEnd = windowEnd,
                        today = today,
                    ),
                ),
            )

        private fun <T> success(result: RecurringBillOperationResult<T>): T =
            when (result) {
                is RecurringBillOperationResult.Success -> result.value
                is RecurringBillOperationResult.Rejected ->
                    error("recurring operation rejected: ${result.failure} ${result.violation}")
            }
    }

    private fun date(
        year: Int,
        month: Int,
        day: Int,
    ): RecurringBillDate = RecurringBillDate(year, month, day)

    @Test
    fun reschedulingAnchorMovesUnprocessedDatesWhileKeepingKeysAndSingleActivePeriod() {
        Harness().use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 3, 15), effectiveFrom = date(2026, 3, 1)),
            )
            val first = harness.refresh(date(2026, 3, 1), date(2026, 5, 31), date(2026, 3, 15))
            val firstKeys = first.map { it.key }
            assertEquals(
                listOf(date(2026, 3, 15), date(2026, 4, 15), date(2026, 5, 15)),
                first.map { it.scheduledDate },
            )
            assertEquals(3, firstKeys.map { it.value }.toSet().size)
            assertTrue(first.all { it.key.period?.cadence == RecurringBillCadence.MONTHLY })

            // A due-day wake before rescheduling keeps one active row per period.
            harness.now = Instant.parse("2026-04-15T04:00:00Z")
            val dueWake = harness.refresh(date(2026, 3, 1), date(2026, 5, 31), date(2026, 4, 15))
            assertEquals(firstKeys, dueWake.map { it.key })
            assertEquals(3, dueWake.size)
            assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, dueWake.first { it.scheduledDate == date(2026, 4, 15) }.stage)

            harness.now = Instant.parse("2026-03-20T04:00:00Z")
            harness.update(
                harness.input(anchorDate = date(2026, 3, 20), effectiveFrom = date(2026, 3, 1)),
                expectedRevision = 1,
            )
            val moved = harness.refresh(date(2026, 3, 1), date(2026, 5, 31), date(2026, 3, 20))
            assertEquals(firstKeys, moved.map { it.key })
            assertEquals(
                listOf(date(2026, 3, 20), date(2026, 4, 20), date(2026, 5, 20)),
                moved.map { it.scheduledDate },
            )
            assertEquals(3, moved.size)
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
            assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, moved.first { it.scheduledDate == date(2026, 3, 20) }.stage)

            // Back to the original anchor: same keys, one row per month, still no supersession.
            harness.update(
                harness.input(anchorDate = date(2026, 3, 15), effectiveFrom = date(2026, 3, 1)),
                expectedRevision = 2,
            )
            val back = harness.refresh(date(2026, 3, 1), date(2026, 5, 31), date(2026, 3, 15))
            assertEquals(firstKeys, back.map { it.key })
            assertEquals(
                listOf(date(2026, 3, 15), date(2026, 4, 15), date(2026, 5, 15)),
                back.map { it.scheduledDate },
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
            val restarted = SqlDelightRecurringBillStore(harness.database).loadOccurrences(ledgerId, planId)
            assertEquals(firstKeys, restarted.map { it.key })
            assertEquals(back.map { it.scheduledDate }, restarted.map { it.scheduledDate })
        }
    }

    @Test
    fun monthEndAndLeapYearReschedulingKeepsOneKeyPerPeriodAndClampsShortMonths() {
        Harness("2028-01-31T04:00:00Z").use { harness ->
            harness.create(
                harness.input(anchorDate = date(2028, 1, 31), effectiveFrom = date(2028, 1, 1)),
            )
            val first = harness.refresh(date(2028, 1, 1), date(2028, 4, 30), date(2028, 1, 31))
            val keys = first.map { it.key }
            assertEquals(
                listOf(date(2028, 1, 31), date(2028, 2, 29), date(2028, 3, 31), date(2028, 4, 30)),
                first.map { it.scheduledDate },
            )

            harness.update(
                harness.input(anchorDate = date(2028, 2, 29), effectiveFrom = date(2028, 1, 1)),
                expectedRevision = 1,
            )
            val twentyNine = harness.refresh(date(2028, 1, 1), date(2028, 4, 30), date(2028, 2, 29))
            assertEquals(keys, twentyNine.map { it.key })
            assertEquals(
                listOf(date(2028, 1, 29), date(2028, 2, 29), date(2028, 3, 29), date(2028, 4, 29)),
                twentyNine.map { it.scheduledDate },
            )

            harness.update(
                harness.input(anchorDate = date(2028, 1, 30), effectiveFrom = date(2028, 1, 1)),
                expectedRevision = 2,
            )
            val thirty = harness.refresh(date(2028, 1, 1), date(2028, 4, 30), date(2028, 2, 29))
            assertEquals(keys, thirty.map { it.key })
            assertEquals(
                listOf(date(2028, 1, 30), date(2028, 2, 29), date(2028, 3, 30), date(2028, 4, 30)),
                thirty.map { it.scheduledDate },
            )
            assertEquals(4, thirty.size)
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
        }
    }

    @Test
    fun cadenceChangeSupersedesEveryOldPeriodRowWithoutDeletingItAndGeneratesNewCadencePeriods() {
        Harness().use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 3, 15), effectiveFrom = date(2026, 3, 1)),
            )
            val monthly = harness.refresh(date(2026, 3, 1), date(2026, 6, 30), date(2026, 3, 15))
            assertEquals(4, monthly.size)
            val oldKeys = monthly.map { it.key }

            harness.update(
                harness.input(
                    cadence = RecurringBillCadence.QUARTERLY,
                    anchorDate = date(2026, 3, 15),
                    effectiveFrom = date(2026, 3, 1),
                ),
                expectedRevision = 1,
            )
            val quarterly = harness.refresh(date(2026, 3, 1), date(2026, 6, 30), date(2026, 3, 15))
            assertEquals(
                listOf(date(2026, 3, 15), date(2026, 6, 15)),
                quarterly.map { it.scheduledDate },
            )
            assertTrue(quarterly.all { it.key.period?.cadence == RecurringBillCadence.QUARTERLY })
            assertEquals(2, quarterly.map { it.key.value }.toSet().size)
            assertEquals(4L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
            assertEquals(6L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"))
            oldKeys.forEach { old ->
                assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, old))
                assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '${old.value}'"))
            }
            quarterly.forEach { active ->
                assertFalse(harness.store.isOccurrenceSuperseded(ledgerId, planId, active.key))
            }
        }
    }

    @Test
    fun draftReadyRowKeepsItsOriginalDateAndBlocksANewOccurrenceAfterReschedule() {
        Harness().use { harness ->
            harness.create(
                harness.input(
                    anchorDate = date(2026, 5, 15),
                    effectiveFrom = date(2026, 5, 1),
                    handlingMode = RecurringBillHandlingMode.DRAFT,
                ),
            )
            val first = harness.refresh(date(2026, 5, 1), date(2026, 5, 31), date(2026, 5, 15)).single()
            assertEquals(RecurringBillOccurrenceStage.DRAFT_READY, first.stage)
            harness.update(
                harness.input(
                    anchorDate = date(2026, 5, 20),
                    effectiveFrom = date(2026, 5, 1),
                    handlingMode = RecurringBillHandlingMode.DRAFT,
                ),
                expectedRevision = 1,
            )
            val after = harness.refresh(date(2026, 5, 1), date(2026, 5, 31), date(2026, 5, 20))
            val kept = after.single()
            assertEquals(first.key, kept.key)
            assertEquals(date(2026, 5, 15), kept.scheduledDate)
            assertEquals(RecurringBillOccurrenceStage.DRAFT_READY, kept.stage)
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
        }
    }

    @Test
    fun claimedUnprocessedRowIsProtectedFromRescheduleAndPeriodDuplicate() {
        Harness("2026-06-01T04:00:00Z").use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 6, 15), effectiveFrom = date(2026, 6, 1)),
            )
            val initial = harness.refresh(date(2026, 6, 1), date(2026, 6, 30), date(2026, 6, 1)).single()
            assertFalse(initial.isProtected)
            val claim =
                assertIs<RecurringBillOccurrenceClaimOutcome.Claimed>(
                    harness.store.claimRecurringBillOccurrence(
                        ledgerId = ledgerId,
                        planId = planId,
                        occurrenceKey = initial.key,
                        claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                        requestId = "claim-request-reschedule",
                        claimId = "claim-reschedule",
                        claimedAt = Instant.parse("2026-06-01T04:00:00Z"),
                        autoPostGuard = null,
                    ),
                )
            assertEquals("claim-reschedule", claim.claimId)
            assertTrue(
                harness.store
                    .loadOccurrences(ledgerId, planId)
                    .single()
                    .isProtected,
            )

            harness.now = Instant.parse("2026-06-20T04:00:00Z")
            harness.update(
                harness.input(anchorDate = date(2026, 6, 20), effectiveFrom = date(2026, 6, 1)),
                expectedRevision = 1,
            )
            val after = harness.refresh(date(2026, 6, 1), date(2026, 6, 30), date(2026, 6, 20))
            val kept = after.single()
            assertEquals(initial.key, kept.key)
            assertEquals(date(2026, 6, 15), kept.scheduledDate)
            assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, kept.stage)
            assertFalse(kept.autoPostEligible)
            assertTrue(kept.isOverdueNoBackfill)
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'claim-reschedule'"))
        }
    }

    @Test
    fun legacyV1DuplicatesConvergeAndPreserveTheirV1KeysAndPinnedCadence() {
        Harness("2026-07-10T04:00:00Z").use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 7, 15), effectiveFrom = date(2026, 7, 1)),
            )
            val anchorKey = RecurringBillOccurrenceKey(ledgerId, planId, date(2026, 7, 15))
            val driftedKey = RecurringBillOccurrenceKey(ledgerId, planId, date(2026, 7, 16))
            listOf(anchorKey to "2026-07-15", driftedKey to "2026-07-16").forEach { (key, scheduled) ->
                harness.driver.execute(
                    null,
                    "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, " +
                        "plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                        "VALUES ('${ledgerId.value}','${planId.value}','${key.value}','$scheduled',1,'UPCOMING',0,0," +
                        "'2026-07-01T00:00:00Z','2026-07-01T00:00:00Z')",
                    0,
                )
            }
            val seeded = harness.store.loadOccurrences(ledgerId, planId)
            assertEquals(2, seeded.size)
            assertTrue(seeded.all { it.key.isLegacyV1 })
            assertTrue(seeded.all { it.pinnedCadence == RecurringBillCadence.MONTHLY })
            assertTrue(seeded.none { it.isProtected })

            val after = harness.refresh(date(2026, 7, 1), date(2026, 7, 31), date(2026, 7, 10))
            val kept = after.single()
            assertEquals(anchorKey, kept.key)
            assertEquals(date(2026, 7, 15), kept.scheduledDate)
            assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, driftedKey))
            assertFalse(harness.store.isOccurrenceSuperseded(ledgerId, planId, anchorKey))
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
            assertEquals(2L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"))
        }
    }

    @Test
    fun effectiveUntilNarrowThenWidenReactivatesTheSupersededPeriodKeepingHistoryAndCreatedAt() {
        Harness("2026-01-05T04:00:00Z").use { harness ->
            harness.create(
                harness.input(
                    anchorDate = date(2026, 1, 15),
                    effectiveFrom = date(2026, 1, 1),
                    effectiveUntil = date(2026, 2, 28),
                ),
            )
            val initial = harness.refresh(date(2026, 1, 1), date(2026, 2, 28), date(2026, 1, 15))
            assertEquals(listOf(date(2026, 1, 15), date(2026, 2, 15)), initial.map { it.scheduledDate })
            val february = initial[1]
            val februaryKey = february.key
            val createdAt = february.createdAt
            assertEquals(Instant.parse("2026-01-05T04:00:00Z"), createdAt)
            harness.driver.execute(
                null,
                "INSERT INTO recurring_bill_reminder(ledger_id, reminder_id, plan_id, occurrence_key, " +
                    "reminded_at, acknowledged_at, created_at) VALUES ('${ledgerId.value}','reminder-feb'," +
                    "'${planId.value}','${februaryKey.value}','2026-01-05T05:00:00Z',NULL,'2026-01-05T05:00:00Z')",
                0,
            )
            harness.driver.execute(
                null,
                "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, " +
                    "transaction_id, import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) " +
                    "VALUES ('${ledgerId.value}','candidate-history-feb','${planId.value}','${februaryKey.value}'," +
                    "NULL,NULL,'DATE_AMOUNT','REJECTED',NULL,'2026-01-05T05:00:00Z','2026-01-05T06:00:00Z')",
                0,
            )

            // Narrow the effective range so February no longer maps: its row is superseded, not deleted.
            harness.now = Instant.parse("2026-02-01T04:00:00Z")
            harness.update(
                harness.input(
                    anchorDate = date(2026, 1, 15),
                    effectiveFrom = date(2026, 1, 1),
                    effectiveUntil = date(2026, 1, 31),
                ),
                expectedRevision = 1,
            )
            val narrowed = harness.refresh(date(2026, 1, 1), date(2026, 2, 28), date(2026, 2, 1))
            assertEquals(listOf(date(2026, 1, 15)), narrowed.map { it.scheduledDate })
            assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, februaryKey))
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )

            // Widen the range again: the same v2 key is regenerated and must reuse the superseded row.
            harness.now = Instant.parse("2026-02-02T04:00:00Z")
            harness.update(
                harness.input(
                    anchorDate = date(2026, 1, 15),
                    effectiveFrom = date(2026, 1, 1),
                ),
                expectedRevision = 2,
            )
            val widened = harness.refresh(date(2026, 1, 1), date(2026, 2, 28), date(2026, 1, 15))
            assertEquals(listOf(date(2026, 1, 15), date(2026, 2, 15)), widened.map { it.scheduledDate })
            val reactivated = widened.single { it.key == februaryKey }
            assertEquals(februaryKey, reactivated.key)
            assertEquals(createdAt, reactivated.createdAt)
            assertEquals(3, reactivated.planRevision)
            assertFalse(harness.store.isOccurrenceSuperseded(ledgerId, planId, februaryKey))
            assertEquals(
                0L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )
            assertEquals(
                2L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"),
                "reactivation reuses the one persisted row per period (no duplicate row, no PK collision)",
            )
            assertEquals(
                1L,
                queryCount(
                    harness.driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '${februaryKey.value}' " +
                        "AND created_at = '2026-01-05T04:00:00Z' AND scheduled_date = '2026-02-15'",
                ),
            )
            assertEquals(
                listOf("reminder-feb"),
                harness.store.loadReminders(ledgerId, planId, februaryKey).map { it.reminderId },
                "history references to the preserved occurrence key survive reactivation",
            )
            assertEquals(
                1L,
                queryCount(
                    harness.driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE candidate_id = 'candidate-history-feb' " +
                        "AND state = 'REJECTED' AND occurrence_key = '${februaryKey.value}'",
                ),
            )
        }
    }

    @Test
    fun effectiveFromAdvanceThenMoveBackReactivatesSupersededPeriodsInPlace() {
        Harness("2026-01-05T04:00:00Z").use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 1, 15), effectiveFrom = date(2026, 1, 1)),
            )
            val initial = harness.refresh(date(2026, 1, 1), date(2026, 3, 31), date(2026, 1, 15))
            assertEquals(
                listOf(date(2026, 1, 15), date(2026, 2, 15), date(2026, 3, 15)),
                initial.map { it.scheduledDate },
            )
            val originalKeys = initial.map { it.key }
            val originalCreatedAt = initial.associate { it.key to it.createdAt }

            harness.now = Instant.parse("2026-02-10T04:00:00Z")
            harness.update(
                harness.input(anchorDate = date(2026, 1, 15), effectiveFrom = date(2026, 3, 1)),
                expectedRevision = 1,
            )
            val advanced = harness.refresh(date(2026, 1, 1), date(2026, 3, 31), date(2026, 2, 10))
            assertEquals(listOf(date(2026, 3, 15)), advanced.map { it.scheduledDate })
            assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, originalKeys[0]))
            assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, originalKeys[1]))
            assertEquals(
                2L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )

            harness.now = Instant.parse("2026-02-11T04:00:00Z")
            harness.update(
                harness.input(anchorDate = date(2026, 1, 15), effectiveFrom = date(2026, 1, 1)),
                expectedRevision = 2,
            )
            val restored = harness.refresh(date(2026, 1, 1), date(2026, 3, 31), date(2026, 2, 10))
            assertEquals(originalKeys, restored.map { it.key })
            assertEquals(
                listOf(date(2026, 1, 15), date(2026, 2, 15), date(2026, 3, 15)),
                restored.map { it.scheduledDate },
            )
            val expectedRevisionByKey =
                mapOf(
                    originalKeys[0] to 3,
                    originalKeys[1] to 3,
                    originalKeys[2] to 1,
                )
            restored.forEach { row ->
                assertEquals(originalCreatedAt[row.key], row.createdAt)
                assertEquals(expectedRevisionByKey[row.key], row.planRevision)
                assertFalse(harness.store.isOccurrenceSuperseded(ledgerId, planId, row.key))
            }
            assertEquals(
                0L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )
            assertEquals(
                3L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"),
                "advanced-then-restored months reactivate their existing rows without inserting duplicates",
            )
        }
    }

    @Test
    fun monthlyQuarterlyMonthlyRoundTripReactivatesOriginalMonthlyKeysAndSupersedesQuarterlyRows() {
        Harness("2026-01-05T04:00:00Z").use { harness ->
            harness.create(
                harness.input(anchorDate = date(2026, 1, 15), effectiveFrom = date(2026, 1, 1)),
            )
            val monthly = harness.refresh(date(2026, 1, 1), date(2026, 6, 30), date(2026, 1, 15))
            assertEquals(6, monthly.size)
            val monthlyKeys = monthly.map { it.key }
            val monthlyCreatedAt = monthly.associate { it.key to it.createdAt }

            harness.now = Instant.parse("2026-01-06T04:00:00Z")
            harness.update(
                harness.input(
                    cadence = RecurringBillCadence.QUARTERLY,
                    anchorDate = date(2026, 1, 15),
                    effectiveFrom = date(2026, 1, 1),
                ),
                expectedRevision = 1,
            )
            val quarterly = harness.refresh(date(2026, 1, 1), date(2026, 6, 30), date(2026, 1, 15))
            assertEquals(listOf(date(2026, 1, 15), date(2026, 4, 15)), quarterly.map { it.scheduledDate })
            val quarterlyKeys = quarterly.map { it.key }
            monthlyKeys.forEach { key -> assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, key)) }
            assertEquals(
                8L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"),
            )
            assertEquals(
                6L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )

            harness.now = Instant.parse("2026-01-07T04:00:00Z")
            harness.update(
                harness.input(
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = date(2026, 1, 15),
                    effectiveFrom = date(2026, 1, 1),
                ),
                expectedRevision = 2,
            )
            val backToMonthly = harness.refresh(date(2026, 1, 1), date(2026, 6, 30), date(2026, 1, 15))
            assertEquals(monthlyKeys, backToMonthly.map { it.key })
            assertEquals(
                listOf(
                    date(2026, 1, 15),
                    date(2026, 2, 15),
                    date(2026, 3, 15),
                    date(2026, 4, 15),
                    date(2026, 5, 15),
                    date(2026, 6, 15),
                ),
                backToMonthly.map { it.scheduledDate },
            )
            backToMonthly.forEach { row ->
                assertEquals(monthlyCreatedAt[row.key], row.createdAt)
                assertEquals(3, row.planRevision)
                assertEquals(RecurringBillCadence.MONTHLY, row.key.period?.cadence)
                assertEquals(1, backToMonthly.count { it.key.period?.token == row.key.period?.token })
                assertFalse(harness.store.isOccurrenceSuperseded(ledgerId, planId, row.key))
            }
            quarterlyKeys.forEach { key -> assertTrue(harness.store.isOccurrenceSuperseded(ledgerId, planId, key)) }
            assertEquals(
                2L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )
            assertEquals(
                8L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence"),
                "round-trip reactivates the six original monthly rows and keeps the two quarterly history rows",
            )
        }
    }
}
