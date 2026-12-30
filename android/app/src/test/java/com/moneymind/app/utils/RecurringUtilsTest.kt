package com.moneymind.app.utils

import com.moneymind.app.data.model.RecurringTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringUtilsTest {

    @Test
    fun advanceDueDateHandlesAllFrequenciesAndMonthEndClamping() {
        assertEquals("2026-12-02", RecurringUtils.advanceDueDate("2026-12-01", "daily"))
        assertEquals("2026-12-08", RecurringUtils.advanceDueDate("2026-12-01", "weekly"))
        assertEquals("2027-01-01", RecurringUtils.advanceDueDate("2026-12-01", "monthly"))
        assertEquals("2026-02-28", RecurringUtils.advanceDueDate("2026-01-31", "monthly"))
        assertEquals("2024-02-29", RecurringUtils.advanceDueDate("2024-01-31", "monthly"))
        assertEquals("2024-03-29", RecurringUtils.advanceDueDate("2024-02-29", "monthly"))
        assertEquals("2025-02-28", RecurringUtils.advanceDueDate("2024-02-29", "yearly"))
        assertEquals("2027-12-01", RecurringUtils.advanceDueDate("2026-12-01", "yearly"))
    }

    @Test
    fun computeDueOccurrencesGeneratesDailyCatchUpAndPreventsDuplicates() {
        val daily = RecurringTransaction(
            id = "daily_1",
            userEmail = "student@gmail.com",
            title = "Bus Fare",
            amount = 3.0,
            type = "expense",
            category = "Transportation",
            frequency = "daily",
            startDate = "2026-12-27",
            nextDueDate = "2026-12-27",
            isActive = true
        )
        val plan = RecurringUtils.computeDueOccurrences(daily, today = "2026-12-30")
        assertEquals(4, plan.occurrences.size)
        assertEquals("rec_daily_1_2026-12-27", plan.occurrences[0].generatedTxId)
        assertEquals("rec_daily_1_2026-12-30", plan.occurrences[3].generatedTxId)
        assertEquals("2026-12-31", plan.nextDueDate)
        assertTrue(plan.shouldStayActive)
    }

    @Test
    fun computeDueOccurrencesGeneratesCatchUpAndRespectsEndDate() {
        val schedule = RecurringTransaction(
            id = "rec_1",
            userEmail = "student@gmail.com",
            title = "Monthly Rent",
            amount = 750.0,
            type = "expense",
            category = "Housing",
            frequency = "monthly",
            startDate = "2026-10-01",
            nextDueDate = "2026-10-01",
            endDate = "2026-12-01",
            isActive = true
        )

        val plan = RecurringUtils.computeDueOccurrences(schedule, today = "2026-12-15")
        assertEquals(3, plan.occurrences.size)
        assertEquals("rec_rec_1_2026-10-01", plan.occurrences[0].generatedTxId)
        assertEquals("rec_rec_1_2026-11-01", plan.occurrences[1].generatedTxId)
        assertEquals("rec_rec_1_2026-12-01", plan.occurrences[2].generatedTxId)
        assertEquals("2027-01-01", plan.nextDueDate)
        assertFalse(plan.shouldStayActive) // 2027-01-01 > 2026-12-01 endDate
    }

    @Test
    fun pausedScheduleGeneratesZeroOccurrences() {
        val paused = RecurringTransaction(
            id = "rec_2",
            title = "Netflix",
            amount = 45.0,
            type = "expense",
            category = "Entertainment",
            frequency = "monthly",
            startDate = "2026-11-01",
            nextDueDate = "2026-11-01",
            isActive = false
        )
        val plan = RecurringUtils.computeDueOccurrences(paused, today = "2026-12-30")
        assertTrue(plan.occurrences.isEmpty())
    }
}
