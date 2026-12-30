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
import com.moneymind.app.utils.TransactionFilterUtils
import com.moneymind.app.workers.RecurringTransactionWorker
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
        RecurringTransactionWorker.schedulePeriodic(this)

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
                var editingTransaction     by remember { mutableStateOf<TransactionItem?>(null) }
                var isEditingTxSaving      by remember { mutableStateOf(false) }
                var editTxError            by remember { mutableStateOf<String?>(null) }
                var showImportTxDialog     by remember { mutableStateOf(false) }
                var showManageBudgetDialog by remember { mutableStateOf(false) }
                var budgetSection          by remember { mutableStateOf(0) }
                var selectedMonth          by remember { mutableStateOf(TransactionFilterUtils.currentMonthPrefix()) }
                var showAddEditSavingsDialog by remember { mutableStateOf(false) }
                var editingSavingsRecord   by remember { mutableStateOf<SavingsRecord?>(null) }
                var showSavingsGoalDialog  by remember { mutableStateOf(false) }
                var showAddEditRecurringDialog by remember { mutableStateOf(false) }
                var editingRecurring       by remember { mutableStateOf<RecurringTransaction?>(null) }
                var isRecurringSaving      by remember { mutableStateOf(false) }
                var recurringError         by remember { mutableStateOf<String?>(null) }
                var isAiChatLoading        by remember { mutableStateOf(false) }
                var aiChatError            by remember { mutableStateOf<String?>(null) }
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
                                com.moneymind.app.data.firebase.FirebaseRestClient.currentSession?.let { sess ->
                                    com.moneymind.app.data.firebase.SecureSessionStore.save(
                                        this@MainActivity, sess.uid, sess.email, sess.refreshToken
                                    )
                                }
                                RecurringTransactionWorker.schedulePeriodic(this@MainActivity)
                                RecurringTransactionWorker.triggerImmediate(this@MainActivity)
                                refreshData(user)
                                loadProfilePicture(user)
                                setupNotificationsAndFcm(user)
                            },
                            onLoginClick = { email, pass, callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.loginUser(email, pass)
                                    if (result.isSuccess) {
                                        callback(result.getOrNull(), null, false)
                                    } else {
                                        val err = result.exceptionOrNull()
                                        val needsVerify = err is com.moneymind.app.data.firebase.EmailNotVerifiedException
                                        callback(null, err?.message ?: "Login failed", needsVerify)
                                    }
                                }
                            },
                            onRegisterClick = { name, email, pass, callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.registerUser(name, email, pass)
                                    if (result.isSuccess) callback(result.getOrNull(), null)
                                    else callback(null, result.exceptionOrNull()?.message ?: "Registration failed")
                                }
                            },
                            onResendVerificationClick = { callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.resendVerificationEmail()
                                    if (result.isSuccess) {
                                        callback(true, result.getOrNull() ?: "Verification email sent successfully. Please check your inbox.")
                                    } else {
                                        callback(false, result.exceptionOrNull()?.message ?: "Failed to send verification email.")
                                    }
                                }
                            },
                            onCheckVerifiedClick = { callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.checkVerificationAndCompleteLogin()
                                    if (result.isSuccess) {
                                        callback(result.getOrNull(), null)
                                    } else {
                                        callback(null, result.exceptionOrNull()?.message ?: "Email not verified yet.")
                                    }
                                }
                            },
                            onForgotPasswordClick = { resetEmail, callback ->
                                coroutineScope.launch {
                                    val result = FirebaseRepository.sendPasswordResetEmail(resetEmail)
                                    if (result.isSuccess) {
                                        callback(true, result.getOrNull() ?: "Password reset link sent.")
                                    } else {
                                        callback(false, result.exceptionOrNull()?.message ?: "Failed to send reset email.")
                                    }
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
                                            onImportTransactionsClick = { showImportTxDialog = true },
                                            onManageBudgetClick = { showManageBudgetDialog = true },
                                            onGenerateReportClick = {
                                                generateLocalReportFallback(currentUser!!, summaryData) { currentReport = it }
                                            },
                                            onNavigateToAiInsight = { currentTab = NavigationTab.AI_INSIGHT },
                                            onNavigateToAnalysis = { currentTab = NavigationTab.ANALYSIS },
                                            onNavigateToBudget = {
                                                budgetSection = 0
                                                currentTab = NavigationTab.BUDGET
                                            },
                                            onNavigateToSavings = {
                                                budgetSection = 1
                                                currentTab = NavigationTab.BUDGET
                                            },
                                            onAlertsClick = { currentTab = NavigationTab.ALERTS },
                                            onCurrencyClick = { showCurrencyDialog = true },
                                            selectedMonth = selectedMonth,
                                            onMonthChange = { selectedMonth = it },
                                            onEditTransaction = { tx ->
                                                editTxError = null
                                                editingTransaction = tx
                                            },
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
                                        AnalysisScreen(
                                            summary = summaryData,
                                            selectedMonth = selectedMonth,
                                            onMonthChange = { selectedMonth = it }
                                        )
                                    }

                                    // ── Budget & Savings ─────────────────────────
                                    NavigationTab.BUDGET -> {
                                        BudgetScreen(
                                            budgets = summaryData?.budgets ?: emptyList(),
                                            onAddBudgetClick = { showManageBudgetDialog = true },
                                            onDeleteBudget = { budgetId ->
                                                coroutineScope.launch {
                                                    FirebaseRepository.deleteBudget(budgetId)
                                                    refreshData(currentUser!!)
                                                }
                                            },
                                            savingsRecords = summaryData?.savingsRecords ?: emptyList(),
                                            actualMonthlySavings = summaryData?.actualMonthlySavings ?: 0.0,
                                            totalAccumulatedSavings = summaryData?.totalAccumulatedSavings ?: 0.0,
                                            monthlySavingsGoal = summaryData?.monthlySavingsGoal ?: 0.0,
                                            goalProgressPct = summaryData?.savingsGoalProgressPct ?: 0.0,
                                            selectedSection = budgetSection,
                                            onSectionChange = { budgetSection = it },
                                            onAddSavingsClick = {
                                                editingSavingsRecord = null
                                                showAddEditSavingsDialog = true
                                            },
                                            onEditSavingsClick = { record ->
                                                editingSavingsRecord = record
                                                showAddEditSavingsDialog = true
                                            },
                                            onDeleteSavings = { savingsId ->
                                                coroutineScope.launch {
                                                    val user = currentUser ?: return@launch
                                                    FirebaseRepository.deleteSavingsRecord(user.email, savingsId)
                                                    refreshData(user)
                                                }
                                            },
                                            onSetSavingsGoalClick = { showSavingsGoalDialog = true },
                                            recurringTransactions = summaryData?.recurringTransactions ?: emptyList(),
                                            onAddRecurringClick = {
                                                editingRecurring = null
                                                recurringError = null
                                                showAddEditRecurringDialog = true
                                            },
                                            onEditRecurringClick = { rec ->
                                                editingRecurring = rec
                                                recurringError = null
                                                showAddEditRecurringDialog = true
                                            },
                                            onToggleRecurringActive = { rec ->
                                                coroutineScope.launch {
                                                    val user = currentUser ?: return@launch
                                                    FirebaseRepository.toggleRecurringTransactionActive(rec.id, !rec.isActive)
                                                    refreshData(user)
                                                }
                                            },
                                            onDeleteRecurring = { recId ->
                                                coroutineScope.launch {
                                                    val user = currentUser ?: return@launch
                                                    FirebaseRepository.deleteRecurringTransaction(recId)
                                                    refreshData(user)
                                                }
                                            }
                                        )
                                    }

                                    // ── AI Insight ──────────────────────────────
                                    NavigationTab.AI_INSIGHT -> {
                                        val realAnomalies = remember(summaryData?.recentTransactions) {
                                            FirebaseRepository.detectLocalAnomalies(
                                                summaryData?.recentTransactions ?: emptyList()
                                            )
                                        }
                                        AiInsightScreen(
                                            forecast = summaryData?.forecast,
                                            anomalies = realAnomalies,
                                            insights = summaryData?.proactiveInsights ?: emptyList(),
                                            chatMessages = chatMessages,
                                            isLoadingReply = isAiChatLoading,
                                            chatError = aiChatError,
                                            onSendMessage = { query ->
                                                val priorHistory = chatMessages.takeLast(8).map {
                                                    ChatHistoryTurn(sender = it.sender, text = it.text)
                                                }
                                                chatMessages = chatMessages + ChatMessage("user", query)
                                                isAiChatLoading = true
                                                aiChatError = null
                                                coroutineScope.launch {
                                                    try {
                                                        val res = RetrofitClient.apiService.chatWithAdvisor(
                                                            email = currentUser!!.email,
                                                            userName = currentUser!!.name,
                                                            body = ChatRequest(
                                                                message = query,
                                                                history = priorHistory,
                                                                currencySymbol = CurrencyManager.symbol
                                                            )
                                                        )
                                                        val reply = if (res.isSuccessful) {
                                                            res.body()?.get("ai_response")
                                                        } else {
                                                            aiChatError = "Cloud AI returned HTTP ${res.code()}; showing local data reply."
                                                            null
                                                        }
                                                        chatMessages = chatMessages + ChatMessage(
                                                            "ai",
                                                            reply ?: FirebaseRepository.answerChatOfflineFallback(
                                                                userName = currentUser!!.name,
                                                                query = query,
                                                                summary = summaryData,
                                                                history = chatMessages
                                                            )
                                                        )
                                                    } catch (_: Exception) {
                                                        aiChatError = "Backend unreachable; answered using your synced Firestore data."
                                                        chatMessages = chatMessages + ChatMessage(
                                                            "ai",
                                                            FirebaseRepository.answerChatOfflineFallback(
                                                                userName = currentUser!!.name,
                                                                query = query,
                                                                summary = summaryData,
                                                                history = chatMessages
                                                            )
                                                        )
                                                    } finally {
                                                        isAiChatLoading = false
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
                                                com.moneymind.app.data.firebase.SecureSessionStore.clear(this@MainActivity)
                                                RecurringTransactionWorker.cancelAll(this@MainActivity)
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

                        if (showAddEditRecurringDialog) {
                            AddEditRecurringDialog(
                                existing = editingRecurring,
                                isSaving = isRecurringSaving,
                                errorMessage = recurringError,
                                onDismiss = {
                                    showAddEditRecurringDialog = false
                                    editingRecurring = null
                                    recurringError = null
                                },
                                onConfirm = { rTitle, rAmount, rType, rCategory, rFreq, rStart, rEnd, rActive ->
                                    val user = currentUser ?: return@AddEditRecurringDialog
                                    isRecurringSaving = true
                                    recurringError = null
                                    coroutineScope.launch {
                                        val res = FirebaseRepository.saveOrUpdateRecurringTransaction(
                                            existingId = editingRecurring?.id,
                                            userEmail = user.email,
                                            title = rTitle,
                                            amount = rAmount,
                                            type = rType,
                                            category = rCategory,
                                            frequency = rFreq,
                                            startDate = rStart,
                                            endDate = rEnd,
                                            isActive = rActive
                                        )
                                        isRecurringSaving = false
                                        if (res.isSuccess) {
                                            showAddEditRecurringDialog = false
                                            editingRecurring = null
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Recurring schedule saved.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            refreshData(user)
                                        } else {
                                            recurringError = res.exceptionOrNull()?.message ?: "Failed to save recurring schedule."
                                        }
                                    }
                                }
                            )
                        }

                        if (editingTransaction != null) {
                            val targetTx = editingTransaction!!
                            EditTransactionDialog(
                                transaction = targetTx,
                                isSaving = isEditingTxSaving,
                                errorMessage = editTxError,
                                onDismiss = {
                                    editingTransaction = null
                                    editTxError = null
                                },
                                onConfirm = { newTitle, newAmount, newType, newCategory, newDate ->
                                    val user = currentUser ?: return@EditTransactionDialog
                                    isEditingTxSaving = true
                                    editTxError = null
                                    coroutineScope.launch {
                                        val res = FirebaseRepository.updateTransaction(
                                            userEmail = user.email,
                                            txId = targetTx.id,
                                            title = newTitle,
                                            amount = newAmount,
                                            type = newType,
                                            category = newCategory,
                                            date = newDate
                                        )
                                        isEditingTxSaving = false
                                        if (res.isSuccess) {
                                            editingTransaction = null
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Transaction updated.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            refreshData(user)
                                        } else {
                                            editTxError = res.exceptionOrNull()?.message ?: "Failed to update transaction."
                                        }
                                    }
                                }
                            )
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
                                },
                                onImportClick = { showImportTxDialog = true }
                            )
                        }

                        if (showImportTxDialog) {
                            ImportTransactionsDialog(
                                onDismiss = { showImportTxDialog = false },
                                onConfirmImport = { validRows ->
                                    coroutineScope.launch {
                                        val user = currentUser
                                        if (user == null) {
                                            showImportTxDialog = false
                                            return@launch
                                        }
                                        val batchResult = FirebaseRepository.addTransactionsBatch(
                                            userEmail = user.email,
                                            items = validRows
                                        )
                                        showImportTxDialog = false
                                        if (batchResult.savedCount == 0) {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Failed to import transactions. Check your connection.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        val msg = if (batchResult.failedCount == 0) {
                                            "Imported ${batchResult.savedCount} transactions."
                                        } else {
                                            "Imported ${batchResult.savedCount} transactions (${batchResult.failedCount} failed)."
                                        }
                                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()

                                        val res = FirebaseRepository.getDashboardDataResult(user)
                                        res.onSuccess { updated ->
                                            summaryData = updated
                                            val importedExpenseCategories = validRows
                                                .filter { it.type.equals("expense", ignoreCase = true) }
                                                .groupBy { it.category }
                                            for ((cat, rowsInCat) in importedExpenseCategories) {
                                                val totalInCat = rowsInCat.sumOf { it.amount }
                                                FirebaseRepository.evaluateSpendingAlert(cat, totalInCat, "expense", updated)
                                                    ?.let { (alertTitle, alertBody) ->
                                                        NotificationHelper.showNotification(
                                                            context = this@MainActivity,
                                                            title = alertTitle,
                                                            body = alertBody,
                                                            channelId = NotificationHelper.CHANNEL_SPENDING_ALERTS
                                                        )
                                                    }
                                            }
                                        }.onFailure {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Imported, but refresh failed. Tap again to sync.",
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

                        if (showAddEditSavingsDialog) {
                            AddEditSavingsDialog(
                                existing = editingSavingsRecord,
                                onDismiss = {
                                    showAddEditSavingsDialog = false
                                    editingSavingsRecord = null
                                },
                                onConfirm = { title, amount, date ->
                                    val target = editingSavingsRecord
                                    showAddEditSavingsDialog = false
                                    editingSavingsRecord = null
                                    coroutineScope.launch {
                                        val user = currentUser ?: return@launch
                                        val ok = if (target == null) {
                                            FirebaseRepository.addSavingsRecord(user.email, title, amount, date)
                                        } else {
                                            FirebaseRepository.updateSavingsRecord(user.email, target.id, title, amount, date)
                                        }
                                        if (!ok) {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Failed to save savings record. Check your connection.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        refreshData(user)
                                    }
                                }
                            )
                        }

                        if (showSavingsGoalDialog) {
                            SavingsGoalDialog(
                                currentGoal = summaryData?.monthlySavingsGoal ?: 0.0,
                                onDismiss = { showSavingsGoalDialog = false },
                                onSave = { goal ->
                                    showSavingsGoalDialog = false
                                    coroutineScope.launch {
                                        val user = currentUser ?: return@launch
                                        val ok = FirebaseRepository.saveMonthlySavingsGoal(user.email, goal)
                                        if (!ok) {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Failed to save monthly savings goal.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        refreshData(user)
                                    }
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
                                            com.moneymind.app.data.firebase.SecureSessionStore.clear(this@MainActivity)
                                            RecurringTransactionWorker.cancelAll(this@MainActivity)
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
        val remainingBalance = income - expenses
        val actualMonthlySavings = summary?.actualMonthlySavings ?: 0.0
        val totalAccumulatedSavings = summary?.totalAccumulatedSavings ?: 0.0
        val monthlyGoal = summary?.monthlySavingsGoal ?: 0.0
        val savStatus = summary?.healthScore?.savingsBehaviourStatus ?: "Unavailable"
        val savingsRate = if (savStatus == "Available") (summary?.healthScore?.savingsRatePct ?: 0.0) else 0.0
        val txCount = summary?.recentTransactions?.size ?: 0
        val rep = FinancialReport(
            reportId = "MM-REP-${System.currentTimeMillis() % 100000}",
            generatedAt = SimpleDateFormat("MMMM dd, yyyy hh:mm a", Locale.getDefault()).format(Date()),
            period = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()),
            userName = user.name.ifBlank { "MoneyMind User" },
            executiveSummary = ExecutiveSummary(
                totalIncome = income,
                totalExpenses = expenses,
                netSavings = remainingBalance,
                savingsRatePercent = savingsRate,
                healthScore = if (txCount == 0 && !(summary?.hasSavingsRecords ?: false)) 100 else (summary?.healthScore?.score ?: 85),
                healthRating = if (txCount == 0 && !(summary?.hasSavingsRecords ?: false)) "New Account" else (summary?.healthScore?.rating ?: "Good"),
                forecastedMonthEndSpend = summary?.forecast?.predictedTotal ?: expenses,
                actualMonthlySavings = actualMonthlySavings,
                totalAccumulatedSavings = totalAccumulatedSavings,
                monthlySavingsGoal = monthlyGoal,
                savingsBehaviourStatus = savStatus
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
            aiVerdict = if (txCount == 0 && !(summary?.hasSavingsRecords ?: false))
                "Welcome to MoneyMind! Your account is brand new. Record income, expenses, or savings."
            else
                "Remaining balance is ${CurrencyManager.format(remainingBalance)}. ${if (savStatus == "Available") "Actual monthly savings: ${CurrencyManager.format(actualMonthlySavings)} (${String.format(Locale.US, "%.1f%%", savingsRate)})." else "No actual savings recorded this month (Savings Behaviour: Unavailable)."}"
        )
        onDone(rep)
    }
}
