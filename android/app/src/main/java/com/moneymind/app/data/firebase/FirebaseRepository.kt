package com.moneymind.app.data.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.moneymind.app.data.model.*
import com.moneymind.app.utils.CurrencyManager
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max

object FirebaseRepository {
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    fun logout() {
        FirebaseRestClient.clearSession()
        try {
            auth.signOut()
        } catch (_: Exception) {}
    }

    suspend fun registerUser(name: String, email: String, pass: String): Result<User> {
        val cleanEmail = email.trim().lowercase()
        val cleanName = name.trim().ifBlank { cleanEmail.substringBefore("@") }

        return try {
            // Check live Firestore server (IPv4-first REST, avoids offline cache & IPv6 hangs)
            val existingDoc = FirebaseRestClient.getDocument("users", cleanEmail)
            if (existingDoc != null) {
                return Result.failure(Exception("An account with this email already exists. Please login instead."))
            }

            var uid = "usr_${System.currentTimeMillis()}"
            try {
                val session = FirebaseRestClient.signUp(cleanEmail, pass)
                uid = session.uid
            } catch (e: FirebaseRestClient.AuthException) {
                if (e.code != "OPERATION_NOT_ALLOWED") {
                    return Result.failure(Exception(e.message ?: "Registration failed"))
                }
                // If Email/Password provider is toggled off in Console, continue with Firestore persistence
            }

            // Save new user profile into Firestore collection 'users'
            val userMap = hashMapOf<String, Any?>(
                "uid" to uid,
                "name" to cleanName,
                "email" to cleanEmail,
                "password" to pass,
                "total_income" to 0.0,
                "total_balance" to 0.0,
                "created_at" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            )
            FirebaseRestClient.setDocument("users", cleanEmail, userMap)

            // New user starts completely fresh: NO seeded transactions and NO seeded budgets.
            Result.success(User(uid = uid, name = cleanName, email = cleanEmail, totalIncome = 0.0))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginUser(email: String, pass: String): Result<User> {
        val cleanEmail = email.trim().lowercase()

        return try {
            // 1. Attempt Firebase Auth sign-in first via IPv4-first REST
            var authSession: FirebaseRestClient.AuthSession? = null
            var authError: FirebaseRestClient.AuthException? = null
            try {
                authSession = FirebaseRestClient.signIn(cleanEmail, pass)
            } catch (e: FirebaseRestClient.AuthException) {
                authError = e
            }

            // 2. Look up user document on live Firestore server
            val doc = FirebaseRestClient.getDocument("users", cleanEmail)

            if (doc == null) {
                if (authSession != null) {
                    // User exists in Firebase Auth (e.g. created in console); initialize Firestore profile
                    val defaultName = cleanEmail.substringBefore("@")
                    val userMap = hashMapOf<String, Any?>(
                        "uid" to authSession.uid,
                        "name" to defaultName,
                        "email" to cleanEmail,
                        "password" to pass,
                        "total_income" to 0.0,
                        "total_balance" to 0.0,
                        "created_at" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                    )
                    FirebaseRestClient.setDocument("users", cleanEmail, userMap)
                    return Result.success(
                        User(uid = authSession.uid, name = defaultName, email = cleanEmail, totalIncome = 0.0)
                    )
                }
                return Result.failure(
                    Exception("Account not found in Firebase. Please register a new account first before logging in to the dashboard.")
                )
            }

            val fields = FirebaseRestClient.fieldsOf(doc)

            // 3. Validate credentials (Firebase Auth is authoritative when signed in; otherwise check Firestore password)
            if (authSession == null) {
                val savedPassword = FirebaseRestClient.getString(fields, "password")
                if (!savedPassword.isNullOrEmpty() && savedPassword != pass) {
                    return Result.failure(Exception("Incorrect password. Please verify your credentials and try again."))
                }
                if (authError?.code == "INVALID_LOGIN_CREDENTIALS" || authError?.code == "INVALID_PASSWORD") {
                    return Result.failure(Exception("Incorrect password. Please verify your credentials and try again."))
                }
                // Legacy Firestore-only account created before Email/Password Auth was enabled:
                // enroll in Firebase Auth now so changePassword/deleteAccount work seamlessly.
                try {
                    val created = FirebaseRestClient.signUp(cleanEmail, pass)
                    authSession = created
                    FirebaseRestClient.setDocument(
                        collection = "users",
                        docId = cleanEmail,
                        fields = mapOf("uid" to created.uid),
                        updateMaskFields = listOf("uid")
                    )
                } catch (_: Exception) {
                    // Keep Firestore login working if Auth enrollment fails
                }
            }

            val name = FirebaseRestClient.getString(fields, "name") ?: cleanEmail.substringBefore("@")
            val uid = authSession?.uid ?: FirebaseRestClient.getString(fields, "uid") ?: "usr_${cleanEmail.hashCode()}"
            val income = FirebaseRestClient.getDouble(fields, "total_income") ?: 0.0
            Result.success(User(uid = uid, name = name, email = cleanEmail, totalIncome = income))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDashboardDataResult(user: User): Result<DashboardSummaryResponse> {
        val cleanEmail = user.email.trim().lowercase()
        return try {
            // 1. Fetch transactions for this user from Firestore
            val txDocs = FirebaseRestClient.queryCollection(
                "transactions",
                listOf("user_email" to cleanEmail)
            )

            val transactions = txDocs.mapNotNull { d ->
                val f = FirebaseRestClient.fieldsOf(d)
                val id = FirebaseRestClient.getString(f, "id") ?: FirebaseRestClient.docId(d)
                val title = FirebaseRestClient.getString(f, "title") ?: "Transaction"
                val amount = FirebaseRestClient.getDouble(f, "amount") ?: 0.0
                val type = FirebaseRestClient.getString(f, "type") ?: "expense"
                val category = FirebaseRestClient.getString(f, "category") ?: "General"
                val date = FirebaseRestClient.getString(f, "date") ?: ""
                TransactionItem(id, title, amount, type, category, date)
            }.sortedByDescending { it.date }

            // 2. Fetch budgets for this user from Firestore
            val budgetDocs = FirebaseRestClient.queryCollection(
                "budgets",
                listOf("user_email" to cleanEmail)
            )

            var budgets = budgetDocs.mapNotNull { d ->
                val f = FirebaseRestClient.fieldsOf(d)
                val id = FirebaseRestClient.getString(f, "id") ?: FirebaseRestClient.docId(d)
                val cat = FirebaseRestClient.getString(f, "category") ?: ""
                val limit = FirebaseRestClient.getDouble(f, "limit") ?: 500.0
                val spent = FirebaseRestClient.getDouble(f, "spent") ?: 0.0
                val color = FirebaseRestClient.getString(f, "color") ?: "#4D96FF"
                BudgetItem(id, cat, limit, spent, color)
            }

            // Recalculate spent accurately from actual expense transactions
            budgets = budgets.map { b ->
                val actualSpent = transactions
                    .filter { it.type.equals("expense", ignoreCase = true) && it.category.equals(b.category, ignoreCase = true) }
                    .sumOf { it.amount }
                b.copy(spent = actualSpent)
            }

            // 3. Compute real-time totals (Starts at 0.0 for new user)
            val totalIncome = transactions
                .filter { it.type.equals("income", ignoreCase = true) }
                .sumOf { it.amount }

            val totalExpenses = transactions
                .filter { it.type.equals("expense", ignoreCase = true) }
                .sumOf { it.amount }

            val totalBalance = totalIncome - totalExpenses

            // 4. Calculate smart AI Forecast & Velocity
            val cal = Calendar.getInstance()
            val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
            val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
            val daysRemaining = max(1, maxDays - dayOfMonth)
            val dailyVelocity = if (dayOfMonth > 0 && totalExpenses > 0) totalExpenses / dayOfMonth else 0.0
            val predictedTotal = totalExpenses + (dailyVelocity * daysRemaining)

            val forecast = SpendingForecast(
                predictedTotal = (predictedTotal * 100).toLong() / 100.0,
                currentSpent = totalExpenses,
                dailyVelocity = (dailyVelocity * 100).toLong() / 100.0,
                daysRemaining = daysRemaining,
                confidenceScore = if (transactions.isEmpty()) 0.0 else 0.91,
                trend = if (transactions.isEmpty()) "new" else (if (totalIncome > 0 && predictedTotal > totalIncome * 0.8) "caution" else "healthy")
            )

            // 5. Health score calculation
            val savingsRate = if (totalIncome > 0) ((totalIncome - totalExpenses) / totalIncome) * 100 else 0.0
            val healthScoreVal = if (transactions.isEmpty()) 100 else when {
                savingsRate >= 40.0 -> 92
                savingsRate >= 25.0 -> 84
                savingsRate >= 10.0 -> 72
                else -> 58
            }
            val healthRatingStr = if (transactions.isEmpty()) "New Account" else when {
                healthScoreVal >= 85 -> "Excellent"
                healthScoreVal >= 70 -> "Good"
                else -> "Needs Attention"
            }

            // 6. Proactive AI insights for new user
            val insights = mutableListOf<ProactiveInsight>()
            if (transactions.isEmpty()) {
                insights.add(
                    ProactiveInsight(
                        id = "ins_welcome",
                        type = "TIP",
                        title = "Welcome to MoneyMind!",
                        message = "Your account is fresh and ready. Tap '+ Add' under Recent Transactions or Manage Transactions to record your first income or expense.",
                        icon = "sparkles",
                        severity = "INFO"
                    )
                )
            } else {
                if (savingsRate > 30) {
                    insights.add(
                        ProactiveInsight(
                            id = "ins_1",
                            type = "ACHIEVEMENT",
                            title = "Strong Savings Rate (${savingsRate.toInt()}%)",
                            message = "Your savings trajectory is well ahead of the 20% standard recommended rule.",
                            icon = "sparkles",
                            severity = "INFO"
                        )
                    )
                }
                val highBudget = budgets.find { it.limit > 0 && it.spent > it.limit * 0.85 }
                if (highBudget != null) {
                    insights.add(
                        ProactiveInsight(
                            id = "ins_2",
                            type = "WARNING",
                            title = "${highBudget.category} Alert",
                            message = "You have used ${(highBudget.spent / highBudget.limit * 100).toInt()}% of your ${highBudget.category} budget.",
                            icon = "alert",
                            severity = "WARNING"
                        )
                    )
                }
            }

            Result.success(
                DashboardSummaryResponse(
                    userEmail = cleanEmail,
                    totalBalance = totalBalance,
                    totalIncome = totalIncome,
                    totalExpenses = totalExpenses,
                    forecast = forecast,
                    anomaliesCount = if (transactions.isEmpty()) 0 else (if (budgets.any { it.limit > 0 && it.spent > it.limit }) 1 else 0),
                    healthScore = FinancialHealth(score = healthScoreVal, rating = healthRatingStr, savingsRatePct = savingsRate),
                    recentTransactions = transactions,
                    budgets = budgets,
                    proactiveInsights = insights
                )
            )
        } catch (e: Exception) {
            Log.e("MoneyMindRepo", "getDashboardData failed for $cleanEmail", e)
            Result.failure(e)
        }
    }

    suspend fun getDashboardData(user: User, fallback: DashboardSummaryResponse? = null): DashboardSummaryResponse {
        val cleanEmail = user.email.trim().lowercase()
        val res = getDashboardDataResult(user)
        return res.getOrNull() ?: fallback ?: DashboardSummaryResponse(
            userEmail = cleanEmail,
            totalBalance = 0.0,
            totalIncome = 0.0,
            totalExpenses = 0.0,
            forecast = SpendingForecast(0.0, 0.0, 0.0, 15, 0.0),
            anomaliesCount = 0,
            healthScore = FinancialHealth(100, "New Account"),
            recentTransactions = emptyList(),
            budgets = emptyList(),
            proactiveInsights = listOf(
                ProactiveInsight(
                    id = "ins_welcome",
                    type = "TIP",
                    title = "Welcome to MoneyMind!",
                    message = "Your account is fresh and ready. Tap '+ Add' to record your first income or expense.",
                    icon = "sparkles",
                    severity = "INFO"
                )
            )
        )
    }

    suspend fun addTransaction(
        userEmail: String,
        title: String,
        amount: Double,
        type: String,
        category: String,
        date: String
    ): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val txId = "tx_${System.currentTimeMillis()}"
            val txMap = hashMapOf<String, Any?>(
                "id" to txId,
                "user_email" to cleanEmail,
                "title" to title.trim(),
                "amount" to amount,
                "type" to type.trim().lowercase(),
                "category" to category.trim(),
                "date" to date,
                "timestamp" to System.currentTimeMillis()
            )
            FirebaseRestClient.setDocument("transactions", txId, txMap)

            // Update matching budget if expense
            if (type.equals("expense", ignoreCase = true)) {
                val budgetDocs = FirebaseRestClient.queryCollection(
                    "budgets",
                    listOf("user_email" to cleanEmail, "category" to category.trim())
                )
                for (doc in budgetDocs) {
                    val bId = FirebaseRestClient.docId(doc)
                    val currentSpent = FirebaseRestClient.getDouble(FirebaseRestClient.fieldsOf(doc), "spent") ?: 0.0
                    FirebaseRestClient.setDocument(
                        collection = "budgets",
                        docId = bId,
                        fields = mapOf("spent" to currentSpent + amount),
                        updateMaskFields = listOf("spent")
                    )
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteTransaction(userEmail: String, txId: String): Boolean {
        return try {
            val doc = FirebaseRestClient.getDocument("transactions", txId)
            if (doc != null) {
                val f = FirebaseRestClient.fieldsOf(doc)
                val type = FirebaseRestClient.getString(f, "type") ?: ""
                val category = FirebaseRestClient.getString(f, "category") ?: ""
                val amount = FirebaseRestClient.getDouble(f, "amount") ?: 0.0

                // Revert budget spent
                if (type.equals("expense", ignoreCase = true)) {
                    val budgetDocs = FirebaseRestClient.queryCollection(
                        "budgets",
                        listOf("user_email" to userEmail.trim().lowercase(), "category" to category)
                    )
                    for (bDoc in budgetDocs) {
                        val bId = FirebaseRestClient.docId(bDoc)
                        val currentSpent = FirebaseRestClient.getDouble(FirebaseRestClient.fieldsOf(bDoc), "spent") ?: 0.0
                        FirebaseRestClient.setDocument(
                            collection = "budgets",
                            docId = bId,
                            fields = mapOf("spent" to max(0.0, currentSpent - amount)),
                            updateMaskFields = listOf("spent")
                        )
                    }
                }
                FirebaseRestClient.deleteDocument("transactions", txId)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun saveOrUpdateBudget(userEmail: String, category: String, limit: Double): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        val cleanCategory = category.trim()
        return try {
            val budgetDocs = FirebaseRestClient.queryCollection(
                "budgets",
                listOf("user_email" to cleanEmail, "category" to cleanCategory)
            )

            if (budgetDocs.isNotEmpty()) {
                for (doc in budgetDocs) {
                    val bId = FirebaseRestClient.docId(doc)
                    FirebaseRestClient.setDocument(
                        collection = "budgets",
                        docId = bId,
                        fields = mapOf("limit" to limit),
                        updateMaskFields = listOf("limit")
                    )
                }
            } else {
                val bId = "b_${cleanEmail}_${System.currentTimeMillis()}"
                val bMap = hashMapOf<String, Any?>(
                    "id" to bId,
                    "user_email" to cleanEmail,
                    "category" to cleanCategory,
                    "limit" to limit,
                    "spent" to 0.0,
                    "color" to "#4D96FF"
                )
                FirebaseRestClient.setDocument("budgets", bId, bMap)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteBudget(budgetId: String): Boolean {
        if (budgetId.isBlank()) return false
        return try {
            FirebaseRestClient.deleteDocument("budgets", budgetId)
            true
        } catch (_: Exception) {
            false
        }
    }

    // ── Account Management ────────────────────────────────────────────────────

    /** Save base64 profile picture string to Firestore user document */
    suspend fun saveProfilePicture(userEmail: String, base64: String): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            FirebaseRestClient.setDocument(
                collection = "users",
                docId = cleanEmail,
                fields = mapOf("profile_picture" to base64),
                updateMaskFields = listOf("profile_picture")
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Load base64 profile picture from Firestore */
    suspend fun getProfilePicture(userEmail: String): String? {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val doc = FirebaseRestClient.getDocument("users", cleanEmail) ?: return null
            FirebaseRestClient.getString(FirebaseRestClient.fieldsOf(doc), "profile_picture")
        } catch (_: Exception) {
            null
        }
    }

    /** Update the user's display name in Firestore */
    suspend fun updateUserName(userEmail: String, newName: String): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            FirebaseRestClient.setDocument(
                collection = "users",
                docId = cleanEmail,
                fields = mapOf("name" to newName.trim()),
                updateMaskFields = listOf("name")
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Load preferred currency code from Firestore */
    suspend fun getUserCurrency(userEmail: String): String? {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val doc = FirebaseRestClient.getDocument("users", cleanEmail) ?: return null
            FirebaseRestClient.getString(FirebaseRestClient.fieldsOf(doc), "currency_code")
        } catch (_: Exception) {
            null
        }
    }

    /** Save preferred currency code to Firestore */
    suspend fun updateUserCurrency(userEmail: String, currencyCode: String): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            FirebaseRestClient.setDocument(
                collection = "users",
                docId = cleanEmail,
                fields = mapOf("currency_code" to currencyCode.trim().uppercase()),
                updateMaskFields = listOf("currency_code")
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Re-authenticate then update password via Firebase Auth, keeping Firestore in sync.
     */
    suspend fun changePassword(
        userEmail: String,
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val session = FirebaseRestClient.signIn(cleanEmail, currentPassword)
            FirebaseRestClient.updatePassword(session.idToken, newPassword)
            try {
                FirebaseRestClient.setDocument(
                    collection = "users",
                    docId = cleanEmail,
                    fields = mapOf("password" to newPassword),
                    updateMaskFields = listOf("password")
                )
            } catch (_: Exception) {}
            Result.success(Unit)
        } catch (e: FirebaseRestClient.AuthException) {
            val msg = if (e.code == "INVALID_LOGIN_CREDENTIALS" || e.code == "INVALID_PASSWORD") {
                "Current password is incorrect."
            } else {
                e.message ?: "Failed to change password."
            }
            Result.failure(Exception(msg))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to change password."))
        }
    }

    /**
     * Delete account: re-authenticate, delete all Firestore data, then delete Firebase Auth user.
     */
    suspend fun deleteAccount(
        userEmail: String,
        password: String
    ): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val session = FirebaseRestClient.signIn(cleanEmail, password)

            val txDocs = FirebaseRestClient.queryCollection("transactions", listOf("user_email" to cleanEmail))
            for (doc in txDocs) {
                FirebaseRestClient.deleteDocument("transactions", FirebaseRestClient.docId(doc))
            }

            val budgetDocs = FirebaseRestClient.queryCollection("budgets", listOf("user_email" to cleanEmail))
            for (doc in budgetDocs) {
                FirebaseRestClient.deleteDocument("budgets", FirebaseRestClient.docId(doc))
            }

            FirebaseRestClient.deleteDocument("users", cleanEmail)
            FirebaseRestClient.deleteAuthUser(session.idToken)

            Result.success(Unit)
        } catch (e: FirebaseRestClient.AuthException) {
            val msg = if (e.code == "INVALID_LOGIN_CREDENTIALS" || e.code == "INVALID_PASSWORD") {
                "Incorrect password. Account not deleted."
            } else {
                e.message ?: "Failed to delete account."
            }
            Result.failure(Exception(msg))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to delete account."))
        }
    }

    // ── FCM Token Sync & Spending Alert Evaluation ────────────────────────────

    /** Persist the device's FCM registration token to the user's Firestore profile. */
    suspend fun syncFcmToken(userEmail: String, token: String): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        if (cleanEmail.isBlank() || token.isBlank()) return false
        return try {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            FirebaseRestClient.setDocument(
                collection = "users",
                docId = cleanEmail,
                fields = mapOf(
                    "fcm_token" to token,
                    "fcm_updated_at" to timestamp
                ),
                updateMaskFields = listOf("fcm_token", "fcm_updated_at")
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Evaluate updated dashboard totals after an expense and return a (title, body)
     * spending alert if a budget threshold or spending limit is triggered.
     */
    fun evaluateSpendingAlert(
        category: String,
        amount: Double,
        type: String,
        summary: DashboardSummaryResponse
    ): Pair<String, String>? {
        if (!type.equals("expense", ignoreCase = true)) return null

        val matchingBudget = summary.budgets.find {
            it.category.equals(category.trim(), ignoreCase = true)
        }
        if (matchingBudget != null && matchingBudget.limit > 0) {
            val pct = (matchingBudget.spent / matchingBudget.limit) * 100.0
            if (matchingBudget.spent > matchingBudget.limit) {
                return "Budget Exceeded: ${matchingBudget.category}" to
                    "You have spent ${CurrencyManager.format(matchingBudget.spent)} of your ${CurrencyManager.format(matchingBudget.limit)} ${matchingBudget.category} budget (${pct.toInt()}%)."
            }
            if (pct >= 80.0) {
                return "Budget Warning: ${matchingBudget.category}" to
                    "You have used ${pct.toInt()}% (${CurrencyManager.format(matchingBudget.spent)} / ${CurrencyManager.format(matchingBudget.limit)}) of your ${matchingBudget.category} budget."
            }
        }

        if (summary.totalIncome > 0 && summary.totalExpenses > summary.totalIncome) {
            return "Spending Alert: Expenses Exceed Income" to
                "Total expenses (${CurrencyManager.format(summary.totalExpenses)}) now exceed your income (${CurrencyManager.format(summary.totalIncome)})."
        }

        if (amount >= 500.0) {
            return "Large Expense Recorded" to
                "A ${CurrencyManager.format(amount)} expense in $category was added to your account."
        }

        return null
    }
}
