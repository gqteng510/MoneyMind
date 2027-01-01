package com.moneymind.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.moneymind.app.data.model.*
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager

@Composable
fun AiInsightScreen(
    forecast: SpendingForecast?,
    anomalies: List<AnomalyItem>,
    insights: List<ProactiveInsight>,
    chatMessages: List<ChatMessage>,
    onSendMessage: (String) -> Unit,
    isLoadingReply: Boolean = false,
    chatError: String? = null
) {
    var inputQuery by remember { mutableStateOf("") }
    var showRecommendationsDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val recommendationCount = insights.size + anomalies.size

    val quickPrompts = listOf(
        "How can I improve my financial health next month?",
        "What are the biggest problems with my spending habits?",
        "How can I save more money?",
        "Which category do I spend the most on?",
        "Am I still within my budget?",
        "Compare my spending with last month",
        "Are there any unusual expenses?",
        "How much will I spend by month-end?"
    )

    LaunchedEffect(chatMessages.size, isLoadingReply) {
        val lastIndex = if (isLoadingReply) chatMessages.size else (chatMessages.size - 1)
        if (lastIndex >= 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy)
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 12.dp)
    ) {
        // Header with Top-Right AI Recommendations Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AccentTeal.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("MoneyMind AI Assistant", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("Personal Financial Advisor", fontSize = 11.sp, color = TextSecondary)
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(GoldLight.copy(alpha = 0.14f))
                    .border(1.dp, GoldLight.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable { showRecommendationsDialog = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lightbulb,
                    contentDescription = "AI Recommendations",
                    tint = GoldLight,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (recommendationCount > 0) "Insights ($recommendationCount)" else "Insights",
                    color = GoldLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quick Suggestion Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { prompt ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(ChipBackground)
                        .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        .clickable(enabled = !isLoadingReply) { onSendMessage(prompt) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(prompt, color = AccentTeal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Pure Chat Conversation
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Chat Messages
            items(chatMessages) { msg ->
                val isUser = msg.sender == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isUser) AccentTeal else CardDark)
                            .border(1.dp, if (isUser) AccentTeal else CardBorder, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = msg.text,
                            color = if (isUser) Color.White else TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            if (isLoadingReply) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AccentTeal
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("MoneyMind AI is analysing your financial data...", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        if (!chatError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = chatError,
                color = AccentAmber,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentAmber.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Input Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputQuery,
                onValueChange = { inputQuery = it },
                placeholder = { Text("Ask MoneyMind Advisor...", fontSize = 13.sp) },
                enabled = !isLoadingReply,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentTeal,
                    unfocusedBorderColor = CardBorder
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (inputQuery.isNotBlank() && !isLoadingReply) {
                        val q = inputQuery.trim()
                        inputQuery = ""
                        onSendMessage(q)
                    }
                },
                enabled = !isLoadingReply,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (isLoadingReply) ChipBackground else AccentTeal)
            ) {
                Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }

    if (showRecommendationsDialog) {
        AiRecommendationsDialog(
            forecast = forecast,
            anomalies = anomalies,
            insights = insights,
            onDismiss = { showRecommendationsDialog = false }
        )
    }
}

@Composable
private fun AiRecommendationsDialog(
    forecast: SpendingForecast?,
    anomalies: List<AnomalyItem>,
    insights: List<ProactiveInsight>,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = DeepNavy),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lightbulb, contentDescription = null, tint = GoldLight, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("AI Recommendations", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("ML Forecast & Explainable Insights", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("ML SPENDING FORECAST", color = AccentTeal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Predicted Month-End Spend: ${CurrencyManager.format(forecast?.predictedTotal ?: 0.0)}",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = if ((forecast?.confidenceScore ?: 0.0) > 0.0) {
                                        "Linear regression (${((forecast?.confidenceScore ?: 0.0) * 100).toInt()}% statistical fit)"
                                    } else {
                                        "Add transactions to generate a month-end forecast"
                                    },
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    if (anomalies.isNotEmpty()) {
                        item {
                            val anom = anomalies.first()
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.1f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, DangerRed.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = DangerRed)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Unusual Spending Detected (${anom.category})", color = DangerRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(anom.reason, color = TextPrimary, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (insights.isNotEmpty()) {
                        item {
                            Text(
                                text = "Prioritized Recommendations (${insights.size})",
                                color = GoldLight,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(insights, key = { "${it.id}_${it.supportingData}" }) { rec ->
                            ExplainableRecommendationCard(rec = rec)
                        }
                    } else {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = CardDark),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                            ) {
                                Text(
                                    text = "No recommendations yet. Add transactions, budgets, or savings records to generate personalized insights.",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp)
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
private fun ExplainableRecommendationCard(rec: ProactiveInsight) {
    val priorityColor = when (rec.priority.lowercase()) {
        "high" -> DangerRed
        "medium" -> AccentAmber
        else -> AccentGreen
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, priorityColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = rec.title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(priorityColor.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${rec.priority} Priority",
                        color = priorityColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (rec.detectedBehaviour.isNotBlank()) {
                Text("Detected: ${rec.detectedBehaviour}", color = AccentTeal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            if (rec.supportingData.isNotBlank()) {
                Text("Data: ${rec.supportingData}", color = GoldLight, fontSize = 11.sp)
            }
            Text(
                text = rec.explanation.ifBlank { rec.message },
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            if (rec.suggestedAction.isNotBlank()) {
                Text("Action: ${rec.suggestedAction}", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
