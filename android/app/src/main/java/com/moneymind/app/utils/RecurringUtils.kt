package com.moneymind.app.utils

import com.moneymind.app.data.model.RecurringTransaction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class DueRecurringOccurrence(
    val generatedTxId: String,
    val dueDate: String
)

data class RecurringPlanResult(
    val occurrences: List<DueRecurringOccurrence>,
    val nextDueDate: String,
    val shouldStayActive: Boolean
)

object RecurringUtils {

    private const val MAX_CATCHUP_OCCURRENCES = 60
    private val MY_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")

    fun todayDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = MY_TIMEZONE }.format(Date())

    fun isValidDate(dateStr: String): Boolean {
        val clean = dateStr.trim()
        if (clean.length != 10) return false
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = MY_TIMEZONE
                isLenient = false
            }
            sdf.parse(clean) != null
        } catch (_: Exception) {
            false
        }
    }

    fun deterministicTxId(scheduleId: String, dueDate: String): String =
        "rec_${scheduleId}_${dueDate}"

    fun advanceDueDate(dateStr: String, frequency: String): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = MY_TIMEZONE
            isLenient = false
        }
        val parsed = try {
            sdf.parse(dateStr.trim()) ?: Date()
        } catch (_: Exception) {
            Date()
        }
        val cal = Calendar.getInstance(MY_TIMEZONE, Locale.US)
        cal.time = parsed
        when (frequency.trim().lowercase()) {
            "daily" -> cal.add(Calendar.DAY_OF_MONTH, 1)
            "weekly" -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            "yearly" -> cal.add(Calendar.YEAR, 1)
            else -> {
                val origDay = cal.get(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, 1)
                val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, minOf(origDay, maxDay))
            }
        }
        return sdf.format(cal.time)
    }

    fun computeDueOccurrences(
        schedule: RecurringTransaction,
        today: String = todayDate()
    ): RecurringPlanResult {
        if (!schedule.isActive) {
            return RecurringPlanResult(emptyList(), schedule.nextDueDate, false)
        }
        var cursor = schedule.nextDueDate.ifBlank { schedule.startDate }.trim()
        if (!isValidDate(cursor) || !isValidDate(today)) {
            return RecurringPlanResult(emptyList(), cursor, schedule.isActive)
        }
        val end = schedule.endDate?.trim()?.takeIf { isValidDate(it) }
        val due = mutableListOf<DueRecurringOccurrence>()

        var steps = 0
        while (cursor <= today && steps < MAX_CATCHUP_OCCURRENCES) {
            if (end != null && cursor > end) {
                return RecurringPlanResult(due, cursor, false)
            }
            if (schedule.lastGeneratedDate != cursor) {
                due.add(
                    DueRecurringOccurrence(
                        generatedTxId = deterministicTxId(schedule.id, cursor),
                        dueDate = cursor
                    )
                )
            }
            cursor = advanceDueDate(cursor, schedule.frequency)
            steps++
        }

        val stillActive = end == null || cursor <= end
        return RecurringPlanResult(
            occurrences = due,
            nextDueDate = cursor,
            shouldStayActive = stillActive
        )
    }
}
