package com.example.data

import androidx.annotation.Keep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Keep
data class TaskItem(
    val id: String = "",
    val seqId: Long = 1L,
    val title: String = "",
    val dueIso: String = "",
    val done: Boolean = false,
    val reminded: Boolean = false,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class NoteItem(
    val id: String = "",
    val text: String = "",
    val createdAt: Long? = null
)

@Keep
data class CalendarEventItem(
    val id: String = "",
    val title: String = "",
    val startIso: String = "",
    val endIso: String = "",
    val createdAt: Long? = null
)

@Keep
data class ActivityLogItem(
    val id: String = "",
    val message: String = "",
    val dateKey: String = "",
    val timeLabel: String = "",
    val createdAt: Long? = null
)

@Keep
data class ChatMessageItem(
    val id: String = "",
    val role: String = "user",
    val text: String = "",
    val actionSummaries: List<String> = emptyList(),
    val createdAt: Long? = null
)

@Keep
data class PendingEmailDraft(
    val to: String = "",
    val subject: String = "",
    val body: String = "",
    val createdAt: Long? = null
)

@Keep
data class UserPreferences(
    val nextTaskId: Long = 1L,
    val reportHour: Long = 21L,
    val macroUrl: String = "",
    val dailyReportEnabled: Boolean = true,
    val geminiApiKey: String = "",
    val updatedAt: Long? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class AssistantAction(
    val type: String,
    val title: String = "",
    val due: String = "",
    val id: Int = 0,
    val text: String = "",
    val start: String = "",
    val end: String = "",
    val to: String = "",
    val subject: String = "",
    val body: String = "",
    val command: String = "",
    val value: String = ""
)

data class AssistantPlan(
    val reply: String,
    val actions: List<AssistantAction>
)

object TehranTime {
    const val TIME_ZONE_ID = "Asia/Tehran"
    private val timeZone: TimeZone = TimeZone.getTimeZone(TIME_ZONE_ID)

    fun nowIso(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        formatter.timeZone = timeZone
        return formatter.format(Date())
    }

    fun todayKey(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = timeZone
        return formatter.format(Date())
    }

    fun currentTimeLabel(): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.US)
        formatter.timeZone = timeZone
        return formatter.format(Date())
    }

    fun currentDisplayDateTime(): String {
        val formatter = SimpleDateFormat("yyyy/MM/dd — HH:mm", Locale.US)
        formatter.timeZone = timeZone
        return toPersianDigits(formatter.format(Date()))
    }

    fun parseIsoToMillis(iso: String): Long? {
        val trimmed = iso.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mmXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = this@TehranTime.timeZone
                    isLenient = false
                }
                val parsed = sdf.parse(trimmed)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next format
            }
        }
        return null
    }

    fun formatFriendly(iso: String): String {
        val millis = parseIsoToMillis(iso) ?: return iso
        val formatter = SimpleDateFormat("MM/dd  HH:mm", Locale.US)
        formatter.timeZone = timeZone
        return toPersianDigits(formatter.format(Date(millis)))
    }

    fun formatTimestamp(timestamp: Long?): String {
        if (timestamp == null) return "همین الان"
        val formatter = SimpleDateFormat("HH:mm", Locale.US)
        formatter.timeZone = timeZone
        return toPersianDigits(formatter.format(Date(timestamp)))
    }

    fun toPersianDigits(input: String): String {
        val persian = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
        val out = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') out.append(persian[ch - '0']) else out.append(ch)
        }
        return out.toString()
    }
}
