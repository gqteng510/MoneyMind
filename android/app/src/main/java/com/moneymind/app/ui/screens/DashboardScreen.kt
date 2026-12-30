package com.moneymind.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneymind.app.data.model.*
import com.moneymind.app.notifications.NotificationHelper
import com.moneymind.app.ui.components.ProfileAvatar
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import com.moneymind.app.utils.TransactionFilterUtils
import java.util.Locale

@Composable
fun DashboardScreen(
    user: User,
    summary: DashboardSummaryResponse?,
    profilePictureBase64: String?,
    onManageTransactionsClick: () -> Unit,
    onImportTransactionsClick: () -> Unit = {},
    onManageBudgetClick: () -> Unit,
    onGenerateReportClick: () -> Unit,
    onNavigateToAiInsight: () -> Unit,
    onNavigateToAnalysis: () -> Unit = {},
    onNavigateToBudget: () -> Unit = {},
    onNavigateToSavings: () -> Unit = {},
    onAlertsClick: () -> Unit = {},
    onCurrencyClick: () -> Unit = {},
    selectedMonth: String = TransactionFilterUtils.currentMonthPrefix(),
    onMonthChange: (String) -> Unit = {},
    onEditTransaction: (TransactionItem) -> Unit = {},
    onDeleteTransaction: (String) -> Unit,
    onLogoutClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    val allTxs = summary?.recentTransactions ?: emptyList()
    val monthTotals = remember(allTxs, selectedMonth) {
        TransactionFilterUtils.computeMonthTotals(allTxs, selectedMonth)
    }
    val totalBalance = if (summary != null) monthTotals.allTimeBalance else 0.0
    val totalIncome = if (summary != null) monthTotals.monthIncome else 0.0
    val totalExpenses = if (summary != null) monthTotals.monthExpenses else 0.0
    val health = summary?.healthScore ?: FinancialHealth()
    var hideBalance by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") }
    var categoryFilter by remember { mutableStateOf("All") }
    var restrictToMonth by remember { mutableStateOf(true) }

    val availableCategories = remember(allTxs) {
        listOf("All") + allTxs.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filteredTxs = remember(allTxs, searchQuery, typeFilter, categoryFilter, selectedMonth, restrictToMonth) {
        TransactionFilterUtils.filterTransactions(
            transactions = allTxs,
            query = searchQuery,
            typeFilter = typeFilter,
            categoryFilter = categoryFilter,
            monthPrefix = selectedMonth,
            restrictToMonth = restrictToMonth
        )
    }
    val hasActiveFilters = searchQuery.isNotBlank() || typeFilter != "all" || categoryFilter != "All" || !restrictToMonth

    val initials = user.name
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { user.email.take(1).uppercase() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy),
        contentPadding = PaddingValues(bottom = 104.dp)
    ) {
        // 1. Maybank-Inspired Gold Hero Header (transitions cleanly into existing DeepNavy body)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(GoldLight, AccentGold, GoldDeep)
                        )
                    )
            ) {
                // Soft curved background accents matching Maybank's organic gold curves
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.18f),
                        radius = size.width * 0.55f,
                        center = Offset(size.width * 0.2f, size.height * 0.85f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.12f),
                        radius = size.width * 0.42f,
                        center = Offset(size.width * 0.88f, size.height * 0.25f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    // Top Bar: Avatar+Gear + "Hello, Name" | Bell + Logout
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onProfileClick() }
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                ProfileAvatar(
                                    profilePictureBase64 = profilePictureBase64,
                                    initials = initials,
                                    size = 46,
                                    borderWidth = 2
                                )
                                Box(
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .border(1.dp, DeepNavy.copy(alpha = 0.25f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = "Manage Account",
                                        tint = DeepNavy,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Text(
                                    text = "Hello,",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = DeepNavy.copy(alpha = 0.78f)
                                )
                                Text(
                                    text = user.name.ifBlank { "User" }.uppercase(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val unreadAlerts = NotificationHelper.unreadCount
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAlertsClick() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsNone,
                                        contentDescription = "Alerts",
                                        tint = DeepNavy,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    if (unreadAlerts > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(DangerRed)
                                        )
                                    }
                                }
                                Text(
                                    text = "Alerts",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepNavy
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onLogoutClick() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ExitToApp,
                                    contentDescription = "Logout",
                                    tint = DeepNavy,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Logout",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepNavy
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Centered Account & Balance Display (Maybank-style)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "MoneyMind Account",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DeepNavy.copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Health Score ${health.score}/100 • ${health.rating}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepNavy
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DeepNavy)
                                    .clickable { onCurrencyClick() }
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${CurrencyManager.code} (${CurrencyManager.symbol})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GoldLight
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Change Currency",
                                    tint = GoldLight,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (hideBalance) CurrencyManager.formatMasked() else CurrencyManager.format(totalBalance, spaced = true),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = DeepNavy
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.45f))
                                    .clickable { hideBalance = !hideBalance },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (hideBalance) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (hideBalance) "Show balance" else "Hide balance",
                                    tint = DeepNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "View Analysis & Budgets",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onNavigateToAnalysis() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
        }

        // 2. Quick Actions (4-Column Maybank-Style Grid on existing Blue background)
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Quick Actions",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MaybankStyleQuickAction(
                        label = "Manage\nTransaction",
                        icon = Icons.Default.ReceiptLong,
                        iconTint = GoldLight,
                        modifier = Modifier.weight(1f),
                        onClick = onManageTransactionsClick
                    )
                    MaybankStyleQuickAction(
                        label = "Manage\nBudget",
                        icon = Icons.Default.AccountBalanceWallet,
                        iconTint = AccentTeal,
                        modifier = Modifier.weight(1f),
                        onClick = onManageBudgetClick
                    )
                    MaybankStyleQuickAction(
                        label = "Generate\nReport",
                        icon = Icons.Default.PictureAsPdf,
                        iconTint = GoldLight,
                        badgeText = "PDF",
                        badgeColor = DangerRed,
                        modifier = Modifier.weight(1f),
                        onClick = onGenerateReportClick
                    )
                    MaybankStyleQuickAction(
                        label = "AI\nAdvisor",
                        icon = Icons.Default.AutoAwesome,
                        iconTint = AccentTeal,
                        badgeText = "ML",
                        badgeColor = AccentBlue,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToAiInsight
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MaybankStyleQuickAction(
                        label = "Spending\nAnalysis",
                        icon = Icons.Default.PieChart,
                        iconTint = AccentTeal,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToAnalysis
                    )
                    MaybankStyleQuickAction(
                        label = "Budget\nLimits",
                        icon = Icons.Default.Savings,
                        iconTint = GoldLight,
                        badgeText = "${summary?.budgets?.size ?: 0}",
                        badgeColor = AccentGold,
                        badgeTextColor = DeepNavy,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToBudget
                    )
                    MaybankStyleQuickAction(
                        label = "Account\nSettings",
                        icon = Icons.Default.ManageAccounts,
                        iconTint = AccentTeal,
                        modifier = Modifier.weight(1f),
                        onClick = onProfileClick
                    )
                    val unreadAlerts = NotificationHelper.unreadCount
                    MaybankStyleQuickAction(
                        label = "Alerts &\nForecast",
                        icon = Icons.Default.NotificationsActive,
                        iconTint = GoldLight,
                        badgeText = if (unreadAlerts > 0) "$unreadAlerts" else null,
                        badgeColor = DangerRed,
                        modifier = Modifier.weight(1f),
                        onClick = onAlertsClick
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // 3. Featured Section (Cashflow Summary & AI Forecast in Blue + Gold)
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Featured",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Month Switcher (< December 2026 >)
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
                Spacer(modifier = Modifier.height(10.dp))

                // Cashflow Summary Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(AccentGold.copy(alpha = 0.55f), AccentBlue.copy(alpha = 0.55f))),
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AccentGreen.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Income (Month)", fontSize = 11.sp, color = TextSecondary)
                                Text(
                                    text = if (hideBalance) CurrencyManager.formatMasked("+") else CurrencyManager.formatSigned(totalIncome, isExpense = false),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentGreen
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(DangerRed.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Expenses (Month)", fontSize = 11.sp, color = TextSecondary)
                                Text(
                                    text = if (hideBalance) CurrencyManager.formatMasked("-") else CurrencyManager.formatSigned(totalExpenses, isExpense = true),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DangerRed
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // AI Spending Forecast Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                        .clickable { onNavigateToAiInsight() }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(AccentGold.copy(alpha = 0.28f), AccentBlue.copy(alpha = 0.28f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldLight)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Spending Forecast", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                text = if (summary != null) {
                                    "Predicted spend: ${CurrencyManager.format(summary.forecast.predictedTotal)} by month-end"
                                } else {
                                    "Scikit-Learn ML analysis ready"
                                },
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AccentGold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Actual Savings & Goal Card (distinct from Remaining Balance)
                val actualMonthlySav = summary?.actualMonthlySavings ?: 0.0
                val savGoal = summary?.monthlySavingsGoal ?: 0.0
                val savPct = summary?.savingsGoalProgressPct ?: 0.0
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                        .clickable { onNavigateToSavings() }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentGreen.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Savings, contentDescription = null, tint = AccentGreen)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Savings Management", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                text = if (savGoal > 0) {
                                    "This month: ${CurrencyManager.format(actualMonthlySav)} / ${CurrencyManager.format(savGoal)} (${String.format(java.util.Locale.US, "%.1f%%", savPct)})"
                                } else if (actualMonthlySav > 0) {
                                    "Actual savings this month: ${CurrencyManager.format(actualMonthlySav)}"
                                } else {
                                    "Tap to record actual savings & set a monthly goal"
                                },
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AccentGold)
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // 4. Recent Transactions List + Search & Filter
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Transactions (${filteredTxs.size})",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Import",
                        color = AccentTeal,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onImportTransactionsClick() }
                    )
                    Text(
                        text = "+ Add",
                        color = GoldLight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onManageTransactionsClick() }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.replace("\n", "") },
                placeholder = { Text("Search by title...", fontSize = 13.sp, color = TextMuted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentTeal,
                    unfocusedBorderColor = CardBorder
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("all" to "All Types", "expense" to "Expense", "income" to "Income").forEach { (valKey, label) ->
                    val selected = typeFilter == valKey
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) AccentTeal.copy(alpha = 0.22f) else CardDark)
                            .border(1.dp, if (selected) AccentTeal else CardBorder, RoundedCornerShape(10.dp))
                            .clickable { typeFilter = valKey }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(label, color = if (selected) AccentTeal else TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (restrictToMonth) GoldLight.copy(alpha = 0.16f) else CardDark)
                        .border(1.dp, if (restrictToMonth) GoldLight else CardBorder, RoundedCornerShape(10.dp))
                        .clickable { restrictToMonth = !restrictToMonth }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (restrictToMonth) "Selected Month" else "All Months",
                        color = if (restrictToMonth) GoldLight else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                availableCategories.forEach { cat ->
                    if (cat != "All" || categoryFilter != "All") {
                        val selected = categoryFilter == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) AccentPurple.copy(alpha = 0.22f) else CardDark)
                                .border(1.dp, if (selected) AccentPurple else CardBorder, RoundedCornerShape(10.dp))
                                .clickable { categoryFilter = if (selected) "All" else cat }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (cat == "All") "All Categories" else cat,
                                color = if (selected) AccentPurple else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (hasActiveFilters) {
                    Text(
                        text = "Clear Filters",
                        color = DangerRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable {
                                searchQuery = ""
                                typeFilter = "all"
                                categoryFilter = "All"
                                restrictToMonth = true
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (filteredTxs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (allTxs.isEmpty()) {
                            "No transactions yet. Tap '+ Add' to record one!"
                        } else {
                            "No transactions match the selected month or filters."
                        },
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    if (hasActiveFilters) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = {
                            searchQuery = ""
                            typeFilter = "all"
                            categoryFilter = "All"
                            restrictToMonth = false
                        }) {
                            Text("Show All Months & Clear Filters", color = AccentTeal, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            items(filteredTxs, key = { it.id }) { tx ->
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    TransactionRow(
                        tx = tx,
                        onEdit = { onEditTransaction(tx) },
                        onDelete = { onDeleteTransaction(tx.id) }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MaybankStyleQuickAction(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeColor: Color = DangerRed,
    badgeTextColor: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.height(54.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(CardDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-2).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeTextColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            lineHeight = 14.sp
        )
    }
}

@Composable
fun TransactionRow(
    tx: TransactionItem,
    onEdit: () -> Unit = {},
    onDelete: () -> Unit
) {
    val isExpense = tx.type.lowercase() == "expense"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isExpense) DangerRed.copy(alpha = 0.15f) else AccentGreen.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isExpense) Icons.Default.ShoppingBag else Icons.Default.Paid,
                    contentDescription = null,
                    tint = if (isExpense) DangerRed else AccentGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${tx.category} • ${tx.date}",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tx.isRecurring) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AccentPurple.copy(alpha = 0.22f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Recurring",
                                color = AccentPurple,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = CurrencyManager.formatSigned(tx.amount, isExpense = isExpense),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = if (isExpense) DangerRed else AccentGreen
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = AccentTeal, modifier = Modifier.size(15.dp))
            }
            Spacer(modifier = Modifier.width(2.dp))
            IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}
