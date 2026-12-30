package com.moneymind.app.workers

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneymind.app.data.firebase.FirebaseRepository
import com.moneymind.app.data.firebase.FirebaseRestClient
import com.moneymind.app.data.firebase.SecureSessionStore
import java.io.IOException
import java.util.concurrent.TimeUnit

class RecurringTransactionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        var session = FirebaseRestClient.currentSession
        if (session == null) {
            val stored = SecureSessionStore.load(applicationContext) ?: return Result.success()
            session = try {
                val restored = FirebaseRestClient.restoreSessionFromRefreshToken(
                    uid = stored.uid,
                    email = stored.email,
                    refreshToken = stored.refreshToken
                )
                if (restored == null) {
                    // UID mismatch or email no longer verified: clear stored session safely
                    SecureSessionStore.clear(applicationContext)
                    cancelAll(applicationContext)
                    return Result.success()
                }
                // Persist rotated refresh token back into AndroidKeyStore-encrypted storage
                if (restored.refreshToken.isNotBlank() && restored.refreshToken != stored.refreshToken) {
                    SecureSessionStore.save(applicationContext, restored.uid, restored.email, restored.refreshToken)
                }
                restored
            } catch (e: FirebaseRestClient.AuthException) {
                // Revoked/invalid refresh token or disabled user: clear session and stop worker
                SecureSessionStore.clear(applicationContext)
                cancelAll(applicationContext)
                return Result.success()
            } catch (_: IOException) {
                return Result.retry()
            } catch (_: Exception) {
                return Result.retry()
            }
        }
        val activeSession = session ?: return Result.success()
        if (!activeSession.emailVerified || activeSession.email.isBlank()) {
            return Result.success()
        }
        return try {
            FirebaseRepository.processDueRecurringTransactions(activeSession.email)
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "moneymind_recurring_tx_worker"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodic = PeriodicWorkRequestBuilder<RecurringTransactionWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
        }

        fun triggerImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val oneTime = OneTimeWorkRequestBuilder<RecurringTransactionWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueue(oneTime)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
        }
    }
}
