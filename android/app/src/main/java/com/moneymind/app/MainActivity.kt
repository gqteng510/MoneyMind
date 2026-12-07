package com.moneymind.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.firebase.messaging.FirebaseMessaging
import com.moneymind.app.data.firebase.FirebaseRepository
import com.moneymind.app.data.model.*
import com.moneymind.app.data.remote.RetrofitClient
import com.moneymind.app.notifications.NotificationHelper
import com.moneymind.app.ui.components.*
import com.moneymind.app.ui.screens.*
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationHelper.createNotificationChannels(this)
        NotificationHelper.loadHistory(this)
        CurrencyManager.load(this)
        RetrofitClient.load(this)

        setContent {
            MoneyMindTheme {
                var currentUser    by remember { mutableStateOf<User?>(null) }
                var currentTab     by remember { mutableStateOf(NavigationTab.HOME) }
                var summaryData    by remember { mutableStateOf<DashboardSummaryResponse?>(null) }
                var profilePicture by remember { mutableStateOf<String?>(null) }

                var chatMessages by remember {
                    mutableStateOf(
                        listOf(
                            ChatMessage(
                                sender = "ai",
                                text = "Hello! I am your MoneyMind AI Financial Advisor. Ask me anything about your spending forecast, budget limits, or savings recommendations!"
                            )
                        )
                    )
                }

                var showAddTxDialog        by remember { mutableStateOf(false) }
                var showManageBudgetDialog by remember { mutableStateOf(false) }
                var showLogoutConfirmDialog by remember { mutableStateOf(false) }
                var showCurrencyDialog     by remember { mutableStateOf(false) }
                var currentReport          by remember { mutableStateOf<FinancialReport?>(null) }

                val coroutineScope = rememberCoroutineScope()

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ -> }

                fun updateCurrencyPreference(code: String, user: User?) {
                    CurrencyManager.setCurrency(this@MainActivity, code)
                    if (user != null) {
                        coroutineScope.launch {
                            FirebaseRepository.updateUserCurrency(user.email, code)
                        }
                    }
                }

                fun setupNotificationsAndFcm(user: User) {
                    NotificationHelper.setLoggedInEmail(this@MainActivity, user.email)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !NotificationHelper.hasNotificationPermission(this@MainActivity)
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    try {
                        FirebaseMessaging.getInstance().subscribeToTopic("moneymind_alerts")
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            if (!token.isNullOrBlank()) {
                                NotificationHelper.saveFcmTokenLocally(this@MainActivity, token)
                                coroutineScope.launch {
                                    FirebaseRepository.syncFcmToken(user.email, token)
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                // Refresh dashboard data from Firebase without wiping existing data on transient errors
                fun refreshData(user: User) {
                    coroutineScope.launch {
                        val res = FirebaseRepository.getDashboardDataResult(user)
                        res.onSuccess { updated ->
                            summaryData = updated
                        }.onFailure { err ->
                            if (summaryData == null) {
                                summaryData = FirebaseRepository.getDashboardData(user)
                            }
                            Toast.makeText(
                                this@MainActivity,
                                "Sync warning: ${err.message ?: "Unable to refresh records"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

                // Load profile picture & currency preference from Firebase after login
                fun loadProfilePicture(user: User) {
                    coroutineScope.launch {
                        profilePicture = FirebaseRepository.getProfilePicture(user.email)
                    }
                    coroutineScope.launch {
                        val savedCurrency = FirebaseRepository.getUserCurrency(user.email)
                        if (!savedCurrency.isNullOrBlank()) {
                            CurrencyManager.setCurrency(this@MainActivity, savedCurrency)
                        }
                    }
                }

                Surface(modifier = Modifier.fillMaxSize(), color = DeepNavy) {
                    if (currentUser == null) {
                        // ── Auth Screen ──────────────────────────────────────────
                        AuthScreen(
                            onAuthSuccess = { user ->
                                currentUser = user
                                refreshData(user)
                                loadProfilePicture(user)
                                setupNotificationsAndFcm(user)
                            },
                            onLoginClick = { email, pass, callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.loginUser(email, pass)
                                    if (result.isSuccess) callback(result.getOrNull(), null)
                                    else callback(null, result.exceptionOrNull()?.message ?: "Login failed")
                                }
                            },
                            onRegisterClick = { name, email, pass, callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.registerUser(name, email, pass)
                                    if (result.isSuccess) callback(result.getOrNull(), null)
                                    else callback(null, result.exceptionOrNull()?.message ?: "Registration failed")
                                }
                            }
                        )
                    } else {
                        // ── Main App Shell ───────────────────────────────────────
                        Scaffold(
                            containerColor = DeepNavy,
                            bottomBar = {
                                MoneyMindBottomBar(
                                    currentTab = currentTab,
                                    onTabSelected = { tab ->
                                        if (tab == NavigationTab.TRANSACTIONS) {
                                            showAddTxDialog = true
                                        } else {
                                            currentTab = tab
                                        }
                                    }
                                )
                            }
                        ) { paddingValues ->
                            Box(modifier = Modifier.padding(paddingValues)) {
                                when (currentTab) {

                                    // ── Home / Dashboard ────────────────────────
                                    NavigationTab.HOME, NavigationTab.TRANSACTIONS -> {
                                        DashboardScreen(
                                            user = currentUser!!,
                                            summary = summaryData,
                                            profilePictureBase64 = profilePicture,
                                            onManageTransactionsClick = { showAddTxDialog = true },
                                            onManageBudgetClick = { showManageBudgetDialog = true },
                                            onGenerateReportClick = {
                                                generateLocalReportFallback(currentUser!!, summaryData) { currentReport = it }
                                            },
                                            onNavigateToAiInsight = { currentTab = NavigationTab.AI_INSIGHT },
                                            onNavigateToAnalysis = { currentTab = NavigationTab.ANALYSIS },
                                            onNavigateToBudget = { currentTab = NavigationTab.BUDGET },
                                            onAlertsClick = { currentTab = NavigationTab.ALERTS },
                                            onCurrencyClick = { showCurrencyDialog = true },
                                            onDeleteTransaction = { txId ->
                                                coroutineScope.launch {
                                                    FirebaseRepository.deleteTransaction(currentUser!!.email, txId)
                                                    refreshData(currentUser!!)
                                                }
                                            },
                                            onLogoutClick = { showLogoutConfirmDialog = true },
                                            onProfileClick = { currentTab = NavigationTab.PROFILE }
                                        )
                                    }

                                    // ── Analysis ────────────────────────────────
                                    NavigationTab.ANALYSIS -> {
                                        AnalysisScreen(summary = summaryData)
                                    }

                                    // ── Budget ──────────────────────────────────
                                    NavigationTab.BUDGET -> {
                                        BudgetScreen(
                                            budgets = summaryData?.budgets ?: emptyList(),
                                            onAddBudgetClick = { showManageBudgetDialog = true },
                                            onDeleteBudget = { budgetId ->
                                                coroutineScope.launch {
                                                    FirebaseRepository.deleteBudget(budgetId)
                                                    refreshData(currentUser!!)
                                                }
                                            }
                                        )
                                    }

                                    // ── AI Insight ──────────────────────────────
                                    NavigationTab.AI_INSIGHT -> {
                                        val hasTxs = (summaryData?.recentTransactions?.size ?: 0) > 0
                                        AiInsightScreen(
                                            forecast = summaryData?.forecast,
                                            anomalies = if (hasTxs) listOf(
                                                AnomalyItem("a1", "High Expense Alert", 260.0, "Food & Dining", "2026-09-12", "HIGH", "Expense is significantly above your typical average")
                                            ) else emptyList(),
                                            insights = summaryData?.proactiveInsights ?: emptyList(),
                                            chatMessages = chatMessages,
                                            onSendMessage = { query ->
                                                chatMessages = chatMessages + ChatMessage("user", query)
                                                coroutineScope.launch {
                                                    try {
                                                        val res = RetrofitClient.apiService.chatWithAdvisor(
                                                            email = currentUser!!.email,
                                                            userName = currentUser!!.name,
                                                            body = mapOf("message" to query)
                                                        )
                                                        val reply = res.body()?.get("ai_response")
                                                            ?: "I evaluated your finances. Keep tracking your transactions!"
                                                        chatMessages = chatMessages + ChatMessage("ai", reply)
                                                    } catch (e: Exception) {
                                                        val bal = summaryData?.totalBalance ?: 0.0
                                                        chatMessages = chatMessages + ChatMessage(
                                                            "ai",
                                                            if (!hasTxs) "Welcome ${currentUser!!.name}! Your account is fresh. Tap '+ Add' to record your first income or expense!"
                                                            else "AI Analysis: Based on your balance of ${CurrencyManager.format(bal)}, your spending looks healthy. Keep logging transactions!"
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }

                                    // ── Profile / Manage Account ─────────────────
                                    NavigationTab.PROFILE -> {
                                        ManageAccountScreen(
                                            user = currentUser!!,
                                            profilePictureBase64 = profilePicture,
                                            onBack = { currentTab = NavigationTab.HOME },
                                            onChangeName = { newName, callback ->
                                                coroutineScope.launch {
                                                    val res = FirebaseRepository.updateUserName(currentUser!!.email, newName)
                                                    if (res.isSuccess) {
                                                        currentUser = currentUser!!.copy(name = newName)
                                                        callback(true, null)
                                                    } else {
                                                        callback(false, res.exceptionOrNull()?.message)
                                                    }
                                                }
                                            },
                                            onChangePassword = { currentPass, newPass, callback ->
                                                coroutineScope.launch {
                                                    val res = FirebaseRepository.changePassword(
                                                        currentUser!!.email, currentPass, newPass
                                                    )
                                                    callback(res.isSuccess, res.exceptionOrNull()?.message)
                                                }
                                            },
                                            onDeleteAccount = { password, callback ->
                                                coroutineScope.launch {
                                                    val res = FirebaseRepository.deleteAccount(
                                                        currentUser!!.email, password
                                                    )
                                                    callback(res.isSuccess, res.exceptionOrNull()?.message)
                                                }
                                            },
                                            onAccountDeleted = {
                                                NotificationHelper.setLoggedInEmail(this@MainActivity, null)
                                                FirebaseRepository.logout()
                                                currentUser = null
                                                summaryData = null
                                                profilePicture = null
                                                currentTab = NavigationTab.HOME
                                            },
                                            onProfilePictureChanged = { base64 ->
                                                profilePicture = base64
                                                coroutineScope.launch {
                                                    FirebaseRepository.saveProfilePicture(
                                                        currentUser!!.email, base64
                                                    )
                                                }
                                            },
                                            onCurrencyChanged = { code ->
                                                updateCurrencyPreference(code, currentUser)
                                            }
                                        )
                                    }

                                    // ── Alerts & Notification History ──────────
                                    NavigationTab.ALERTS -> {
                                        AlertsScreen(
                                            summary = summaryData,
                                            onBack = { currentTab = NavigationTab.HOME }
                                        )
                                    }
                                }
                            }
                        }

                        // ── Global Dialogs ───────────────────────────────────────
                        if (showAddTxDialog) {
                            AddTransactionDialog(
                                onDismiss = { showAddTxDialog = false },
                                onConfirm = { title, amount, type, category ->
                                    showAddTxDialog = false
                                    coroutineScope.launch {
                                        val user = currentUser ?: return@launch
                                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                        val saved = FirebaseRepository.addTransaction(
                                            userEmail = user.email,
                                            title = title, amount = amount,
                                            type = type, category = category, date = today
                                        )
                                        if (!saved) {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Failed to save transaction. Check your connection.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        val res = FirebaseRepository.getDashboardDataResult(user)
                                        res.onSuccess { updated ->
                                            summaryData = updated
                                            FirebaseRepository.evaluateSpendingAlert(category, amount, type, updated)
                                                ?.let { (alertTitle, alertBody) ->
                                                    NotificationHelper.showNotification(
                                                        context = this@MainActivity,
                                                        title = alertTitle,
                                                        body = alertBody,
                                                        channelId = NotificationHelper.CHANNEL_SPENDING_ALERTS
                                                    )
                                                }
                                        }.onFailure {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Saved, but refresh failed. Tap again to sync.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            )
                        }

                        if (showManageBudgetDialog) {
                            ManageBudgetDialog(
                                onDismiss = { showManageBudgetDialog = false },
                                onSave = { cat, limit ->
                                    showManageBudgetDialog = false
                                    coroutineScope.launch {
                                        val user = currentUser ?: return@launch
                                        val saved = FirebaseRepository.saveOrUpdateBudget(
                                            userEmail = user.email,
                                            category = cat, limit = limit
                                        )
                                        if (!saved) {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Failed to save budget. Check your connection.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        val res = FirebaseRepository.getDashboardDataResult(user)
                                        res.onSuccess { updated ->
                                            summaryData = updated
                                            FirebaseRepository.evaluateSpendingAlert(cat, 0.0, "expense", updated)
                                                ?.let { (alertTitle, alertBody) ->
                                                    NotificationHelper.showNotification(
                                                        context = this@MainActivity,
                                                        title = alertTitle,
                                                        body = alertBody,
                                                        channelId = NotificationHelper.CHANNEL_SPENDING_ALERTS
                                                    )
                                                }
                                        }.onFailure {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Budget saved, but refresh failed.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            )
                        }

                        if (currentReport != null) {
                            ReportSummaryDialog(
                                report = currentReport,
                                onDismiss = { currentReport = null }
                            )
                        }

                        if (showCurrencyDialog) {
                            CurrencyPickerDialog(
                                currentCode = CurrencyManager.code,
                                onDismiss = { showCurrencyDialog = false },
                                onSelect = { selected ->
                                    showCurrencyDialog = false
                                    updateCurrencyPreference(selected.code, currentUser)
                                }
                            )
                        }

                        if (showLogoutConfirmDialog) {
                            AlertDialog(
                                onDismissRequest = { showLogoutConfirmDialog = false },
                                title = {
                                    Text("Log Out", color = TextPrimary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                },
                                text = {
                                    Text("Are you sure you want to sign out of MoneyMind?", color = TextSecondary)
                                },
                                containerColor = CardDark,
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            showLogoutConfirmDialog = false
                                            NotificationHelper.setLoggedInEmail(this@MainActivity, null)
                                            FirebaseRepository.logout()
                                            currentUser = null
                                            summaryData = null
                                            profilePicture = null
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                                    ) {
                                        Text("Log Out", color = androidx.compose.ui.graphics.Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showLogoutConfirmDialog = false }) {
                                        Text("Cancel", color = TextSecondary)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun generateLocalReportFallback(user: User, summary: DashboardSummaryResponse?, onDone: (FinancialReport) -> Unit) {
        val income = summary?.totalIncome ?: 0.0
        val expenses = summary?.totalExpenses ?: 0.0
        val netSavings = income - expenses
        val savingsRate = if (income > 0) (netSavings / income) * 100 else 0.0
        val txCount = summary?.recentTransactions?.size ?: 0
        val rep = FinancialReport(
            reportId = "MM-REP-${System.currentTimeMillis() % 100000}",
            generatedAt = SimpleDateFormat("MMMM dd, yyyy hh:mm a", Locale.getDefault()).format(Date()),
            period = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()),
            userName = user.name.ifBlank { "MoneyMind User" },
            executiveSummary = ExecutiveSummary(
                totalIncome = income,
                totalExpenses = expenses,
                netSavings = netSavings,
                savingsRatePercent = savingsRate,
                healthScore = if (txCount == 0) 100 else (summary?.healthScore?.score ?: 85),
                healthRating = if (txCount == 0) "New Account" else (summary?.healthScore?.rating ?: "Good"),
                forecastedMonthEndSpend = summary?.forecast?.predictedTotal ?: expenses
            ),
            topSpendingCategories = (summary?.recentTransactions
                ?.filter { it.type.equals("expense", ignoreCase = true) }
                ?.groupBy { it.category }
                ?.map { (cat, txs) ->
                    val catTotal = txs.sumOf { it.amount }
                    CategorySpend(cat, catTotal, if (expenses > 0) (catTotal / expenses * 100) else 0.0)
                }
                ?.sortedByDescending { it.amount }
                ?.takeIf { it.isNotEmpty() }
                ?: summary?.budgets?.map {
                    CategorySpend(it.category, it.spent, if (expenses > 0) (it.spent / expenses * 100) else 0.0)
                }
                ?: emptyList()),
            budgetCompliance = summary?.budgets?.map {
                BudgetAdherence(it.category, it.limit, it.spent, it.limit - it.spent, if (it.spent <= it.limit) "Within Budget" else "Exceeded")
            } ?: emptyList(),
            transactionCount = txCount,
            aiVerdict = if (txCount == 0)
                "Welcome to MoneyMind! Your account is brand new. Record income or expenses using the '+ Add' button."
            else
                "Synced with Cloud Firestore. Total net balance is ${CurrencyManager.format(netSavings)}. Continue logging transactions daily."
        )
        onDone(rep)
    }
}
