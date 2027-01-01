package com.moneymind.app.data.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.moneymind.app.data.model.*
import com.moneymind.app.utils.CurrencyManager
import com.moneymind.app.utils.EmailValidationUtils
import com.moneymind.app.utils.RecurringUtils
import com.moneymind.app.utils.ValidImportedTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max

class EmailNotVerifiedException(
    val email: String,
    message: String
) : Exception(message)

object FirebaseRepository {
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val recurringMutex = Mutex()

    fun logout() {
        FirebaseRestClient.clearSession()
        try {
            auth.signOut()
        } catch (_: Exception) {}
    }

    suspend fun registerUser(name: String, email: String, pass: String): Result<User> {
        val validation = EmailValidationUtils.validate(email)
        if (!validation.isValid) {
            return Result.failure(Exception(validation.errorMessage ?: "Please enter a valid email address. Check your email domain and try again."))
        }
        val cleanEmail = validation.normalizedEmail
        val cleanName = name.trim().ifBlank { cleanEmail.substringBefore("@") }

        return try {
            // Check live Firestore server (if rules allow pre-auth lookup; otherwise Auth signUp enforces uniqueness)
            val existingDoc = try {
                FirebaseRestClient.getDocument("users", cleanEmail)
            } catch (_: Exception) {
                null
            }
            if (existingDoc != null) {
                return Result.failure(Exception("An account with this email already exists. Please login instead."))
            }

            var uid = "usr_${System.currentTimeMillis()}"
            var createdSession: FirebaseRestClient.AuthSession? = null
            try {
                val session = FirebaseRestClient.signUp(cleanEmail, pass)
                uid = session.uid
                createdSession = session
            } catch (e: FirebaseRestClient.AuthException) {
                if (e.code != "OPERATION_NOT_ALLOWED") {
                    return Result.failure(Exception(e.message ?: "Registration failed"))
                }
                // If Email/Password provider is toggled off in Console, continue with Firestore persistence
            }

            // Save new user profile into Firestore collection 'users' (never store plaintext password)
            val userMap = hashMapOf<String, Any?>(
                "uid" to uid,
                "name" to cleanName,
                "email" to cleanEmail,
                "total_income" to 0.0,
                "total_balance" to 0.0,
                "created_at" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            )
            FirebaseRestClient.setDocument("users", cleanEmail, userMap)

            // Send native Firebase verification email and hold session until verified
            if (createdSession != null) {
                try {
                    FirebaseRestClient.sendEmailVerification(createdSession.idToken)
                } catch (e: Exception) {
                    FirebaseRestClient.moveSessionToPendingVerification(createdSession)
                    return Result.failure(
                        Exception("Account created, but we could not send the verification email: ${e.message ?: "network error"}. Please tap Resend Verification Email.")
                    )
                }
                FirebaseRestClient.moveSessionToPendingVerification(createdSession)
            }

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

            // 2. Enforce email verification for Firebase Auth accounts before loading protected data
            if (authSession != null && !authSession.emailVerified) {
                FirebaseRestClient.moveSessionToPendingVerification(authSession)
                return Result.failure(
                    EmailNotVerifiedException(
                        email = cleanEmail,
                        message = "Your email address has not been verified yet. Please check your inbox and verify your email before logging in."
                    )
                )
            }

            // 3. Look up user document on live Firestore server
            val doc = try {
                FirebaseRestClient.getDocument("users", cleanEmail)
            } catch (_: Exception) {
                null
            }

            if (doc == null) {
                if (authSession != null) {
                    // User exists in Firebase Auth (e.g. created in console); initialize Firestore profile
                    val defaultName = cleanEmail.substringBefore("@")
                    val userMap = hashMapOf<String, Any?>(
                        "uid" to authSession.uid,
                        "name" to defaultName,
                        "email" to cleanEmail,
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
                    Exception(authError?.message ?: "Account not found in Firebase. Please register a new account first before logging in to the dashboard.")
                )
            }

            val fields = FirebaseRestClient.fieldsOf(doc)

            // 4. Validate credentials for legacy Firestore-only accounts
            if (authSession == null) {
                val savedPassword = FirebaseRestClient.getString(fields, "password")
                if (!savedPassword.isNullOrEmpty() && savedPassword != pass) {
                    return Result.failure(Exception("Incorrect password. Please verify your credentials and try again."))
                }
                if (authError?.code == "INVALID_LOGIN_CREDENTIALS" || authError?.code == "INVALID_PASSWORD") {
                    return Result.failure(Exception("Incorrect password. Please verify your credentials and try again."))
                }
                // Legacy Firestore-only account: enroll in Firebase Auth and require email verification
                try {
                    val created = FirebaseRestClient.signUp(cleanEmail, pass)
                    FirebaseRestClient.setDocument(
                        collection = "users",
                        docId = cleanEmail,
                        fields = mapOf("uid" to created.uid),
                        updateMaskFields = listOf("uid")
                    )
                    try {
                        FirebaseRestClient.sendEmailVerification(created.idToken)
                    } catch (_: Exception) {}
                    FirebaseRestClient.moveSessionToPendingVerification(created)
                    return Result.failure(
                        EmailNotVerifiedException(
                            email = cleanEmail,
                            message = "Your email address has not been verified yet. Please check your inbox and verify your email before logging in."
                        )
                    )
                } catch (_: Exception) {
                    return Result.failure(Exception(authError?.message ?: "Authentication failed. Please try again."))
                }
            }

            val name = FirebaseRestClient.getString(fields, "name") ?: cleanEmail.substringBefore("@")
            val uid = authSession.uid
            val income = FirebaseRestClient.getDouble(fields, "total_income") ?: 0.0

            // Safe migration cleanup: remove any legacy plaintext password field from existing Firestore user doc
            if (fields.has("password")) {
                try {
                    val cleanedProfile = hashMapOf<String, Any?>(
                        "uid" to uid,
                        "name" to name,
                        "email" to cleanEmail,
                        "total_income" to income,
                        "total_balance" to (FirebaseRestClient.getDouble(fields, "total_balance") ?: 0.0),
                        "created_at" to (FirebaseRestClient.getString(fields, "created_at")
                            ?: SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                    )
                    FirebaseRestClient.getString(fields, "currency_code")?.let { cleanedProfile["currency_code"] = it }
                    FirebaseRestClient.getString(fields, "profile_picture")?.let { cleanedProfile["profile_picture"] = it }
                    FirebaseRestClient.getDouble(fields, "monthly_savings_goal")?.let { cleanedProfile["monthly_savings_goal"] = it }
                    FirebaseRestClient.setDocument("users", cleanEmail, cleanedProfile)
                } catch (_: Exception) {
                    // Best-effort cleanup; do not block login if migration write fails
                }
            }

            Result.success(User(uid = uid, name = name, email = cleanEmail, totalIncome = income))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<String> {
        val validation = EmailValidationUtils.validate(email)
        if (!validation.isValid) {
            return Result.failure(
                Exception(validation.errorMessage ?: "Please enter a valid email address.")
            )
        }
        val genericMessage =
            "If an account exists for this email address, a password reset link will be sent. Please check your inbox."
        return try {
            FirebaseRestClient.sendPasswordResetEmail(validation.normalizedEmail)
            Result.success(genericMessage)
        } catch (e: FirebaseRestClient.AuthException) {
            if (e.code == "EMAIL_NOT_FOUND") {
                Result.success(genericMessage)
            } else {
                Result.failure(Exception(e.message ?: "Failed to send password reset email."))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Network error while sending reset email. Please try again."))
        }
    }
    suspend fun resendVerificationEmail(): Result<String> {
        return try {
            val updated = FirebaseRestClient.refreshPendingSessionAndCheckVerified()
            if (updated.emailVerified) {
                return Result.success("Your email is already verified! Tap \"I've Verified My Email\" to continue.")
            }
            FirebaseRestClient.sendEmailVerification(updated.idToken)
            Result.success("Verification email sent successfully. Please check your inbox.")
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to send verification email. Please check your network and try again."))
        }
    }

    suspend fun checkVerificationAndCompleteLogin(): Result<User> {
        return try {
            val updated = FirebaseRestClient.refreshPendingSessionAndCheckVerified()
            if (!updated.emailVerified) {
                return Result.failure(
                    Exception("Your email is not verified yet. Please check your inbox and click the verification link.")
                )
            }
            FirebaseRestClient.promotePendingVerificationSession(updated)
            val cleanEmail = updated.email.trim().lowercase()
            val doc = try {
                FirebaseRestClient.getDocument("users", cleanEmail)
            } catch (_: Exception) {
                null
            }
            if (doc == null) {
                val defaultName = cleanEmail.substringBefore("@")
                val userMap = hashMapOf<String, Any?>(
                    "uid" to updated.uid,
                    "name" to defaultName,
                    "email" to cleanEmail,
                    "total_income" to 0.0,
                    "total_balance" to 0.0,
                    "created_at" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                )
                FirebaseRestClient.setDocument("users", cleanEmail, userMap)
                return Result.success(User(uid = updated.uid, name = defaultName, email = cleanEmail, totalIncome = 0.0))
            }
            val fields = FirebaseRestClient.fieldsOf(doc)
            val name = FirebaseRestClient.getString(fields, "name") ?: cleanEmail.substringBefore("@")
            val income = FirebaseRestClient.getDouble(fields, "total_income") ?: 0.0
            Result.success(User(uid = updated.uid, name = name, email = cleanEmail, totalIncome = income))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Unable to check verification status. Please check your connection."))
        }
    }

    suspend fun getDashboardDataResult(user: User): Result<DashboardSummaryResponse> {
        val cleanEmail = user.email.trim().lowercase()
        return try {
            // 0. Process any due recurring schedules first (idempotent deterministic IDs prevent duplicates)
            try {
                processDueRecurringTransactions(cleanEmail)
            } catch (_: Exception) {}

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
                val isRec = FirebaseRestClient.getBoolean(f, "is_recurring") ?: false
                TransactionItem(id, title, amount, type, category, date, isRec)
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

            val currentMonthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
            val monthlySpentByCategory = computeMonthlySpentByCategory(transactions, currentMonthPrefix)

            // Recalculate spent accurately from current-month expense transactions
            budgets = budgets.map { b ->
                val actualSpent = monthlySpentByCategory[b.category.trim().lowercase()] ?: 0.0
                b.copy(spent = actualSpent)
            }

            // 2b. Fetch savings records & monthly savings goal for this user from Firestore
            val savingsDocs = FirebaseRestClient.queryCollection(
                "savings",
                listOf("user_email" to cleanEmail)
            )
            val savingsRecords = savingsDocs.mapNotNull { d ->
                val f = FirebaseRestClient.fieldsOf(d)
                val id = FirebaseRestClient.getString(f, "id") ?: FirebaseRestClient.docId(d)
                val title = FirebaseRestClient.getString(f, "title") ?: "Savings"
                val amount = FirebaseRestClient.getDouble(f, "amount") ?: 0.0
                val date = FirebaseRestClient.getString(f, "date") ?: ""
                val ts = FirebaseRestClient.getDouble(f, "timestamp")?.toLong() ?: 0L
                SavingsRecord(id, title, amount, date, ts)
            }.sortedWith(compareByDescending<SavingsRecord> { it.date }.thenByDescending { it.timestamp })

            val userDoc = FirebaseRestClient.getDocument("users", cleanEmail)
            val userFields = userDoc?.let { FirebaseRestClient.fieldsOf(it) }
            val monthlySavingsGoal = max(0.0, userFields?.let { FirebaseRestClient.getDouble(it, "monthly_savings_goal") } ?: 0.0)

            val monthlySavingsRecords = savingsRecords.filter { it.date.startsWith(currentMonthPrefix) }
            val actualMonthlySavings = monthlySavingsRecords.sumOf { it.amount }
            val totalAccumulatedSavings = savingsRecords.sumOf { it.amount }
            val hasMonthlySavingsRecords = monthlySavingsRecords.isNotEmpty()
            val monthlyIncome = transactions
                .filter { it.type.equals("income", ignoreCase = true) && it.date.startsWith(currentMonthPrefix) }
                .sumOf { it.amount }
            val goalProgressPct = if (monthlySavingsGoal > 0.0) {
                (actualMonthlySavings / monthlySavingsGoal) * 100.0
            } else {
                0.0
            }

            // 3. Compute carried-forward balance (all-time) and current-month cash flow (Income/Expenses)
            val allTimeIncome = transactions
                .filter { it.type.equals("income", ignoreCase = true) }
                .sumOf { it.amount }

            val allTimeExpenses = transactions
                .filter { it.type.equals("expense", ignoreCase = true) }
                .sumOf { it.amount }

            val totalBalance = allTimeIncome - allTimeExpenses
            val totalIncome = monthlyIncome
            val totalExpenses = transactions
                .filter { it.type.equals("expense", ignoreCase = true) && it.date.startsWith(currentMonthPrefix) }
                .sumOf { it.amount }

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

            // 5. Health score calculation using Actual Monthly Savings
            val health = computeFinancialHealth(
                totalIncome = totalIncome,
                totalExpenses = totalExpenses,
                budgets = budgets,
                actualMonthlySavings = actualMonthlySavings,
                monthlyIncome = monthlyIncome,
                hasSavingsRecords = hasMonthlySavingsRecords,
                hasTransactions = transactions.isNotEmpty()
            )
            val localAnomalies = detectLocalAnomalies(transactions)
            val insights = buildExplainableInsights(
                transactions = transactions,
                budgets = budgets,
                actualMonthlySavings = actualMonthlySavings,
                monthlySavingsGoal = monthlySavingsGoal,
                goalProgressPct = goalProgressPct,
                hasMonthlySavingsRecords = hasMonthlySavingsRecords,
                health = health,
                anomalies = localAnomalies
            )

            val recurringList = try {
                getRecurringTransactions(cleanEmail)
            } catch (_: Exception) {
                emptyList()
            }

            Result.success(
                DashboardSummaryResponse(
                    userEmail = cleanEmail,
                    totalBalance = totalBalance,
                    totalIncome = totalIncome,
                    totalExpenses = totalExpenses,
                    forecast = forecast,
                    anomaliesCount = localAnomalies.size,
                    healthScore = health,
                    recentTransactions = transactions,
                    budgets = budgets,
                    proactiveInsights = insights,
                    actualMonthlySavings = actualMonthlySavings,
                    totalAccumulatedSavings = totalAccumulatedSavings,
                    monthlySavingsGoal = monthlySavingsGoal,
                    savingsGoalProgressPct = goalProgressPct,
                    hasSavingsRecords = hasMonthlySavingsRecords,
                    savingsRecords = savingsRecords,
                    recurringTransactions = recurringList
                )
            )
        } catch (e: Exception) {
            Log.e("MoneyMindRepo", "getDashboardData failed for $cleanEmail", e)
            Result.failure(e)
        }
    }

    internal fun detectLocalAnomalies(transactions: List<TransactionItem>): List<AnomalyItem> {
        val expenses = transactions.filter { it.type.equals("expense", ignoreCase = true) && it.amount > 0 }
        if (expenses.size < 4) return emptyList()

        val sortedAmounts = expenses.map { it.amount }.sorted()
        val mid = sortedAmounts.size / 2
        val q1 = sortedAmounts[mid / 2]
        val q3 = sortedAmounts[mid + (mid / 2)]
        val iqr = q3 - q1
        if (iqr <= 0.0) return emptyList()
        val cutoff = q3 + 1.5 * iqr
        val avg = sortedAmounts.average()

        return expenses.filter { it.amount > cutoff && it.amount > avg * 1.5 }
            .map { tx ->
                AnomalyItem(
                    id = tx.id,
                    title = tx.title,
                    amount = tx.amount,
                    category = tx.category,
                    date = tx.date,
                    severity = if (tx.amount > cutoff * 1.5) "HIGH" else "MEDIUM",
                    reason = "Statistical outlier: ${CurrencyManager.format(tx.amount)} exceeds 1.5x IQR threshold (${CurrencyManager.format(cutoff)})."
                )
            }
    }

    internal fun buildExplainableInsights(
        transactions: List<TransactionItem>,
        budgets: List<BudgetItem>,
        actualMonthlySavings: Double,
        monthlySavingsGoal: Double,
        goalProgressPct: Double,
        hasMonthlySavingsRecords: Boolean,
        health: FinancialHealth,
        anomalies: List<AnomalyItem> = emptyList()
    ): List<ProactiveInsight> {
        if (transactions.isEmpty() && !hasMonthlySavingsRecords) return emptyList()

        val curMonth = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        val curTxs = transactions.filter { it.date.startsWith(curMonth) }
        val activeTxs = curTxs.ifEmpty { transactions }

        val activeIncome = activeTxs.filter { it.type.equals("income", ignoreCase = true) }.sumOf { it.amount }
            .let { if (it > 0) it else transactions.filter { t -> t.type.equals("income", ignoreCase = true) }.sumOf { t -> t.amount } }
        val activeExpenses = activeTxs.filter { it.type.equals("expense", ignoreCase = true) }.sumOf { it.amount }
        val remaining = activeIncome - activeExpenses

        val catTotals = activeTxs
            .filter { it.type.equals("expense", ignoreCase = true) && it.amount > 0 }
            .groupBy { it.category.ifBlank { "General" } }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }

        val recs = mutableListOf<ProactiveInsight>()

        // 1. Overspending (High)
        if (activeIncome > 0 && activeExpenses > activeIncome) {
            val deficit = activeExpenses - activeIncome
            val topCat = catTotals.firstOrNull()
            val cutTarget = if (topCat != null) kotlin.math.min(deficit, topCat.value * 0.20) else deficit * 0.50
            recs.add(
                ProactiveInsight(
                    id = "overspending-deficit",
                    type = "ALERT",
                    title = "Expenses Exceed Monthly Income",
                    message = "Spending is ${CurrencyManager.format(deficit)} above income.",
                    icon = "warning",
                    severity = "CRITICAL",
                    priority = "High",
                    detectedBehaviour = "Overspending (expenses exceed income)",
                    supportingData = "Expenses ${CurrencyManager.format(activeExpenses)} vs Income ${CurrencyManager.format(activeIncome)} (deficit ${CurrencyManager.format(deficit)})",
                    explanation = "Your spending is ${CurrencyManager.format(deficit)} higher than your income, leaving no buffer for savings.",
                    suggestedAction = "Trim discretionary spending by ${CurrencyManager.format(cutTarget)}" + (topCat?.let { " starting with ${it.key} (${CurrencyManager.format(it.value)})." } ?: "."),
                    expectedBenefit = "Reduces your monthly deficit and helps restore positive cashflow."
                )
            )
        }

        // 2. Budget Exceeded (High) & Approaching (Medium)
        val exceeded = budgets.filter { it.limit > 0 && it.spent > it.limit }
        for (b in exceeded.take(2)) {
            val overBy = b.spent - b.limit
            val pct = ((b.spent / b.limit) * 100.0).toInt()
            recs.add(
                ProactiveInsight(
                    id = "budget-over-${b.category.lowercase().replace(" ", "-")}",
                    type = "ALERT",
                    title = "Budget Exceeded: ${b.category}",
                    message = "Exceeded ${b.category} budget by ${CurrencyManager.format(overBy)}.",
                    icon = "warning",
                    severity = "CRITICAL",
                    priority = "High",
                    detectedBehaviour = "Budget exceeded in ${b.category}",
                    supportingData = "${CurrencyManager.format(b.spent)} spent vs ${CurrencyManager.format(b.limit)} limit ($pct%)",
                    explanation = "Your ${b.category} spending is ${CurrencyManager.format(overBy)} above your planned cap.",
                    suggestedAction = "Pause non-essential ${b.category} purchases for the rest of the month.",
                    expectedBenefit = "Prevents further budget overrun and protects your remaining balance."
                )
            )
        }

        val approaching = budgets.filter { it.limit > 0 && it.spent <= it.limit && (it.spent / it.limit) >= 0.80 }
        for (b in approaching.take(1)) {
            val left = b.limit - b.spent
            val pct = ((b.spent / b.limit) * 100.0).toInt()
            recs.add(
                ProactiveInsight(
                    id = "budget-warn-${b.category.lowercase().replace(" ", "-")}",
                    type = "WARNING",
                    title = "Approaching Limit: ${b.category}",
                    message = "$pct% of ${b.category} budget used.",
                    icon = "bell",
                    severity = "WARNING",
                    priority = "Medium",
                    detectedBehaviour = "${b.category} budget is nearing its limit",
                    supportingData = "${CurrencyManager.format(b.spent)} / ${CurrencyManager.format(b.limit)} ($pct% used, ${CurrencyManager.format(left)} left)",
                    explanation = "Only ${CurrencyManager.format(left)} remains in your ${b.category} budget.",
                    suggestedAction = "Keep remaining ${b.category} spending under ${CurrencyManager.format(left)} until month-end.",
                    expectedBenefit = "Keeps your Budget Control score high and avoids an over-budget penalty."
                )
            )
        }

        // 3. Savings Goal / Savings Habit (Medium)
        if (monthlySavingsGoal > 0 && actualMonthlySavings < monthlySavingsGoal) {
            val gap = monthlySavingsGoal - actualMonthlySavings
            recs.add(
                ProactiveInsight(
                    id = "savings-goal-gap",
                    type = "SAVINGS",
                    title = "Close Monthly Savings Goal Gap",
                    message = "${String.format(Locale.US, "%.1f%%", goalProgressPct)} of monthly savings goal reached.",
                    icon = "sparkles",
                    severity = "INFO",
                    priority = "Medium",
                    detectedBehaviour = "Actual savings are below your monthly savings goal",
                    supportingData = "${CurrencyManager.format(actualMonthlySavings)} saved of ${CurrencyManager.format(monthlySavingsGoal)} goal (${String.format(Locale.US, "%.1f%%", goalProgressPct)})",
                    explanation = "You still need ${CurrencyManager.format(gap)} to reach your monthly target.",
                    suggestedAction = if (remaining >= gap) {
                        "Transfer ${CurrencyManager.format(gap)} into Savings Management from your remaining balance (${CurrencyManager.format(remaining)})."
                    } else {
                        "Trim non-essential spending to free up ${CurrencyManager.format(gap)} for your goal."
                    },
                    expectedBenefit = "Helps reach 100% of your monthly goal and improves your Savings Behaviour score."
                )
            )
        } else if (!hasMonthlySavingsRecords && activeIncome > 0) {
            recs.add(
                ProactiveInsight(
                    id = "savings-unrecorded",
                    type = "SAVINGS",
                    title = "Record Your Actual Monthly Savings",
                    message = "No actual savings records logged this month.",
                    icon = "sparkles",
                    severity = "INFO",
                    priority = "Medium",
                    detectedBehaviour = "No actual savings contributions recorded this month",
                    supportingData = "Monthly income ${CurrencyManager.format(activeIncome)}, actual savings ${CurrencyManager.format(0.0)} (Savings Behaviour: Unavailable)",
                    explanation = "Remaining balance is not counted as savings. Without recorded savings, Savings Behaviour cannot be scored.",
                    suggestedAction = "Log intentional savings in Budget → Savings (20% target: ${CurrencyManager.format(activeIncome * 0.20)}).",
                    expectedBenefit = "Unlocks your Savings Behaviour score and tracks real savings progress."
                )
            )
        }

        // 4. Real Anomaly (Medium)
        anomalies.firstOrNull()?.let { anom ->
            recs.add(
                ProactiveInsight(
                    id = "anomaly-${anom.id}",
                    type = "ANOMALY",
                    title = "Unusual Transaction: ${anom.title}",
                    message = anom.reason,
                    icon = "activity",
                    severity = "WARNING",
                    priority = "Medium",
                    detectedBehaviour = "Statistical outlier detected in expense history",
                    supportingData = "${CurrencyManager.format(anom.amount)} in ${anom.category} on ${anom.date}",
                    explanation = anom.reason,
                    suggestedAction = "Verify whether this was a one-off expense or adjust your ${anom.category} budget.",
                    expectedBenefit = "Catches unusual spending spikes before month-end."
                )
            )
        }

        // 5. Healthy Financial Behaviour (Low)
        if (activeIncome > 0 && activeExpenses <= activeIncome && exceeded.isEmpty() && hasMonthlySavingsRecords && health.savingsRatePct >= 20.0) {
            recs.add(
                ProactiveInsight(
                    id = "healthy-habit",
                    type = "ACHIEVEMENT",
                    title = "Healthy Spending & Savings Discipline",
                    message = "Saving ${String.format(Locale.US, "%.1f%%", health.savingsRatePct)} while staying within budgets.",
                    icon = "sparkles",
                    severity = "POSITIVE",
                    priority = "Low",
                    detectedBehaviour = "Healthy financial behaviour across expenses, budgets, and savings",
                    supportingData = "Expenses ${CurrencyManager.format(activeExpenses)} within ${CurrencyManager.format(activeIncome)} income; ${String.format(Locale.US, "%.1f%%", health.savingsRatePct)} actual savings rate",
                    explanation = "You are staying within budgets and meeting the 20%+ actual savings benchmark.",
                    suggestedAction = "Maintain your current category limits and continue logging savings consistently.",
                    expectedBenefit = "Keeps your Financial Health Score in the Excellent range."
                )
            )
        }

        val rank = mapOf("High" to 0, "Medium" to 1, "Low" to 2)
        return recs
            .distinctBy { "${it.id}:${it.supportingData}" }
            .sortedBy { rank[it.priority] ?: 2 }
            .take(5)
    }

    internal fun answerChatOfflineFallback(
        userName: String,
        query: String,
        summary: DashboardSummaryResponse?,
        history: List<ChatMessage>
    ): String {
        if (summary == null || (summary.recentTransactions.isEmpty() && !summary.hasSavingsRecords)) {
            return "You don't have any recorded transactions or savings yet. Add or import data first so I can answer using your real figures."
        }
        val q = query.lowercase(Locale.ROOT).trim()
        val txs = summary.recentTransactions
        val expenseTxs = txs.filter { it.type.equals("expense", ignoreCase = true) }
        val catTotals = expenseTxs.groupBy { it.category.ifBlank { "General" } }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.sortedByDescending { it.value }

        val aliasMap = mapOf(
            "food" to "Food & Dining",
            "dining" to "Food & Dining",
            "lunch" to "Food & Dining",
            "dinner" to "Food & Dining",
            "breakfast" to "Food & Dining",
            "meal" to "Food & Dining",
            "coffee" to "Food & Dining",
            "cafe" to "Food & Dining",
            "restaurant" to "Food & Dining",
            "groceries" to "Food & Dining",
            "grocery" to "Food & Dining",
            "transport" to "Transportation",
            "transportation" to "Transportation",
            "petrol" to "Transportation",
            "fuel" to "Transportation",
            "grab" to "Transportation",
            "parking" to "Transportation",
            "toll" to "Transportation",
            "bills" to "Bills & Utilities",
            "bill" to "Bills & Utilities",
            "utilities" to "Bills & Utilities",
            "electricity" to "Bills & Utilities",
            "tnb" to "Bills & Utilities",
            "water" to "Bills & Utilities",
            "internet" to "Bills & Utilities",
            "unifi" to "Bills & Utilities",
            "wifi" to "Bills & Utilities",
            "housing" to "Housing",
            "rent" to "Housing",
            "rental" to "Housing",
            "mortgage" to "Housing",
            "shopping" to "Shopping",
            "clothes" to "Shopping",
            "shopee" to "Shopping",
            "lazada" to "Shopping",
            "entertainment" to "Entertainment",
            "movie" to "Entertainment",
            "netflix" to "Entertainment",
            "game" to "Entertainment",
            "education" to "Education",
            "tuition" to "Education",
            "school" to "Education",
            "college" to "Education",
            "university" to "Education",
            "course" to "Education",
            "healthcare" to "Healthcare",
            "medical" to "Healthcare",
            "doctor" to "Healthcare",
            "clinic" to "Healthcare",
            "hospital" to "Healthcare",
            "pharmacy" to "Healthcare"
        )
        val resolvedCat = catTotals.firstOrNull { q.contains(it.key.lowercase(Locale.ROOT)) }?.key
            ?: summary.budgets.firstOrNull { q.contains(it.category.lowercase(Locale.ROOT)) }?.category
            ?: aliasMap.entries.firstOrNull { Regex("\\b${Regex.escape(it.key)}\\b").containsMatchIn(q) }?.value
            ?: if (listOf("it", "that category", "those expenses", "reduce", "cut it").any { q.contains(it) }) {
                history.reversed().firstNotNullOfOrNull { msg ->
                    catTotals.firstOrNull { msg.text.lowercase(Locale.ROOT).contains(it.key.lowercase(Locale.ROOT)) }?.key
                }
            } else null

        if (listOf("hello", "hi ", "hey", "good morning", "good afternoon", "good evening").any { q.contains(it) } || q in listOf("hi", "hello", "hey")) {
            return "Hi $userName! Ask me about your spending, category budgets, savings goals, or how to improve your finances next month."
        }
        if (listOf("thank you", "thanks", "thank u", "thx", "appreciate").any { q.contains(it) }) {
            return "You're welcome, $userName! Let me know anytime if you want to review your budgets, spending trends, or savings plan."
        }
        if (listOf("what can you do", "how do you work", "who are you").any { q.contains(it) } || q == "help") {
            return "I can analyze your MoneyMind transactions, budgets, and savings to help you build an action plan, spot overspending, compare months, forecast month-end spending, and suggest savings targets."
        }

        if (listOf(
                "improve my savings", "savings behaviour", "savings behavior", "save more", "how can i save",
                "save money", "increase savings", "increase my savings", "build savings", "saving strategy",
                "saving tips", "savings tips", "savings plan", "emergency fund", "how much should i save"
            ).any { q.contains(it) }
        ) {
            val target20 = summary.totalIncome * 0.20
            val intro = if (!summary.hasSavingsRecords) {
                "You haven't recorded any actual savings this month yet (remaining balance of ${CurrencyManager.format(summary.totalBalance)} is separate from savings)."
            } else {
                "You have saved ${CurrencyManager.format(summary.actualMonthlySavings)} this month (${String.format(Locale.US, "%.1f%%", summary.healthScore.savingsRatePct)} of income)."
            }
            val top = catTotals.firstOrNull()
            val cutTip = if (top != null) "Look for a 10% cut (${CurrencyManager.format(top.value * 0.10)}) in ${top.key}. " else ""
            return "(Offline sync) $intro\n\nHow to save more:\n1. ${cutTip}Set aside a realistic transfer in Budget -> Savings right after payday (20% target: ${CurrencyManager.format(target20)})."
        }

        if (listOf(
                "improvement plan", "action plan", "focus on", "how can i improve", "improve my financial health",
                "improve my finances", "improve my budget", "financial plan", "what should i do", "manage my money",
                "recommend", "suggestion", "suggestions", "advice", "tip", "tips", "next month"
            ).any { q.contains(it) }
        ) {
            val situation = if (summary.totalIncome > 0 && summary.totalExpenses <= summary.totalIncome) {
                "So far you earned ${CurrencyManager.format(summary.totalIncome)} and spent ${CurrencyManager.format(summary.totalExpenses)}, leaving ${CurrencyManager.format(summary.totalBalance)} remaining."
            } else {
                "Your expenses (${CurrencyManager.format(summary.totalExpenses)}) are currently putting pressure on your income (${CurrencyManager.format(summary.totalIncome)})."
            }
            val improve = if (summary.proactiveInsights.isEmpty()) {
                "- Keep logging daily expenses and savings to spot trends early."
            } else {
                summary.proactiveInsights.take(2).joinToString("\n") { "- ${it.explanation.ifBlank { it.message }}" }
            }
            val actions = if (summary.proactiveInsights.isEmpty()) {
                "1. Set a realistic monthly budget and savings goal in the Budget tab."
            } else {
                summary.proactiveInsights.take(3).mapIndexed { idx, rec ->
                    "${idx + 1}. ${rec.suggestedAction.ifBlank { rec.message }}"
                }.joinToString("\n")
            }
            return "(Offline sync)\nYour Financial Situation\n$situation\n\nWhat You Should Improve\n$improve\n\nYour Action Plan for Next Month\n$actions\n\nExpected Improvement\nFollowing these steps will strengthen your budget control and savings rate next month."
        }

        if (listOf(
                "biggest problem", "problems with", "problem with", "what is wrong", "what's wrong", "whats wrong",
                "why is my score", "score so low", "low score", "why is my financial health",
                "bad habit", "bad habits", "spending habit", "spending habits", "weakness", "mistake", "doing wrong"
            ).any { q.contains(it) }
        ) {
            return if (summary.proactiveInsights.isEmpty()) {
                "(Offline sync) Your spending and budgets look balanced right now. Keep logging actual savings consistently."
            } else {
                "(Offline sync) Here are the main issues affecting your finances:\n\n" +
                    summary.proactiveInsights.take(3).joinToString("\n") { "- ${it.explanation.ifBlank { it.message }}" } +
                    "\n\nWhere to start:\n1. ${summary.proactiveInsights.first().suggestedAction.ifBlank { summary.proactiveInsights.first().message }}"
            }
        }

        if (resolvedCat != null && listOf("reduce", "cut", "lower", "left", "remaining", "budget", "spend", "spent", "total", "cost", "expense", "how much", "limit", "status", "check").any { q.contains(it) }) {
            val spent = catTotals.firstOrNull { it.key.equals(resolvedCat, ignoreCase = true) }?.value ?: 0.0
            val b = summary.budgets.firstOrNull { it.category.equals(resolvedCat, ignoreCase = true) }
            val budgetInfo = if (b != null) {
                val left = b.limit - b.spent
                if (left >= 0) " You have ${CurrencyManager.format(left)} left in your ${CurrencyManager.format(b.limit)} budget."
                else " You are ${CurrencyManager.format(kotlin.math.abs(left))} over your ${CurrencyManager.format(b.limit)} budget."
            } else ""
            val cut = kotlin.math.max(15.0, spent * 0.15)
            return "(Offline sync) You have spent ${CurrencyManager.format(spent)} on $resolvedCat.$budgetInfo Try setting a smaller cap next month (saving around ${CurrencyManager.format(cut)}) by trimming non-essential $resolvedCat purchases."
        }

        if (listOf(
                "overspend", "overspending", "reduce", "cut down", "cut back", "spend less",
                "spending too much", "spend too much", "control my spending", "control spending", "wasting money", "unnecessary"
            ).any { q.contains(it) }
        ) {
            val top = catTotals.firstOrNull()
            val topLine = if (top != null) "Your largest expense is ${top.key} (${CurrencyManager.format(top.value)}). " else ""
            val step = summary.proactiveInsights.firstOrNull()?.suggestedAction ?: "Focus on trimming your top discretionary category by 10-15%."
            return "(Offline sync) ${topLine}Total expenses are ${CurrencyManager.format(summary.totalExpenses)}.\n\nNext step: $step"
        }

        return when {
            listOf("most", "highest", "top", "largest", "biggest", "breakdown", "where does my money go", "why").any { q.contains(it) } -> {
                val top = catTotals.firstOrNull()
                if (top == null) "(Offline sync) Total expenses are ${CurrencyManager.format(summary.totalExpenses)} with no categorized expenses yet."
                else "(Offline sync) Total expenses are ${CurrencyManager.format(summary.totalExpenses)}. ${top.key} is your highest category at ${CurrencyManager.format(top.value)}."
            }
            listOf("forecast", "predict", "end of month", "month-end", "month end", "projection", "estimate", "per day").any { q.contains(it) } -> {
                val f = summary.forecast
                "(Offline sync) Based on your current spending (${CurrencyManager.format(f.dailyVelocity)}/day), your projected month-end spend is ${CurrencyManager.format(f.predictedTotal)}."
            }
            listOf("save", "saved", "saving", "savings", "goal", "target").any { q.contains(it) } -> {
                val goalText = if (summary.monthlySavingsGoal > 0) {
                    " Monthly goal: ${CurrencyManager.format(summary.monthlySavingsGoal)} (${String.format(Locale.US, "%.1f%%", summary.savingsGoalProgressPct)})."
                } else ""
                "(Offline sync) Actual savings this month: ${CurrencyManager.format(summary.actualMonthlySavings)} (Total saved: ${CurrencyManager.format(summary.totalAccumulatedSavings)}).$goalText Remaining balance (Income - Expenses): ${CurrencyManager.format(summary.totalBalance)}."
            }
            listOf("budget", "budgets", "exceeded", "over budget", "limit", "limits", "cap").any { q.contains(it) } -> {
                if (summary.budgets.isEmpty()) "(Offline sync) No budgets are configured yet."
                else summary.budgets.joinToString("\n") { b ->
                    "- ${b.category}: ${CurrencyManager.format(b.spent)} / ${CurrencyManager.format(b.limit)}"
                }
            }
            listOf("compare", "last month", "previous month", "trend", "month over month", "mom", "increased", "decreased").any { q.contains(it) } -> {
                val curM = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                val cal = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
                val prevM = SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)
                val curExp = expenseTxs.filter { it.date.startsWith(curM) }.sumOf { it.amount }
                val prevExp = expenseTxs.filter { it.date.startsWith(prevM) }.sumOf { it.amount }
                if (prevExp <= 0.0) "(Offline sync) Only current period expenses (${CurrencyManager.format(curExp)}) are recorded; no previous month data to compare."
                else {
                    val diff = curExp - prevExp
                    val dir = if (diff >= 0) "higher" else "lower"
                    "(Offline sync) This month ($curM): ${CurrencyManager.format(curExp)} vs Last month ($prevM): ${CurrencyManager.format(prevExp)} (${CurrencyManager.format(kotlin.math.abs(diff))} $dir)."
                }
            }
            listOf("score", "health", "rating", "how am i doing").any { q.contains(it) } -> {
                val h = summary.healthScore
                "(Offline sync) Your Financial Health Score is ${h.score}/100 (${h.rating}). Savings Behaviour: ${h.savingsBehaviourStatus}, Budget Control: ${h.breakdown.budgetControl}/35, Expense Ratio: ${h.breakdown.expenseRatio}/25."
            }
            else -> {
                "(Offline sync) Income: ${CurrencyManager.format(summary.totalIncome)}, Expenses: ${CurrencyManager.format(summary.totalExpenses)}, Remaining Balance: ${CurrencyManager.format(summary.totalBalance)}, Actual Monthly Savings: ${CurrencyManager.format(summary.actualMonthlySavings)}."
            }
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

    data class BatchImportResult(
        val savedCount: Int,
        val failedCount: Int
    )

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
            val txId = "tx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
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

    internal fun computeFinancialHealth(
        totalIncome: Double,
        totalExpenses: Double,
        budgets: List<BudgetItem>,
        actualMonthlySavings: Double,
        monthlyIncome: Double,
        hasSavingsRecords: Boolean,
        hasTransactions: Boolean = true
    ): FinancialHealth {
        if (!hasTransactions && !hasSavingsRecords) {
            return FinancialHealth(
                score = 100,
                rating = "New Account",
                savingsRatePct = 0.0,
                savingsBehaviourScore = null,
                savingsBehaviourStatus = "Unavailable",
                breakdown = HealthBreakdown(
                    savingsDiscipline = 0,
                    budgetControl = 35,
                    expenseRatio = 25
                )
            )
        }

        val savingsRatePct: Double
        val savingsBehaviourScore: Int?
        val savingsBehaviourStatus: String

        if (hasSavingsRecords && monthlyIncome > 0.0) {
            savingsRatePct = (actualMonthlySavings / monthlyIncome) * 100.0
            savingsBehaviourScore = when {
                savingsRatePct >= 20.0 -> 100
                savingsRatePct >= 15.0 -> 90
                savingsRatePct >= 10.0 -> 75
                savingsRatePct >= 5.0 -> 50
                savingsRatePct >= 1.0 -> 25
                else -> 0
            }
            savingsBehaviourStatus = "Available"
        } else {
            savingsRatePct = 0.0
            savingsBehaviourScore = null
            savingsBehaviourStatus = "Unavailable"
        }

        val totalBudgetLimit = budgets.sumOf { it.limit }
        val budget100 = if (totalBudgetLimit > 0.0) {
            val adherence = max(0.0, 1.0 - max(0.0, (totalExpenses - totalBudgetLimit) / totalBudgetLimit))
            kotlin.math.round(adherence * 100.0).toInt()
        } else {
            70
        }

        val ratio100 = if (totalIncome <= 0.0) {
            if (totalExpenses <= 0.0) 100 else 16
        } else {
            val ratio = totalExpenses / totalIncome
            when {
                ratio <= 0.60 -> 100
                ratio <= 0.80 -> 80
                ratio <= 1.00 -> 48
                else -> 16
            }
        }

        val budgetWeighted = kotlin.math.round((budget100 / 100.0) * 35.0).toInt()
        val ratioWeighted = kotlin.math.round((ratio100 / 100.0) * 25.0).toInt()

        val savingsWeighted: Int
        val totalScore: Int
        if (savingsBehaviourScore != null) {
            savingsWeighted = kotlin.math.round((savingsBehaviourScore / 100.0) * 40.0).toInt()
            totalScore = (savingsWeighted + budgetWeighted + ratioWeighted).coerceIn(0, 100)
        } else {
            savingsWeighted = 0
            totalScore = kotlin.math.round(((budget100 * 0.35) + (ratio100 * 0.25)) / 0.60).toInt().coerceIn(0, 100)
        }

        val rating = when {
            totalScore >= 85 -> "Excellent"
            totalScore >= 70 -> "Good"
            totalScore >= 55 -> "Fair"
            else -> "Needs Attention"
        }

        return FinancialHealth(
            score = totalScore,
            rating = rating,
            savingsRatePct = kotlin.math.round(savingsRatePct * 10.0) / 10.0,
            savingsBehaviourScore = savingsBehaviourScore,
            savingsBehaviourStatus = savingsBehaviourStatus,
            breakdown = HealthBreakdown(
                savingsDiscipline = savingsWeighted,
                budgetControl = budgetWeighted,
                expenseRatio = ratioWeighted
            )
        )
    }

    suspend fun addSavingsRecord(
        userEmail: String,
        title: String,
        amount: Double,
        date: String
    ): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val now = System.currentTimeMillis()
            val savId = "sav_${now}_${UUID.randomUUID().toString().take(6)}"
            val savMap = hashMapOf<String, Any?>(
                "id" to savId,
                "user_email" to cleanEmail,
                "title" to title.trim(),
                "amount" to amount,
                "date" to date,
                "timestamp" to now
            )
            FirebaseRestClient.setDocument("savings", savId, savMap)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun updateSavingsRecord(
        userEmail: String,
        savingsId: String,
        title: String,
        amount: Double,
        date: String
    ): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val existing = FirebaseRestClient.getDocument("savings", savingsId)
            val owner = existing?.let { FirebaseRestClient.getString(FirebaseRestClient.fieldsOf(it), "user_email") }
            if (!owner.isNullOrBlank() && !owner.equals(cleanEmail, ignoreCase = true)) {
                return false
            }
            val now = System.currentTimeMillis()
            val savMap = hashMapOf<String, Any?>(
                "id" to savingsId,
                "user_email" to cleanEmail,
                "title" to title.trim(),
                "amount" to amount,
                "date" to date,
                "timestamp" to now
            )
            FirebaseRestClient.setDocument("savings", savingsId, savMap)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteSavingsRecord(userEmail: String, savingsId: String): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val existing = FirebaseRestClient.getDocument("savings", savingsId)
            val owner = existing?.let { FirebaseRestClient.getString(FirebaseRestClient.fieldsOf(it), "user_email") }
            if (!owner.isNullOrBlank() && !owner.equals(cleanEmail, ignoreCase = true)) {
                return false
            }
            FirebaseRestClient.deleteDocument("savings", savingsId)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun saveMonthlySavingsGoal(userEmail: String, goal: Double): Boolean {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            FirebaseRestClient.setDocument(
                collection = "users",
                docId = cleanEmail,
                fields = mapOf("monthly_savings_goal" to max(0.0, goal)),
                updateMaskFields = listOf("monthly_savings_goal")
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun addTransactionsBatch(
        userEmail: String,
        items: List<ValidImportedTransaction>
    ): BatchImportResult {
        val cleanEmail = userEmail.trim().lowercase()
        var savedCount = 0
        var failedCount = 0
        val addedByCategory = mutableMapOf<String, Double>()

        for (item in items) {
            val ok = try {
                val now = System.currentTimeMillis()
                val txId = "tx_${now}_${UUID.randomUUID().toString().take(6)}"
                val txMap = hashMapOf<String, Any?>(
                    "id" to txId,
                    "user_email" to cleanEmail,
                    "title" to item.title.trim(),
                    "amount" to item.amount,
                    "type" to item.type.trim().lowercase(),
                    "category" to item.category.trim(),
                    "date" to item.date,
                    "timestamp" to now
                )
                FirebaseRestClient.setDocument("transactions", txId, txMap)
                if (item.type.equals("expense", ignoreCase = true)) {
                    addedByCategory[item.category.trim()] =
                        (addedByCategory[item.category.trim()] ?: 0.0) + item.amount
                }
                true
            } catch (_: Exception) {
                false
            }
            if (ok) savedCount++ else failedCount++
        }

        // Update matching budgets once per category
        for ((category, addedAmount) in addedByCategory) {
            try {
                val budgetDocs = FirebaseRestClient.queryCollection(
                    "budgets",
                    listOf("user_email" to cleanEmail, "category" to category)
                )
                for (doc in budgetDocs) {
                    val bId = FirebaseRestClient.docId(doc)
                    val currentSpent = FirebaseRestClient.getDouble(FirebaseRestClient.fieldsOf(doc), "spent") ?: 0.0
                    FirebaseRestClient.setDocument(
                        collection = "budgets",
                        docId = bId,
                        fields = mapOf("spent" to currentSpent + addedAmount),
                        updateMaskFields = listOf("spent")
                    )
                }
            } catch (_: Exception) {
                // Dashboard refresh recalculates spent from transactions as well
            }
        }

        return BatchImportResult(savedCount = savedCount, failedCount = failedCount)
    }

    suspend fun updateTransaction(
        userEmail: String,
        txId: String,
        title: String,
        amount: Double,
        type: String,
        category: String,
        date: String
    ): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val cleanTitle = title.trim()
            val cleanType = type.trim().lowercase()
            val cleanCategory = category.trim()
            val cleanDate = date.trim()

            FirebaseRestClient.setDocument(
                collection = "transactions",
                docId = txId,
                fields = mapOf(
                    "title" to cleanTitle,
                    "amount" to amount,
                    "type" to cleanType,
                    "category" to cleanCategory,
                    "date" to cleanDate
                ),
                updateMaskFields = listOf("title", "amount", "type", "category", "date")
            )

            // Sync all category budgets' spent values for current month
            val currentMonthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
            val txDocs = FirebaseRestClient.queryCollection("transactions", listOf("user_email" to cleanEmail))
            val parsedTxs = txDocs.mapNotNull { d ->
                val f = FirebaseRestClient.fieldsOf(d)
                TransactionItem(
                    id = FirebaseRestClient.getString(f, "id") ?: FirebaseRestClient.docId(d),
                    title = FirebaseRestClient.getString(f, "title") ?: "",
                    amount = FirebaseRestClient.getDouble(f, "amount") ?: 0.0,
                    type = FirebaseRestClient.getString(f, "type") ?: "",
                    category = FirebaseRestClient.getString(f, "category") ?: "",
                    date = FirebaseRestClient.getString(f, "date") ?: ""
                )
            }
            val spentByCategory = computeMonthlySpentByCategory(parsedTxs, currentMonthPrefix)
            val budgetDocs = FirebaseRestClient.queryCollection("budgets", listOf("user_email" to cleanEmail))
            for (bDoc in budgetDocs) {
                val bId = FirebaseRestClient.docId(bDoc)
                val bCat = FirebaseRestClient.getString(FirebaseRestClient.fieldsOf(bDoc), "category") ?: ""
                val updatedSpent = spentByCategory[bCat.lowercase()] ?: 0.0
                FirebaseRestClient.setDocument(
                    collection = "budgets",
                    docId = bId,
                    fields = mapOf("spent" to updatedSpent),
                    updateMaskFields = listOf("spent")
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to update transaction."))
        }
    }

    internal fun computeMonthlySpentByCategory(
        transactions: List<TransactionItem>,
        monthPrefix: String
    ): Map<String, Double> {
        val totals = mutableMapOf<String, Double>()
        for (tx in transactions) {
            if (tx.type.equals("expense", ignoreCase = true) && tx.date.startsWith(monthPrefix)) {
                val key = tx.category.trim().lowercase()
                totals[key] = (totals[key] ?: 0.0) + tx.amount
            }
        }
        return totals
    }

    suspend fun getRecurringTransactions(userEmail: String): List<RecurringTransaction> {
        val cleanEmail = userEmail.trim().lowercase()
        val docs = FirebaseRestClient.queryCollection(
            "recurring_transactions",
            listOf("user_email" to cleanEmail)
        )
        return docs.mapNotNull { d ->
            val f = FirebaseRestClient.fieldsOf(d)
            val id = FirebaseRestClient.getString(f, "id") ?: FirebaseRestClient.docId(d)
            val title = FirebaseRestClient.getString(f, "title") ?: "Recurring"
            val amount = FirebaseRestClient.getDouble(f, "amount") ?: 0.0
            val type = FirebaseRestClient.getString(f, "type") ?: "expense"
            val category = FirebaseRestClient.getString(f, "category") ?: "Bills & Utilities"
            val freq = FirebaseRestClient.getString(f, "frequency") ?: "monthly"
            val start = FirebaseRestClient.getString(f, "start_date") ?: ""
            val next = FirebaseRestClient.getString(f, "next_due_date") ?: start
            val end = FirebaseRestClient.getString(f, "end_date")?.takeIf { it.isNotBlank() }
            val active = FirebaseRestClient.getBoolean(f, "is_active") ?: true
            val lastGen = FirebaseRestClient.getString(f, "last_generated_date")?.takeIf { it.isNotBlank() }
            val count = FirebaseRestClient.getDouble(f, "generated_count")?.toInt() ?: 0
            RecurringTransaction(
                id = id,
                userEmail = cleanEmail,
                title = title,
                amount = amount,
                type = type,
                category = category,
                frequency = freq,
                startDate = start,
                nextDueDate = next,
                endDate = end,
                isActive = active,
                lastGeneratedDate = lastGen,
                generatedCount = count
            )
        }.sortedBy { it.nextDueDate }
    }

    suspend fun saveOrUpdateRecurringTransaction(
        existingId: String?,
        userEmail: String,
        title: String,
        amount: Double,
        type: String,
        category: String,
        frequency: String,
        startDate: String,
        endDate: String?,
        isActive: Boolean
    ): Result<Unit> {
        val cleanEmail = userEmail.trim().lowercase()
        return try {
            val recId = existingId ?: "rtx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val cleanEnd = endDate?.trim()?.takeIf { it.isNotBlank() }
            val map = hashMapOf<String, Any?>(
                "id" to recId,
                "user_email" to cleanEmail,
                "title" to title.trim(),
                "amount" to amount,
                "type" to type.trim().lowercase(),
                "category" to category.trim(),
                "frequency" to frequency.trim().lowercase(),
                "start_date" to startDate.trim(),
                "next_due_date" to startDate.trim(),
                "end_date" to (cleanEnd ?: ""),
                "is_active" to isActive,
                "last_generated_date" to "",
                "generated_count" to 0
            )
            if (existingId != null) {
                FirebaseRestClient.setDocument(
                    collection = "recurring_transactions",
                    docId = recId,
                    fields = mapOf(
                        "title" to title.trim(),
                        "amount" to amount,
                        "type" to type.trim().lowercase(),
                        "category" to category.trim(),
                        "frequency" to frequency.trim().lowercase(),
                        "start_date" to startDate.trim(),
                        "next_due_date" to startDate.trim(),
                        "end_date" to (cleanEnd ?: ""),
                        "is_active" to isActive
                    ),
                    updateMaskFields = listOf(
                        "title", "amount", "type", "category", "frequency",
                        "start_date", "next_due_date", "end_date", "is_active"
                    )
                )
            } else {
                FirebaseRestClient.setDocument("recurring_transactions", recId, map)
            }
            if (isActive) {
                processDueRecurringTransactions(cleanEmail)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to save recurring transaction."))
        }
    }

    suspend fun toggleRecurringTransactionActive(recId: String, isActive: Boolean): Boolean {
        return try {
            FirebaseRestClient.setDocument(
                collection = "recurring_transactions",
                docId = recId,
                fields = mapOf("is_active" to isActive),
                updateMaskFields = listOf("is_active")
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteRecurringTransaction(recId: String): Boolean {
        return try {
            FirebaseRestClient.deleteDocument("recurring_transactions", recId)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun processDueRecurringTransactions(
        userEmail: String,
        today: String = RecurringUtils.todayDate()
    ): Int = recurringMutex.withLock {
        val cleanEmail = userEmail.trim().lowercase()
        val schedules = getRecurringTransactions(cleanEmail)
        var generatedTotal = 0

        for (sched in schedules) {
            val plan = RecurringUtils.computeDueOccurrences(sched, today)
            if (plan.occurrences.isEmpty() && plan.shouldStayActive == sched.isActive && plan.nextDueDate == sched.nextDueDate) {
                continue
            }
            var lastGenDate = sched.lastGeneratedDate
            var count = sched.generatedCount
            for (occ in plan.occurrences) {
                val txMap = hashMapOf<String, Any?>(
                    "id" to occ.generatedTxId,
                    "user_email" to cleanEmail,
                    "title" to sched.title,
                    "amount" to sched.amount,
                    "type" to sched.type,
                    "category" to sched.category,
                    "date" to occ.dueDate,
                    "is_recurring" to true,
                    "recurring_id" to sched.id,
                    "timestamp" to System.currentTimeMillis()
                )
                // Atomic create-if-absent (currentDocument.exists=false) prevents duplicates & overwrites
                val created = FirebaseRestClient.createDocumentIfAbsent("transactions", occ.generatedTxId, txMap)
                if (created) {
                    generatedTotal++
                    count++
                }
                lastGenDate = occ.dueDate
            }

            FirebaseRestClient.setDocument(
                collection = "recurring_transactions",
                docId = sched.id,
                fields = mapOf(
                    "next_due_date" to plan.nextDueDate,
                    "is_active" to plan.shouldStayActive,
                    "last_generated_date" to (lastGenDate ?: ""),
                    "generated_count" to count
                ),
                updateMaskFields = listOf("next_due_date", "is_active", "last_generated_date", "generated_count")
            )
        }
        generatedTotal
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
