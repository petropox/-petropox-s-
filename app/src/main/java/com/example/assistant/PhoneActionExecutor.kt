package com.example.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.speech.tts.TextToSpeech
import android.util.Log
import com.example.data.PendingEmailDraft
import com.example.data.TehranTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

class PhoneActionExecutor(private val context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun ensureTts(onReady: () -> Unit) {
        if (ttsReady && tts != null) {
            onReady()
            return
        }
        if (tts == null) {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val faLocale = Locale.forLanguageTag("fa-IR")
                    val langResult = tts?.setLanguage(faLocale)
                    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.US)
                    }
                    ttsReady = true
                    pendingSpeech?.let { text ->
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "karpardaz_say")
                        pendingSpeech = null
                    }
                    onReady()
                }
            }
        }
    }

    fun speak(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return "متنی برای خواندن ارسال نشد."
        if (ttsReady && tts != null) {
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "karpardaz_say")
            return "در حال خواندن متن..."
        } else {
            pendingSpeech = clean
            ensureTts { }
            return "موتور صوتی آماده شد و متن خوانده می‌شود."
        }
    }

    fun notifyPhone(value: String): Pair<Boolean, String> {
        val text = value.trim().ifEmpty { "پیام از دستیار کارپرداز" }
        val shown = ReminderNotifier.showNotification(
            context = appContext,
            title = "📱 کارپرداز",
            body = text
        )
        return if (shown) {
            true to "اعلان روی گوشی نمایش داده شد."
        } else {
            false to "مجوز اعلان صادر نشده؛ از بالای صفحه اجازه اعلان را فعال کنید."
        }
    }

    fun openApp(value: String): Pair<Boolean, String> {
        val query = value.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return false to "نام برنامه مشخص نیست."

        val pm = appContext.packageManager
        // Direct package match first
        pm.getLaunchIntentForPackage(value.trim())?.let { directIntent ->
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(directIntent)
            return true to "برنامه باز شد."
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(launcherIntent, 0)
        val matched = apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm).toString().lowercase(Locale.ROOT)
            val pkg = resolveInfo.activityInfo.packageName.lowercase(Locale.ROOT)
            label.contains(query) || pkg.contains(query) || matchesCommonAlias(query, pkg, label)
        }

        return if (matched != null) {
            val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(launch)
                true to "برنامه «${matched.loadLabel(pm)}» باز شد."
            } else {
                false to "اجرای «${matched.loadLabel(pm)}» امکان‌پذیر نبود."
            }
        } else {
            false to "برنامه‌ای با نام «$value» روی گوشی پیدا نشد."
        }
    }

    private fun matchesCommonAlias(query: String, pkg: String, label: String): Boolean {
        val aliases = mapOf(
            "تلگرام" to "telegram",
            "واتساپ" to "whatsapp",
            "اینستاگرام" to "instagram",
            "تقویم" to "calendar",
            "کروم" to "chrome",
            "مرورگر" to "browser",
            "دوربین" to "camera",
            "نقشه" to "maps",
            "مپ" to "maps",
            "جیمیل" to "gm",
            "ایمیل" to "mail",
            "ساعت" to "clock",
            "ماشین حساب" to "calc",
            "تنظیمات" to "settings",
            "یوتیوب" to "youtube"
        )
        val target = aliases.entries.firstOrNull { query.contains(it.key) }?.value ?: return false
        return pkg.contains(target) || label.contains(target)
    }

    fun openEmailComposer(draft: PendingEmailDraft): Boolean {
        return try {
            val uri = Uri.parse("mailto:${Uri.encode(draft.to)}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(draft.to))
                putExtra(Intent.EXTRA_SUBJECT, draft.subject)
                putExtra(Intent.EXTRA_TEXT, draft.body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(Intent.createChooser(intent, "ارسال ایمیل با...").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (e: Exception) {
            Log.e("PhoneActionExecutor", "Failed to open email client", e)
            false
        }
    }

    fun openCalendarInsert(title: String, startIso: String, endIso: String): Boolean {
        return try {
            val startMillis = TehranTime.parseIsoToMillis(startIso) ?: (System.currentTimeMillis() + 3_600_000L)
            val endMillis = TehranTime.parseIsoToMillis(endIso)?.takeIf { it > startMillis }
                ?: (startMillis + 3_600_000L)
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e("PhoneActionExecutor", "Failed to launch calendar insert", e)
            false
        }
    }

    fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(chooser)
    }

    suspend fun triggerMacroDroidWebhook(
        macroUrl: String,
        command: String,
        value: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = macroUrl.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(IllegalStateException("آدرس Webhook تنظیم نشده."))
        if (!trimmed.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("آدرس Webhook باید با https:// شروع شود."))
        }
        val baseUrl = trimmed.toHttpUrlOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("آدرس Webhook نامعتبر است."))
        val finalUrl = baseUrl.newBuilder()
            .addQueryParameter("command", command)
            .addQueryParameter("value", value)
            .build()
        try {
            val request = Request.Builder().url(finalUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success("فرمان به MacroDroid ارسال شد (${response.code}).")
                } else {
                    Result.failure(IllegalStateException("پاسخ Webhook: HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e("PhoneActionExecutor", "MacroDroid webhook call failed", e)
            Result.failure(e)
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
