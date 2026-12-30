package com.moneymind.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneymind.app.data.model.DashboardSummaryResponse
import com.moneymind.app.data.model.TransactionItem
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import com.moneymind.app.utils.TransactionFilterUtils
import kotlin.math.max

data class CategoryExpenditureItem(
    val category: String,
    val amount: Double,
    val percentage: Double
)

internal fun computeOrderedCategorySpending(
    transactions: List<TransactionItem>,
    totalExpensesHint: Double? = null
): List<CategoryExpenditureItem> {
    val categoryMap = mutableMapOf<String, Double>()
    transactions
        .filter { it.type.equals("expense", ignoreCase = true) && it.amount > 0 }
        .forEach { tx ->
            val key = tx.category.ifBlank { "General" }
            categoryMap[key] = (categoryMap[key] ?: 0.0) + tx.amount
        }

    val computedTotal = categoryMap.values.sum()
    val denominator = if ((totalExpensesHint ?: 0.0) > 0.0) totalExpensesHint!! else computedTotal

    return categoryMap.entries
        .sortedByDescending { it.value }
        .map { (cat, amt) ->
            val pct = if (denominator > 0.0) (amt / denominator) * 100.0 else 0.0
            CategoryExpenditureItem(category = cat, amount = amt, percentage = pct)
        }
}

private val ChartPalette = listOf(
    GoldLight,
    AccentTeal,
    AccentPurple,
    AccentGreen,
    AccentAmber,
    DangerRed,
    AccentBlue,
    Color(0xFFEC4899)
)

