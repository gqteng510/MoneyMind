package com.moneymind.app.data.firebase

import com.moneymind.app.data.model.TransactionItem
import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetRecalculationTest {

    @Test
    fun movingTransactionDateToAnotherMonthUpdatesBothMonthsBudgets() {
        val txsBefore = listOf(
            TransactionItem("tx1", "Lunch", 50.0, "expense", "Food & Dining", "2026-12-10"),
            TransactionItem("tx2", "Dinner", 30.0, "expense", "Food & Dining", "2026-11-20")
        )
        val decBefore = FirebaseRepository.computeMonthlySpentByCategory(txsBefore, "2026-12")
        val novBefore = FirebaseRepository.computeMonthlySpentByCategory(txsBefore, "2026-11")
        assertEquals(50.0, decBefore["food & dining"] ?: 0.0, 0.001)
        assertEquals(30.0, novBefore["food & dining"] ?: 0.0, 0.001)

        // Edit tx1 date from 2026-12-10 -> 2026-11-10
        val txsAfter = listOf(
            txsBefore[0].copy(date = "2026-11-10"),
            txsBefore[1]
        )
        val decAfter = FirebaseRepository.computeMonthlySpentByCategory(txsAfter, "2026-12")
        val novAfter = FirebaseRepository.computeMonthlySpentByCategory(txsAfter, "2026-11")
        assertEquals(0.0, decAfter["food & dining"] ?: 0.0, 0.001)
        assertEquals(80.0, novAfter["food & dining"] ?: 0.0, 0.001)
    }

    @Test
    fun changingCategoryAndAmountUpdatesOldAndNewCategories() {
        val txsBefore = listOf(
            TransactionItem("tx1", "Grab", 40.0, "expense", "Food & Dining", "2026-12-15")
        )
        val before = FirebaseRepository.computeMonthlySpentByCategory(txsBefore, "2026-12")
        assertEquals(40.0, before["food & dining"] ?: 0.0, 0.001)
        assertEquals(0.0, before["transportation"] ?: 0.0, 0.001)

        // Edit tx1: category Food & Dining -> Transportation, amount 40.0 -> 65.50
        val txsAfter = listOf(
            txsBefore[0].copy(category = "Transportation", amount = 65.50)
        )
        val after = FirebaseRepository.computeMonthlySpentByCategory(txsAfter, "2026-12")
        assertEquals(0.0, after["food & dining"] ?: 0.0, 0.001)
        assertEquals(65.50, after["transportation"] ?: 0.0, 0.001)
    }

    @Test
    fun changingTypeBetweenExpenseAndIncomeUpdatesBudgetSpent() {
        val asExpense = listOf(
            TransactionItem("tx1", "Refundable Item", 120.0, "expense", "Shopping", "2026-12-18")
        )
        assertEquals(120.0, FirebaseRepository.computeMonthlySpentByCategory(asExpense, "2026-12")["shopping"] ?: 0.0, 0.001)

        val changedToIncome = listOf(
            asExpense[0].copy(type = "income", category = "Bonus")
        )
        assertEquals(0.0, FirebaseRepository.computeMonthlySpentByCategory(changedToIncome, "2026-12")["shopping"] ?: 0.0, 0.001)

        val changedBackToExpense = listOf(
            changedToIncome[0].copy(type = "expense", category = "Shopping", amount = 90.0)
        )
        assertEquals(90.0, FirebaseRepository.computeMonthlySpentByCategory(changedBackToExpense, "2026-12")["shopping"] ?: 0.0, 0.001)
    }
}
