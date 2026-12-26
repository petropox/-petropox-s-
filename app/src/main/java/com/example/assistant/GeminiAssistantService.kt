package com.example.assistant

import android.util.Log
import com.example.data.AssistantAction
import com.example.data.AssistantPlan
import com.example.data.ChatMessageItem
import com.example.data.NoteItem
import com.example.data.TaskItem
import com.example.data.TehranTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiAssistant"
private const val API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

class GeminiApiException(
    message: String,
    val httpCode: Int = 0,
    val transient: Boolean = false
) : Exception(message)

class GeminiAssistantService {

    private val primaryClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val fallbackClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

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
            - پاسخ نهایی فقط یک شیء JSON باشد و هیچ متن اضافه‌ای نداشته باشد.
        """.trimIndent()
    }

    private fun buildRequestBody(prompt: String): String = JSONObject().apply {
        put(
            "contents",
            JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }
            )
        )
        put(
            "generationConfig",
            JSONObject().apply {
                put("responseMimeType", "application/json")
                put("maxOutputTokens", 4096)
                put("temperature", 0.2)
            }
        )
    }.toString()

    private fun callModel(
        client: OkHttpClient,
        model: String,
        apiKey: String,
        prompt: String
    ): String {
        val request = Request.Builder()
            .url("$API_BASE/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(buildRequestBody(prompt).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMessage = try {
                    JSONObject(bodyText).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val code = response.code
                val transient = code == 429 || code == 500 || code == 503 || code == 504
                val message = when (code) {
                    400 -> "درخواست به هوش مصنوعی نامعتبر بود. ${apiMessage.take(200)}".trim()
                    401, 403 -> "کلید Gemini API نامعتبر است یا دسترسی ندارد. کلید را در تنظیمات بررسی کنید."
                    429 -> "سهمیه یا محدودیت درخواست Gemini پر شده است. کمی بعد دوباره تلاش کنید."
                    else -> "خطای هوش مصنوعی (HTTP $code). ${apiMessage.take(200)}".trim()
                }
                throw GeminiApiException(message, code, transient)
            }

            val root = try {
                JSONObject(bodyText)
            } catch (e: Exception) {
                throw GeminiApiException("پاسخ نامعتبر از هوش مصنوعی دریافت شد.")
            }

            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                val reasonText = if (blockReason.isNotBlank()) " (دلیل: $blockReason)" else ""
                throw GeminiApiException("پاسخ هوش مصنوعی خالی بود$reasonText")
            }
            val parts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = buildString {
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                        if (partText.isNotEmpty()) append(partText)
                    }
                }
            }
            if (text.isBlank()) {
                throw GeminiApiException("پاسخ خالی از هوش مصنوعی دریافت شد.")
            }
            return text
        }
    }

    suspend fun askAssistant(
        userText: String,
        recentHistory: List<ChatMessageItem>,
        openTasks: List<TaskItem>,
        notes: List<NoteItem>,
        apiKey: String
    ): AssistantPlan {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            throw GeminiApiException("برای شروع، کلید Gemini API را در تنظیمات وارد کنید.")
        }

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

        val rawText = withContext(Dispatchers.IO) {
            try {
                callModel(primaryClient, PRIMARY_MODEL, key, composedPrompt)
            } catch (e: IOException) {
                Log.w(TAG, "Primary model network/timeout failure; falling back", e)
                try {
                    callModel(fallbackClient, FALLBACK_MODEL, key, composedPrompt)
                } catch (fallbackError: IOException) {
                    throw GeminiApiException("اتصال به هوش مصنوعی برقرار نشد. اینترنت گوشی را بررسی کنید.")
                }
            } catch (e: GeminiApiException) {
                if (!e.transient) throw e
                Log.w(TAG, "Primary model transient error; falling back", e)
                try {
                    callModel(fallbackClient, FALLBACK_MODEL, key, composedPrompt)
                } catch (fallbackError: GeminiApiException) {
                    if (!fallbackError.transient) throw fallbackError
                    throw e
                } catch (fallbackError: IOException) {
                    throw e
                }
            }
        }

        return parsePlan(rawText)
    }

    private fun parsePlan(rawText: String): AssistantPlan {
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val jsonCandidate = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned

        val obj = try {
            JSONObject(jsonCandidate)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse model JSON: ${cleaned.take(300)}", e)
            // If the model answered with plain text, use it as the reply.
            if (cleaned.isNotBlank() && !cleaned.startsWith("{")) {
                return AssistantPlan(reply = cleaned.take(1500), actions = emptyList())
            }
            throw GeminiApiException("پاسخ هوش مصنوعی قابل خواندن نبود. دوباره تلاش کنید.")
        }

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
