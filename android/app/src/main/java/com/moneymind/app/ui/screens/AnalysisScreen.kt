package com.moneymind.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneymind.app.data.model.DashboardSummaryResponse
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager

@Composable
fun AnalysisScreen(summary: DashboardSummaryResponse?) {
    val txs = summary?.recentTransactions ?: emptyList()
    val totalExpenses = summary?.totalExpenses ?: 0.0

    // Compute category breakdown
    val categoryMap = mutableMapOf<String, Double>()
    txs.filter { it.type.lowercase() == "expense" }.forEach {
        categoryMap[it.category] = (categoryMap[it.category] ?: 0.0) + it.amount
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy)
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 100.dp)
    ) {
        item {
            Text("Financial Analysis", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Text("Machine learning-assisted expense analytics", fontSize = 13.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Spending Velocity Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = CardDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("SPENDING VELOCITY (Pandas / NumPy)", fontSize = 11.sp, color = AccentTeal, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "${CurrencyManager.format(summary?.forecast?.dailyVelocity ?: 0.0)} / day",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Based on cumulative daily burn rate, confidence score is ${(summary?.forecast?.confidenceScore ?: 0.8) * 100}%",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Category Breakdown Progress Bars
        item {
            Text("Category Breakdown", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (categoryMap.isEmpty()) {
            item {
                Text("No expense categories found yet.", color = TextMuted, fontSize = 13.sp)
            }
        } else {
            categoryMap.forEach { (cat, amount) ->
                val ratio = if (totalExpenses > 0) (amount / totalExpenses).toFloat() else 0f
                item {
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
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(cat, fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 14.sp)
                            Text("${CurrencyManager.format(amount)} (${(ratio * 100).toInt()}%)", color = AccentTeal, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = ratio.coerceIn(0f, 1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = AccentTeal,
                            trackColor = ChipBackground
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}
