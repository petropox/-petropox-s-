package com.example.assistant

import android.util.Log
import com.example.data.AssistantAction
import com.example.data.AssistantPlan
import com.example.data.ChatMessageItem
import com.example.data.NoteItem
import com.example.data.TaskItem
import com.example.data.TehranTime
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiAssistantService {

    private val actionSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = listOf("add_task", "done_task", "add_note", "add_event", "email", "phone"),
                description = "نوع اکشن مجاز"
            ),
            "title" to Schema.string(description = "عنوان کار یا رویداد", nullable = true),
            "due" to Schema.string(description = "زمان سررسید با فرمت ISO8601 و +03:30 یا خالی", nullable = true),
            "id" to Schema.integer(description = "شماره کار برای done_task", nullable = true),
            "text" to Schema.string(description = "متن یادداشت کوتاه", nullable = true),
            "start" to Schema.string(description = "شروع رویداد ISO8601 با +03:30", nullable = true),
            "end" to Schema.string(description = "پایان رویداد ISO8601 با +03:30", nullable = true),
            "to" to Schema.string(description = "آدرس ایمیل گیرنده", nullable = true),
            "subject" to Schema.string(description = "موضوع ایمیل", nullable = true),
            "body" to Schema.string(description = "متن ایمیل", nullable = true),
            "command" to Schema.string(description = "یکی از notify یا say یا open_app", nullable = true),
            "value" to Schema.string(description = "مقدار فرمان گوشی", nullable = true)
        ),
        optionalProperties = listOf(
            "title", "due", "id", "text", "start", "end",
            "to", "subject", "body", "command", "value"
        )
    )

    private val planSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "پاسخ کوتاه، دقیق و فارسی به کاربر"),
            "actions" to Schema.array(
                items = actionSchema,
                description = "لیست اکشن‌های اجرایی"
            )
        )
    )

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun buildSystemPrompt(
        openTasks: List<TaskItem>,
        notes: List<NoteItem>
    ): String {
        val tasksJson = JSONArray().apply {
            openTasks.take(30).forEach { t ->
                put(JSONObject().apply {
                    put("id", t.seqId)
                    put("title", t.title)
                    put("due", t.dueIso)
                })
            }
        }
        val notesJson = JSONArray().apply {
            notes.take(30).forEach { put(it.text) }
        }
        return """
            تو کارپرداز و دستیار شخصی کاربر هستی. فارسی، کوتاه و دقیق جواب بده.
            زمان فعلی: ${TehranTime.nowIso()} (تهران، +03:30).
            کارهای باز: $tasksJson
            یادداشت‌ها: $notesJson
            فقط JSON معتبر برگردان: {"reply":"متن","actions":[...]}
            اکشن‌های مجاز:
            - {"type":"add_task","title":"","due":"ISO8601 با +03:30 یا خالی"}
            - {"type":"done_task","id":0}
            - {"type":"add_note","text":""}
            - {"type":"add_event","title":"","start":"ISO8601 با +03:30","end":"ISO8601 با +03:30"}
            - {"type":"email","to":"","subject":"","body":""}
            - {"type":"phone","command":"notify|say|open_app","value":""}
            قوانین:
            - کاری که اکشن ندارد را انجام‌شده اعلام نکن و صادقانه بگو نمی‌توانی.
            - اگر اطلاعاتی کم است (مثلاً آدرس ایمیل یا زمان دقیق)، کوتاه بپرس.
            - آدرس ایمیل را هرگز حدس نزن.
            - برای ایمیل، فقط پیش‌نویس بساز؛ ارسال بدون تایید کاربر انجام نمی‌شود.
        """.trimIndent()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun askAssistant(
        userText: String,
        recentHistory: List<ChatMessageItem>,
        openTasks: List<TaskItem>,
        notes: List<NoteItem>
    ): AssistantPlan {
        val systemPrompt = buildSystemPrompt(openTasks, notes)
        val historyBlock = recentHistory.takeLast(8).joinToString("\n") { msg ->
            val label = if (msg.role == "assistant") "دستیار" else "کاربر"
            "$label: ${msg.text.take(300)}"
        }
        val composedPrompt = buildString {
            appendLine(systemPrompt)
            appendLine()
            if (historyBlock.isNotBlank()) {
                appendLine("گفتگوهای اخیر:")
                appendLine(historyBlock)
                appendLine()
            }
            append("کاربر: ")
            append(userText.trim())
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(content { text(composedPrompt) }).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("پاسخ خالی از هوش مصنوعی دریافت شد.")
        }

        val obj = JSONObject(jsonText)
        val reply = obj.optString("reply", "").trim()
        val actionsArray = obj.optJSONArray("actions") ?: JSONArray()
        val actions = buildList {
            for (i in 0 until actionsArray.length()) {
                val a = actionsArray.optJSONObject(i) ?: continue
                val type = a.optString("type", "").trim()
                if (type.isEmpty()) continue
                add(
                    AssistantAction(
                        type = type,
                        title = a.optString("title", "").trim(),
                        due = a.optString("due", "").trim(),
                        id = a.optInt("id", 0),
                        text = a.optString("text", "").trim(),
                        start = a.optString("start", "").trim(),
                        end = a.optString("end", "").trim(),
                        to = a.optString("to", "").trim(),
                        subject = a.optString("subject", "").trim(),
                        body = a.optString("body", "").trim(),
                        command = a.optString("command", "").trim(),
                        value = a.optString("value", "").trim()
                    )
                )
            }
        }
        return AssistantPlan(reply = reply, actions = actions)
    }
}
