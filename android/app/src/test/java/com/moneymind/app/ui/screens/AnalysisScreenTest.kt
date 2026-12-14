package com.moneymind.app.ui.screens

import com.moneymind.app.data.model.TransactionItem
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalysisScreenTest {

    @Test
    fun computeOrderedCategorySpending_ordersHighestToLowestAndExcludesIncome() {
        val txs = listOf(
            TransactionItem("1", "Salary", 4500.0, "income", "Salary", "2026-12-01"),
            TransactionItem("2", "Coffee", 15.0, "expense", "Food & Dining", "2026-12-02"),
            TransactionItem("3", "Rent", 1200.0, "expense", "Housing", "2026-12-03"),
            TransactionItem("4", "Dinner", 185.0, "expense", "Food & Dining", "2026-12-04"),
            TransactionItem("5", "Petrol", 80.0, "expense", "Transportation", "2026-12-05")
        )

        val ordered = computeOrderedCategorySpending(txs, totalExpensesHint = 1480.0)

        assertEquals(3, ordered.size)
        assertEquals("Housing", ordered[0].category)
        assertEquals(1200.0, ordered[0].amount, 0.001)
        assertEquals("Food & Dining", ordered[1].category)
        assertEquals(200.0, ordered[1].amount, 0.001)
        assertEquals("Transportation", ordered[2].category)
        assertEquals(80.0, ordered[2].amount, 0.001)
    }
}