@Composable
fun AnalysisScreen(
    summary: DashboardSummaryResponse?,
    selectedMonth: String = TransactionFilterUtils.currentMonthPrefix(),
    onMonthChange: (String) -> Unit = {}
) {
    val txs = summary?.recentTransactions ?: emptyList()
    val currentMonthTxs = txs.filter { it.date.startsWith(selectedMonth) }
    val monthTotals = TransactionFilterUtils.computeMonthTotals(txs, selectedMonth)
    val totalIncome = if (summary != null) monthTotals.monthIncome else 0.0
    val totalExpenses = if (summary != null) monthTotals.monthExpenses else 0.0
    val netBalance = if (summary != null) monthTotals.allTimeBalance else 0.0
    val orderedCategories = computeOrderedCategorySpending(currentMonthTxs, totalExpenses)

    val incomeCount = currentMonthTxs.count { it.type.equals("income", ignoreCase = true) }
    val expenseCount = currentMonthTxs.count { it.type.equals("expense", ignoreCase = true) }
    val actualMonthlySavings = summary?.actualMonthlySavings ?: 0.0
    val totalAccumulatedSavings = summary?.totalAccumulatedSavings ?: 0.0
    val monthlySavingsGoal = summary?.monthlySavingsGoal ?: 0.0
    val goalProgressPct = summary?.savingsGoalProgressPct ?: 0.0
    val hasSavingsRecords = summary?.hasSavingsRecords ?: false
    val savingsRatePct = summary?.healthScore?.savingsRatePct ?: 0.0
    val savingsBehaviourScore = summary?.healthScore?.savingsBehaviourScore
    val savingsBehaviourStatus = summary?.healthScore?.savingsBehaviourStatus ?: "Unavailable"
    val healthScore = summary?.healthScore?.score ?: 100
    val healthRating = summary?.healthScore?.rating ?: "New Account"
    val dailyVelocity = summary?.forecast?.dailyVelocity ?: 0.0
    val predictedTotal = summary?.forecast?.predictedTotal ?: 0.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy)
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 100.dp)
    ) {
        // 1. Header
        item {
            Text(
                text = "Financial Analysis",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = "Income, expenses, spending charts & summaries",
                fontSize = 13.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onMonthChange(TransactionFilterUtils.shiftMonth(selectedMonth, -1)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Month", tint = AccentTeal)
                }
                Text(
                    text = TransactionFilterUtils.formatMonthLabel(selectedMonth),
                    color = GoldLight,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { onMonthChange(TransactionFilterUtils.shiftMonth(selectedMonth, 1)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Month", tint = AccentTeal)
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // 2. Income, Expenses & Net Summary Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnalysisMetricCard(
                    title = "INCOME",
                    value = CurrencyManager.format(totalIncome),
                    subtitle = "$incomeCount entries",
                    accentColor = AccentGreen,
                    modifier = Modifier.weight(1f)
                )
                AnalysisMetricCard(
                    title = "EXPENSES",
                    value = CurrencyManager.format(totalExpenses),
                    subtitle = "$expenseCount entries",
                    accentColor = DangerRed,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "REMAINING BALANCE (INCOME - EXPENSES)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = CurrencyManager.formatSigned(
                                kotlin.math.abs(netBalance),
                                isExpense = netBalance < 0
                            ),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (netBalance >= 0) GoldLight else DangerRed
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                (if (hasSavingsRecords && savingsRatePct > 0) AccentGreen else ChipBackground).copy(alpha = 0.25f)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (savingsBehaviourStatus == "Available") {
                                "Savings ${savingsRatePct.toInt()}%"
                            } else {
                                "Savings: Unavailable"
                            },
                            color = if (savingsBehaviourStatus == "Available") AccentGreen else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnalysisMetricCard(
                    title = "ACTUAL SAVINGS (MONTH)",
                    value = CurrencyManager.format(actualMonthlySavings),
                    subtitle = if (monthlySavingsGoal > 0) {
                        "${String.format(java.util.Locale.US, "%.1f%%", goalProgressPct)} of ${CurrencyManager.format(monthlySavingsGoal)}"
                    } else {
                        "No monthly goal set"
                    },
                    accentColor = GoldLight,
                    modifier = Modifier.weight(1f)
                )
                AnalysisMetricCard(
                    title = "TOTAL SAVED",
                    value = CurrencyManager.format(totalAccumulatedSavings),
                    subtitle = "${summary?.savingsRecords?.size ?: 0} savings entries",
                    accentColor = AccentTeal,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // 3. Spending Charts (Income vs Expenses + Category Donut)
        item {
            Text(
                text = "Spending Charts",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Income vs Expense Comparison Bar Chart
            IncomeVsExpenseChartCard(
                totalIncome = totalIncome,
                totalExpenses = totalExpenses
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Category Distribution Donut Chart
            CategoryDonutChartCard(
                orderedCategories = orderedCategories,
                totalExpenses = totalExpenses
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        // 4. Financial Summary
        item {
            Text(
                text = "Financial Summary",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            FinancialSummaryCard(
                totalIncome = totalIncome,
                totalExpenses = totalExpenses,
                netBalance = netBalance,
                actualMonthlySavings = actualMonthlySavings,
                savingsRatePct = savingsRatePct,
                savingsBehaviourScore = savingsBehaviourScore,
                savingsBehaviourStatus = savingsBehaviourStatus,
                hasSavingsRecords = hasSavingsRecords,
                healthScore = healthScore,
                healthRating = healthRating,
                dailyVelocity = dailyVelocity,
                predictedTotal = predictedTotal,
                topCategory = orderedCategories.firstOrNull(),
                transactionCount = txs.size
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        // 5. Category Breakdown (Highest to Lowest Expenditure)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Category Breakdown",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Highest to lowest",
                    fontSize = 12.sp,
                    color = AccentTeal,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (orderedCategories.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                ) {
                    Text(
                        text = "No expense categories found yet. Add or import transactions to see your spending breakdown.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            itemsIndexed(orderedCategories) { index, item ->
                val color = ChartPalette[index % ChartPalette.size]
                val ratio = (item.percentage / 100.0).toFloat().coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${index + 1}. ${item.category}",
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${CurrencyManager.format(item.amount)} (${item.percentage.toInt()}%)",
                            color = color,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = ratio,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = color,
                        trackColor = ChipBackground
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun AnalysisMetricCard(
    title: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = modifier.border(1.dp, CardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun IncomeVsExpenseChartCard(
    totalIncome: Double,
    totalExpenses: Double
) {
    val maxVal = max(1.0, max(totalIncome, totalExpenses))
    val incomeFrac = (totalIncome / maxVal).toFloat().coerceIn(0f, 1f)
    val expenseFrac = (totalExpenses / maxVal).toFloat().coerceIn(0f, 1f)
    val spendRatioPct = if (totalIncome > 0) ((totalExpenses / totalIncome) * 100.0).toInt() else 0

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Income vs Expenses",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = if (totalIncome > 0) "$spendRatioPct% of income spent" else "No income logged",
                    fontSize = 11.sp,
                    color = if (totalIncome > 0 && spendRatioPct > 85) DangerRed else TextSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(14.dp))

            // Income Bar
            ChartBarRow(
                label = "Income",
                amountText = CurrencyManager.format(totalIncome),
                fraction = incomeFrac,
                color = AccentGreen
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Expenses Bar
            ChartBarRow(
                label = "Expenses",
                amountText = CurrencyManager.format(totalExpenses),
                fraction = expenseFrac,
                color = DangerRed
            )
        }
    }
}

@Composable
private fun ChartBarRow(
    label: String,
    amountText: String,
    fraction: Float,
    color: Color
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(text = amountText, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ChipBackground)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun CategoryDonutChartCard(
    orderedCategories: List<CategoryExpenditureItem>,
    totalExpenses: Double
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Expenditure Distribution",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (orderedCategories.isEmpty()) {
                Text(
                    text = "Add expenses to visualize your spending chart.",
                    color = TextMuted,
                    fontSize = 12.sp
                )
            } else {
                val sumCategories = orderedCategories.sumOf { it.amount }.coerceAtLeast(1.0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(124.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            var startAngle = -90f
                            orderedCategories.forEachIndexed { idx, cat ->
                                val sweep = ((cat.amount / sumCategories) * 360.0).toFloat()
                                val color = ChartPalette[idx % ChartPalette.size]
                                drawArc(
                                    color = color,
                                    startAngle = startAngle,
                                    sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                                    useCenter = false,
                                    style = Stroke(width = 22f, cap = StrokeCap.Butt)
                                )
                                startAngle += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Total",
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                            Text(
                                text = CurrencyManager.format(totalExpenses),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = GoldLight,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        orderedCategories.take(5).forEachIndexed { idx, cat ->
                            val color = ChartPalette[idx % ChartPalette.size]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = cat.category,
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${cat.percentage.toInt()}%",
                                    color = color,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinancialSummaryCard(
    totalIncome: Double,
    totalExpenses: Double,
    netBalance: Double,
    actualMonthlySavings: Double,
    savingsRatePct: Double,
    savingsBehaviourScore: Int?,
    savingsBehaviourStatus: String,
    hasSavingsRecords: Boolean,
    healthScore: Int,
    healthRating: String,
    dailyVelocity: Double,
    predictedTotal: Double,
    topCategory: CategoryExpenditureItem?,
    transactionCount: Int
) {
    val summaryNarrative = when {
        transactionCount == 0 && !hasSavingsRecords ->
            "No transactions or savings recorded yet. Add or import data to generate your financial summary."
        netBalance < 0 ->
            "Expenses (${CurrencyManager.format(totalExpenses)}) exceed income (${CurrencyManager.format(totalIncome)}) by ${CurrencyManager.format(kotlin.math.abs(netBalance))}. Review ${topCategory?.category ?: "your top spending"} to restore positive cashflow."
        savingsBehaviourStatus != "Available" ->
            "Remaining balance is ${CurrencyManager.format(netBalance)}, but no actual savings records are logged for this month yet (Savings Behaviour: Unavailable). Log intentional savings in Budget & Savings to complete your score."
        savingsRatePct >= 20.0 ->
            "Strong financial discipline: you saved ${CurrencyManager.format(actualMonthlySavings)} (${savingsRatePct.toInt()}% of monthly income) while keeping a remaining balance of ${CurrencyManager.format(netBalance)}."
        else ->
            "Remaining balance is ${CurrencyManager.format(netBalance)}, with ${CurrencyManager.format(actualMonthlySavings)} (${savingsRatePct.toInt()}%) saved this month. ${topCategory?.let { "Reducing ${it.category} (${it.percentage.toInt()}% of spend) can help reach the 20% savings target." } ?: ""}"
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SummaryStatRow("Financial Health", "$healthScore / 100 ($healthRating)", AccentTeal)
            SummaryStatRow(
                "Savings Behaviour",
                if (savingsBehaviourScore != null) "$savingsBehaviourScore / 100 (${savingsRatePct.toInt()}% rate)" else "Unavailable",
                if (savingsBehaviourScore != null) AccentGreen else TextMuted
            )
            SummaryStatRow("Daily Spending Velocity", "${CurrencyManager.format(dailyVelocity)} / day", TextPrimary)
            SummaryStatRow("Forecasted Month-End Spend", CurrencyManager.format(predictedTotal), GoldLight)
            SummaryStatRow(
                "Top Expense Category",
                topCategory?.let { "${it.category} (${CurrencyManager.format(it.amount)})" } ?: "None yet",
                if (topCategory != null) DangerRed else TextMuted
            )
            SummaryStatRow("Total Recorded Transactions", "$transactionCount", TextPrimary)

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = CardBorder)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = summaryNarrative,
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun SummaryStatRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
