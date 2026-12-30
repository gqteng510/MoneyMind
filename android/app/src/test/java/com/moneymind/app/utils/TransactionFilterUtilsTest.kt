package com.moneymind.app.utils

import com.moneymind.app.data.model.TransactionItem
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionFilterUtilsTest {

    private val sampleTxs = listOf(
        TransactionItem("1", "Monthly Salary", 3500.0, "income", "Salary", "2026-12-01"),
        TransactionItem("2", "Grab Ride", 18.0, "expense", "Transportation", "2026-12-05"),
        TransactionItem("3", "Starbucks Coffee", 16.5, "expense", "Food & Dining", "2026-12-06"),
        TransactionItem("4", "November Rent", 800.0, "expense", "Housing", "2026-11-02"),
        TransactionItem("5", "November Allowance", 1000.0, "income", "Allowance", "2026-11-01")
    )

    @Test
    fun shiftMonthAndFormatWorkAcrossYearBoundaries() {
        assertEquals("2026-11", TransactionFilterUtils.shiftMonth("2026-12", -1))
        assertEquals("2027-01", TransactionFilterUtils.shiftMonth("2026-12", 1))
        assertEquals("2025-12", TransactionFilterUtils.shiftMonth("2026-01", -1))
        assertEquals("December 2026", TransactionFilterUtils.formatMonthLabel("2026-12"))
    }

    @Test
    fun computeMonthTotalsSeparatesMonthFromCarriedForwardBalance() {
        val decTotals = TransactionFilterUtils.computeMonthTotals(sampleTxs, "2026-12")
        assertEquals(3500.0, decTotals.monthIncome, 0.001)
        assertEquals(34.5, decTotals.monthExpenses, 0.001)
        // All-time: (3500 + 1000) - (18 + 16.5 + 800) = 3665.5
        assertEquals(3665.5, decTotals.allTimeBalance, 0.001)

        val novTotals = TransactionFilterUtils.computeMonthTotals(sampleTxs, "2026-11")
        assertEquals(1000.0, novTotals.monthIncome, 0.001)
        assertEquals(800.0, novTotals.monthExpenses, 0.001)
        assertEquals(3665.5, novTotals.allTimeBalance, 0.001)
    }

    @Test
    fun filterTransactionsSupportsTitleTypeCategoryAndMonth() {
        val decExpenses = TransactionFilterUtils.filterTransactions(
            sampleTxs, query = "", typeFilter = "expense", categoryFilter = "All",
            monthPrefix = "2026-12", restrictToMonth = true
        )
        assertEquals(2, decExpenses.size)

        val grabOnly = TransactionFilterUtils.filterTransactions(
            sampleTxs, query = "grab", typeFilter = "all", categoryFilter = "All",
            monthPrefix = "2026-12", restrictToMonth = true
        )
        assertEquals(1, grabOnly.size)
        assertEquals("2", grabOnly.first().id)

        val allMonthsHousing = TransactionFilterUtils.filterTransactions(
            sampleTxs, query = "", typeFilter = "expense", categoryFilter = "Housing",
            monthPrefix = "2026-12", restrictToMonth = false
        )
        assertEquals(1, allMonthsHousing.size)
        assertEquals("4", allMonthsHousing.first().id)
    }
}
