package com.moneymind.app.data.firebase

import com.moneymind.app.data.model.BudgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirebaseRepositoryHealthTest {

    @Test
    fun computeFinancialHealth_usesActualSavingsNotRemainingBalance() {
        // Monthly Income: 3000, Expenses: 2000 (Remaining = 1000), Actual Savings: 500 -> 16.67% -> 90 pts
        val health = FirebaseRepository.computeFinancialHealth(
            totalIncome = 3000.0,
            totalExpenses = 2000.0,
            budgets = listOf(BudgetItem("b1", "Food & Dining", 2500.0, 2000.0)),
            actualMonthlySavings = 500.0,
            monthlyIncome = 3000.0,
            hasSavingsRecords = true,
            hasTransactions = true
        )

        assertEquals("Available", health.savingsBehaviourStatus)
        assertEquals(90, health.savingsBehaviourScore)
        assertEquals(16.7, health.savingsRatePct, 0.1)
    }

    @Test
    fun computeFinancialHealth_whenNoSavingsRecords_marksSavingsBehaviourUnavailable() {
        val health = FirebaseRepository.computeFinancialHealth(
            totalIncome = 3000.0,
            totalExpenses = 1500.0,
            budgets = listOf(BudgetItem("b1", "Food & Dining", 2000.0, 1500.0)),
            actualMonthlySavings = 0.0,
            monthlyIncome = 3000.0,
            hasSavingsRecords = false,
            hasTransactions = true
        )

        assertEquals("Unavailable", health.savingsBehaviourStatus)
        assertNull(health.savingsBehaviourScore)
        assertEquals(0.0, health.savingsRatePct, 0.001)
    }

    @Test
    fun computeFinancialHealth_verifiesAllSavingsBehaviourTiers() {
        val cases = listOf(
            600.0 to 100, // 20.0%
            450.0 to 90,  // 15.0%
            300.0 to 75,  // 10.0%
            150.0 to 50,  // 5.0%
            60.0 to 25,   // 2.0%
            0.0 to 0      // 0.0%
        )
        for ((saved, expectedTier) in cases) {
            val health = FirebaseRepository.computeFinancialHealth(
                totalIncome = 3000.0,
                totalExpenses = 1000.0,
                budgets = emptyList(),
                actualMonthlySavings = saved,
                monthlyIncome = 3000.0,
                hasSavingsRecords = true,
                hasTransactions = true
            )
            assertEquals("Expected $expectedTier for saved=$saved", expectedTier, health.savingsBehaviourScore)
        }
    }
}
