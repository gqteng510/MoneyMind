package com.moneymind.app.utils

import com.moneymind.app.data.model.TransactionItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class MonthFinancialTotals(
    val monthIncome: Double,
    val monthExpenses: Double,
    val allTimeBalance: Double
)

object TransactionFilterUtils {

    private val MY_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")

    fun currentMonthPrefix(): String =
        SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = MY_TIMEZONE }.format(Date())

    fun shiftMonth(monthPrefix: String, deltaMonths: Int): String {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = MY_TIMEZONE }
        val cal = Calendar.getInstance(MY_TIMEZONE, Locale.US)
        cal.time = try {
            sdf.parse(monthPrefix) ?: Date()
        } catch (_: Exception) {
            Date()
        }
        cal.add(Calendar.MONTH, deltaMonths)
        return sdf.format(cal.time)
    }

    fun formatMonthLabel(monthPrefix: String): String {
        val inFmt = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = MY_TIMEZONE }
        val outFmt = SimpleDateFormat("MMMM yyyy", Locale.US).apply { timeZone = MY_TIMEZONE }
        return try {
            val d = inFmt.parse(monthPrefix)
            if (d != null) outFmt.format(d) else monthPrefix
        } catch (_: Exception) {
            monthPrefix
        }
    }

    fun computeMonthTotals(
        transactions: List<TransactionItem>,
        monthPrefix: String
    ): MonthFinancialTotals {
        var allIncome = 0.0
        var allExpenses = 0.0
        var mIncome = 0.0
        var mExpenses = 0.0
        for (tx in transactions) {
            val isIncome = tx.type.equals("income", ignoreCase = true)
            val inSelectedMonth = tx.date.startsWith(monthPrefix)
            if (isIncome) {
                allIncome += tx.amount
                if (inSelectedMonth) mIncome += tx.amount
            } else {
                allExpenses += tx.amount
                if (inSelectedMonth) mExpenses += tx.amount
            }
        }
        return MonthFinancialTotals(
            monthIncome = mIncome,
            monthExpenses = mExpenses,
            allTimeBalance = allIncome - allExpenses
        )
    }

    fun filterTransactions(
        transactions: List<TransactionItem>,
        query: String,
        typeFilter: String, // "all", "expense", "income"
        categoryFilter: String, // "All" or category name
        monthPrefix: String,
        restrictToMonth: Boolean
    ): List<TransactionItem> {
        val cleanQuery = query.trim()
        return transactions.filter { tx ->
            val matchesMonth = !restrictToMonth || tx.date.startsWith(monthPrefix)
            val matchesQuery = cleanQuery.isBlank() || tx.title.contains(cleanQuery, ignoreCase = true)
            val matchesType = typeFilter.equals("all", ignoreCase = true) ||
                tx.type.equals(typeFilter, ignoreCase = true)
            val matchesCategory = categoryFilter.equals("All", ignoreCase = true) ||
                tx.category.equals(categoryFilter, ignoreCase = true)
            matchesMonth && matchesQuery && matchesType && matchesCategory
        }
    }
}
