package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * On-device storage for Karpardaz. All data stays in private SharedPreferences
 * on this phone; nothing is sent anywhere except the text of assistant requests
 * to the Gemini API.
 */
class KarpardazRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mutex = Mutex()

    private val tasksFlow = MutableStateFlow(loadTasks())
    private val notesFlow = MutableStateFlow(loadNotes())
    private val eventsFlow = MutableStateFlow(loadEvents())
    private val logsFlow = MutableStateFlow(loadLogs())
    private val messagesFlow = MutableStateFlow(loadMessages())
    private val pendingEmailFlow = MutableStateFlow(loadPendingEmail())
    private val preferencesFlow = MutableStateFlow(loadPreferences())

    fun observeTasks(): Flow<List<TaskItem>> = tasksFlow
    fun observeNotes(): Flow<List<NoteItem>> = notesFlow
    fun observeEvents(): Flow<List<CalendarEventItem>> = eventsFlow
    fun observeLogs(): Flow<List<ActivityLogItem>> = logsFlow
    fun observeMessages(): Flow<List<ChatMessageItem>> = messagesFlow
    fun observePendingEmail(): Flow<PendingEmailDraft?> = pendingEmailFlow
    fun observePreferences(): StateFlow<UserPreferences> = preferencesFlow

    private fun newId(): String = UUID.randomUUID().toString()

    // ---------- Serialization helpers ----------

    private fun loadArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun persistArray(key: String, array: JSONArray) {
        prefs.edit().putString(key, array.toString()).apply()
    }

    private fun loadTasks(): List<TaskItem> = loadArray(KEY_TASKS).let { arr ->
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    TaskItem(
                        id = o.optString("id"),
                        seqId = o.optLong("seqId", 1L),
                        title = o.optString("title"),
                        dueIso = o.optString("dueIso"),
                        done = o.optBoolean("done", false),
                        reminded = o.optBoolean("reminded", false),
                        createdAt = o.optLongOrNull("createdAt"),
                        updatedAt = o.optLongOrNull("updatedAt")
                    )
                )
            }
        }.sortedByDescending { it.seqId }
    }

    private fun taskToJson(task: TaskItem): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("seqId", task.seqId)
        put("title", task.title)
        put("dueIso", task.dueIso)
        put("done", task.done)
        put("reminded", task.reminded)
        put("createdAt", task.createdAt ?: System.currentTimeMillis())
        put("updatedAt", task.updatedAt ?: System.currentTimeMillis())
    }

    private fun persistTasks(tasks: List<TaskItem>) {
        tasksFlow.value = tasks.sortedByDescending { it.seqId }
        persistArray(KEY_TASKS, JSONArray().apply { tasksFlow.value.forEach { put(taskToJson(it)) } })
    }

    private fun loadNotes(): List<NoteItem> = loadArray(KEY_NOTES).let { arr ->
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    NoteItem(
                        id = o.optString("id"),
                        text = o.optString("text"),
                        createdAt = o.optLongOrNull("createdAt")
                    )
                )
            }
        }.sortedByDescending { it.createdAt ?: 0L }
    }

    private fun noteToJson(note: NoteItem): JSONObject = JSONObject().apply {
        put("id", note.id)
        put("text", note.text)
        put("createdAt", note.createdAt ?: System.currentTimeMillis())
    }

    private fun loadEvents(): List<CalendarEventItem> = loadArray(KEY_EVENTS).let { arr ->
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    CalendarEventItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        startIso = o.optString("startIso"),
                        endIso = o.optString("endIso"),
                        createdAt = o.optLongOrNull("createdAt")
                    )
                )
            }
        }.sortedByDescending { it.createdAt ?: 0L }
    }

    private fun eventToJson(event: CalendarEventItem): JSONObject = JSONObject().apply {
        put("id", event.id)
        put("title", event.title)
        put("startIso", event.startIso)
        put("endIso", event.endIso)
        put("createdAt", event.createdAt ?: System.currentTimeMillis())
    }

    private fun loadLogs(): List<ActivityLogItem> = loadArray(KEY_LOGS).let { arr ->
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ActivityLogItem(
                        id = o.optString("id"),
                        message = o.optString("message"),
                        dateKey = o.optString("dateKey"),
                        timeLabel = o.optString("timeLabel"),
                        createdAt = o.optLongOrNull("createdAt")
                    )
                )
            }
        }.sortedByDescending { it.createdAt ?: 0L }.take(MAX_LOGS)
    }

    private fun logToJson(log: ActivityLogItem): JSONObject = JSONObject().apply {
        put("id", log.id)
        put("message", log.message)
        put("dateKey", log.dateKey)
        put("timeLabel", log.timeLabel)
        put("createdAt", log.createdAt ?: System.currentTimeMillis())
    }

    private fun loadMessages(): List<ChatMessageItem> = loadArray(KEY_MESSAGES).let { arr ->
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val summaries = mutableListOf<String>()
                o.optJSONArray("actionSummaries")?.let { s ->
                    for (j in 0 until s.length()) {
                        summaries.add(s.optString(j))
                    }
                }
                add(
                    ChatMessageItem(
                        id = o.optString("id"),
                        role = o.optString("role", "user"),
                        text = o.optString("text"),
                        actionSummaries = summaries,
                        createdAt = o.optLongOrNull("createdAt")
                    )
                )
            }
        }.sortedBy { it.createdAt ?: 0L }
    }

    private fun messageToJson(msg: ChatMessageItem): JSONObject = JSONObject().apply {
        put("id", msg.id)
        put("role", msg.role)
        put("text", msg.text)
        put("actionSummaries", JSONArray(msg.actionSummaries))
        put("createdAt", msg.createdAt ?: System.currentTimeMillis())
    }

    private fun loadPendingEmail(): PendingEmailDraft? {
        val raw = prefs.getString(KEY_PENDING_EMAIL, null) ?: return null
        return try {
            val o = JSONObject(raw)
            PendingEmailDraft(
                to = o.optString("to"),
                subject = o.optString("subject"),
                body = o.optString("body"),
                createdAt = o.optLongOrNull("createdAt")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun loadPreferences(): UserPreferences {
        val raw = prefs.getString(KEY_PREFERENCES, null) ?: return UserPreferences()
        return try {
            val o = JSONObject(raw)
            UserPreferences(
                nextTaskId = o.optLong("nextTaskId", 1L).coerceAtLeast(1L),
                reportHour = o.optLong("reportHour", 21L).coerceIn(0L, 23L),
                macroUrl = o.optString("macroUrl"),
                dailyReportEnabled = o.optBoolean("dailyReportEnabled", true),
                geminiApiKey = o.optString("geminiApiKey"),
                updatedAt = o.optLongOrNull("updatedAt")
            )
        } catch (_: Exception) {
            UserPreferences()
        }
    }

    private fun persistPreferences(p: UserPreferences) {
        val clean = p.copy(
            nextTaskId = p.nextTaskId.coerceAtLeast(1L),
            reportHour = p.reportHour.coerceIn(0L, 23L),
            updatedAt = System.currentTimeMillis()
        )
        preferencesFlow.value = clean
        prefs.edit()
            .putString(
                KEY_PREFERENCES,
                JSONObject().apply {
                    put("nextTaskId", clean.nextTaskId)
                    put("reportHour", clean.reportHour)
                    put("macroUrl", clean.macroUrl)
                    put("dailyReportEnabled", clean.dailyReportEnabled)
                    put("geminiApiKey", clean.geminiApiKey)
                    put("updatedAt", clean.updatedAt ?: System.currentTimeMillis())
                }.toString()
            )
            .apply()
    }

    // ---------- Tasks ----------

    suspend fun addTask(title: String, dueIso: String): Result<Long> = mutex.withLock {
        val cleanTitle = title.trim().take(200)
        val cleanDue = dueIso.trim().take(64)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("عنوان کار نمی‌تواند خالی باشد."))
        }
        val prefsNow = preferencesFlow.value
        val seqId = prefsNow.nextTaskId.coerceAtLeast(1L)
        val now = System.currentTimeMillis()
        val task = TaskItem(
            id = newId(),
            seqId = seqId,
            title = cleanTitle,
            dueIso = cleanDue,
            done = false,
            reminded = false,
            createdAt = now,
            updatedAt = now
        )
        persistTasks(listOf(task) + tasksFlow.value)
        persistPreferences(prefsNow.copy(nextTaskId = (seqId + 1L).coerceAtMost(1_000_000L)))
        Result.success(seqId)
    }

    suspend fun setTaskDone(task: TaskItem, done: Boolean): Result<Unit> = mutex.withLock {
        if (task.id.isBlank()) return Result.failure(IllegalArgumentException("شناسه کار نامعتبر است."))
        val current = tasksFlow.value
        val target = current.firstOrNull { it.id == task.id }
            ?: return Result.failure(IllegalStateException("کار مورد نظر پیدا نشد."))
        val updated = target.copy(done = done, updatedAt = System.currentTimeMillis())
        persistTasks(current.map { if (it.id == target.id) updated else it })
        if (done) {
            appendLog("انجام شد: ${target.title}")
        }
        Result.success(Unit)
    }

    suspend fun markTaskReminded(taskId: String): Result<Unit> = mutex.withLock {
        val current = tasksFlow.value
        val target = current.firstOrNull { it.id == taskId }
            ?: return Result.failure(IllegalStateException("کار مورد نظر پیدا نشد."))
        persistTasks(
            current.map {
                if (it.id == target.id) it.copy(reminded = true, updatedAt = System.currentTimeMillis()) else it
            }
        )
        Result.success(Unit)
    }

    suspend fun deleteTask(taskId: String): Result<Unit> = mutex.withLock {
        persistTasks(tasksFlow.value.filterNot { it.id == taskId })
        Result.success(Unit)
    }

    suspend fun purgeCompletedTasks(completedTasks: List<TaskItem>): Result<Int> = mutex.withLock {
        if (completedTasks.isEmpty()) return Result.success(0)
        val ids = completedTasks.map { it.id }.filter { it.isNotBlank() }.toSet()
        val remaining = tasksFlow.value.filterNot { it.id in ids }
        val removed = tasksFlow.value.size - remaining.size
        persistTasks(remaining)
        Result.success(removed)
    }

    // ---------- Notes ----------

    suspend fun addNote(text: String): Result<Unit> = mutex.withLock {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("متن یادداشت خالی است."))
        val note = NoteItem(id = newId(), text = clean, createdAt = System.currentTimeMillis())
        val updated = (listOf(note) + notesFlow.value).take(MAX_NOTES)
        notesFlow.value = updated
        persistArray(KEY_NOTES, JSONArray().apply { updated.forEach { put(noteToJson(it)) } })
        Result.success(Unit)
    }

    suspend fun deleteNote(noteId: String): Result<Unit> = mutex.withLock {
        val updated = notesFlow.value.filterNot { it.id == noteId }
        notesFlow.value = updated
        persistArray(KEY_NOTES, JSONArray().apply { updated.forEach { put(noteToJson(it)) } })
        Result.success(Unit)
    }

    // ---------- Calendar events ----------

    suspend fun addEvent(title: String, startIso: String, endIso: String): Result<Unit> = mutex.withLock {
        val cleanTitle = title.trim().take(200)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("عنوان رویداد خالی است."))
        val event = CalendarEventItem(
            id = newId(),
            title = cleanTitle,
            startIso = startIso.trim().take(64),
            endIso = endIso.trim().take(64),
            createdAt = System.currentTimeMillis()
        )
        val updated = (listOf(event) + eventsFlow.value).take(MAX_EVENTS)
        eventsFlow.value = updated
        persistArray(KEY_EVENTS, JSONArray().apply { updated.forEach { put(eventToJson(it)) } })
        appendLog("رویداد: $cleanTitle")
        Result.success(Unit)
    }

    suspend fun deleteEvent(eventId: String): Result<Unit> = mutex.withLock {
        val updated = eventsFlow.value.filterNot { it.id == eventId }
        eventsFlow.value = updated
        persistArray(KEY_EVENTS, JSONArray().apply { updated.forEach { put(eventToJson(it)) } })
        Result.success(Unit)
    }

    // ---------- Activity log ----------

    private fun appendLog(message: String) {
        val clean = message.trim().take(200)
        if (clean.isEmpty()) return
        val log = ActivityLogItem(
            id = newId(),
            message = clean,
            dateKey = TehranTime.todayKey(),
            timeLabel = TehranTime.currentTimeLabel(),
            createdAt = System.currentTimeMillis()
        )
        val updated = (listOf(log) + logsFlow.value).take(MAX_LOGS)
        logsFlow.value = updated
        persistArray(KEY_LOGS, JSONArray().apply { updated.forEach { put(logToJson(it)) } })
    }

    suspend fun addLog(message: String): Result<Unit> = mutex.withLock {
        appendLog(message)
        Result.success(Unit)
    }

    // ---------- Chat messages ----------

    suspend fun addMessage(
        role: String,
        text: String,
        actionSummaries: List<String> = emptyList()
    ): Result<Unit> = mutex.withLock {
        val safeRole = if (role == "assistant") "assistant" else "user"
        val cleanText = text.trim().take(4000)
        if (cleanText.isEmpty()) return Result.success(Unit)
        val msg = ChatMessageItem(
            id = newId(),
            role = safeRole,
            text = cleanText,
            actionSummaries = actionSummaries.take(12),
            createdAt = System.currentTimeMillis()
        )
        val updated = (messagesFlow.value + msg).takeLast(MAX_MESSAGES)
        messagesFlow.value = updated
        persistArray(KEY_MESSAGES, JSONArray().apply { updated.forEach { put(messageToJson(it)) } })
        Result.success(Unit)
    }

    suspend fun clearMessages(messages: List<ChatMessageItem>): Result<Unit> = mutex.withLock {
        val ids = messages.map { it.id }.filter { it.isNotBlank() }.toSet()
        val updated = if (ids.isEmpty()) emptyList() else messagesFlow.value.filterNot { it.id in ids }
        messagesFlow.value = updated
        persistArray(KEY_MESSAGES, JSONArray().apply { updated.forEach { put(messageToJson(it)) } })
        Result.success(Unit)
    }

    // ---------- Pending email ----------

    suspend fun savePendingEmail(to: String, subject: String, body: String): Result<Unit> = mutex.withLock {
        val cleanTo = to.trim().take(200)
        if (cleanTo.isEmpty()) return Result.failure(IllegalArgumentException("گیرنده ایمیل مشخص نیست."))
        val draft = PendingEmailDraft(
            to = cleanTo,
            subject = subject.trim().take(200),
            body = body.trim().take(4000),
            createdAt = System.currentTimeMillis()
        )
        pendingEmailFlow.value = draft
        prefs.edit()
            .putString(
                KEY_PENDING_EMAIL,
                JSONObject().apply {
                    put("to", draft.to)
                    put("subject", draft.subject)
                    put("body", draft.body)
                    put("createdAt", draft.createdAt ?: System.currentTimeMillis())
                }.toString()
            )
            .apply()
        Result.success(Unit)
    }

    suspend fun clearPendingEmail(): Result<Unit> = mutex.withLock {
        pendingEmailFlow.value = null
        prefs.edit().remove(KEY_PENDING_EMAIL).apply()
        Result.success(Unit)
    }

    // ---------- Preferences ----------

    suspend fun savePreferences(
        reportHour: Int,
        macroUrl: String,
        dailyReportEnabled: Boolean,
        geminiApiKey: String,
        currentNextTaskId: Long
    ): Result<Unit> = mutex.withLock {
        val cleanUrl = macroUrl.trim().take(500)
        if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("آدرس Webhook باید با https:// شروع شود."))
        }
        persistPreferences(
            preferencesFlow.value.copy(
                nextTaskId = currentNextTaskId.coerceAtLeast(1L),
                reportHour = reportHour.coerceIn(0, 23).toLong(),
                macroUrl = cleanUrl,
                dailyReportEnabled = dailyReportEnabled,
                geminiApiKey = geminiApiKey.trim()
            )
        )
        Result.success(Unit)
    }

    private fun JSONObject.optLongOrNull(name: String): Long? {
        if (!has(name) || isNull(name)) return null
        return try {
            optLong(name)
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "karpardaz_local_store"
        const val KEY_TASKS = "tasks"
        const val KEY_NOTES = "notes"
        const val KEY_EVENTS = "events"
        const val KEY_LOGS = "logs"
        const val KEY_MESSAGES = "messages"
        const val KEY_PENDING_EMAIL = "pending_email"
        const val KEY_PREFERENCES = "preferences"
        const val MAX_NOTES = 100
        const val MAX_EVENTS = 100
        const val MAX_LOGS = 100
        const val MAX_MESSAGES = 200
    }
}
