package com.moneymind.app.data.model

import com.google.gson.annotations.SerializedName

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val totalIncome: Double = 0.0
)

data class TransactionItem(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val type: String = "expense", // "expense" or "income"
    val category: String = "General",
    val date: String = ""
)

data class BudgetItem(
    val id: String = "",
    val category: String = "",
    val limit: Double = 0.0,
    val spent: Double = 0.0,
    val color: String = "#4D96FF"
)

data class SpendingForecast(
    @SerializedName("predicted_total") val predictedTotal: Double = 0.0,
    @SerializedName("current_spent") val currentSpent: Double = 0.0,
    @SerializedName("daily_velocity") val dailyVelocity: Double = 0.0,
    @SerializedName("days_remaining") val daysRemaining: Int = 0,
    @SerializedName("confidence_score") val confidenceScore: Double = 0.0,
    val trend: String = "projected"
)

data class AnomalyItem(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val category: String = "",
    val date: String = "",
    val severity: String = "MEDIUM",
    val reason: String = ""
)

data class HealthBreakdown(
    @SerializedName("savings_discipline") val savingsDiscipline: Int = 0,
    @SerializedName("budget_control") val budgetControl: Int = 0,
    @SerializedName("expense_ratio") val expenseRatio: Int = 0
)

data class FinancialHealth(
    val score: Int = 75,
    val rating: String = "Good",
    @SerializedName("savings_rate_pct") val savingsRatePct: Double = 0.0,
    val breakdown: HealthBreakdown = HealthBreakdown()
)

data class ProactiveInsight(
    val id: String = "",
    val type: String = "TIP",
    val title: String = "",
    val message: String = "",
    val icon: String = "sparkles",
    val severity: String = "INFO"
)

data class DashboardSummaryResponse(
    @SerializedName("user_email") val userEmail: String,
    @SerializedName("total_balance") val totalBalance: Double,
    @SerializedName("total_income") val totalIncome: Double,
    @SerializedName("total_expenses") val totalExpenses: Double,
    val forecast: SpendingForecast,
    @SerializedName("anomalies_count") val anomaliesCount: Int,
    @SerializedName("health_score") val healthScore: FinancialHealth,
    @SerializedName("recent_transactions") val recentTransactions: List<TransactionItem>,
    val budgets: List<BudgetItem>,
    @SerializedName("proactive_insights") val proactiveInsights: List<ProactiveInsight>
)

data class ChatMessage(
    val sender: String, // "user" or "ai"
    val text: String,
    val timestamp: String = ""
)

data class ExecutiveSummary(
    @SerializedName("total_income") val totalIncome: Double,
    @SerializedName("total_expenses") val totalExpenses: Double,
    @SerializedName("net_savings") val netSavings: Double,
    @SerializedName("savings_rate_percent") val savingsRatePercent: Double,
    @SerializedName("health_score") val healthScore: Int,
    @SerializedName("health_rating") val healthRating: String,
    @SerializedName("forecasted_month_end_spend") val forecastedMonthEndSpend: Double
)

data class CategorySpend(
    val category: String,
    val amount: Double,
    val percentage: Double
)

data class BudgetAdherence(
    val category: String,
    val budgeted: Double,
    val spent: Double,
    val variance: Double,
    val status: String
)

data class FinancialReport(
    @SerializedName("report_id") val reportId: String,
    @SerializedName("generated_at") val generatedAt: String,
    val period: String,
    @SerializedName("user_name") val userName: String,
    @SerializedName("executive_summary") val executiveSummary: ExecutiveSummary,
    @SerializedName("top_spending_categories") val topSpendingCategories: List<CategorySpend>,
    @SerializedName("budget_compliance") val budgetCompliance: List<BudgetAdherence>,
    @SerializedName("transaction_count") val transactionCount: Int,
    @SerializedName("ai_verdict") val aiVerdict: String
)

data class ReportResponse(
    val report: FinancialReport
)
