package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.assistant.GeminiAssistantService
import com.example.assistant.PhoneActionExecutor
import com.example.assistant.ReminderNotifier
import com.example.assistant.ReminderScheduler
import com.example.data.ActivityLogItem
import com.example.data.AssistantAction
import com.example.data.CalendarEventItem
import com.example.data.ChatMessageItem
import com.example.data.KarpardazRepository
import com.example.data.NoteItem
import com.example.data.PendingEmailDraft
import com.example.data.TaskItem
import com.example.data.TehranTime
import com.example.data.UiState
import com.example.data.UserPreferences
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "KarpardazVM"

class KarpardazViewModel(
    private val appContext: Context,
    private val repository: KarpardazRepository,
    private val aiService: GeminiAssistantService = GeminiAssistantService()
) : ViewModel() {

    val phoneExecutor = PhoneActionExecutor(appContext)

    val tasksState: StateFlow<UiState<List<TaskItem>>> = repository.observeTasks()
        .map<List<TaskItem>, UiState<List<TaskItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "خطا در دریافت کارها"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val notesState: StateFlow<UiState<List<NoteItem>>> = repository.observeNotes()
        .map<List<NoteItem>, UiState<List<NoteItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "خطا در دریافت یادداشت‌ها"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val eventsState: StateFlow<UiState<List<CalendarEventItem>>> = repository.observeEvents()
        .map<List<CalendarEventItem>, UiState<List<CalendarEventItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "خطا در دریافت رویدادها"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val logsState: StateFlow<UiState<List<ActivityLogItem>>> = repository.observeLogs()
        .map<List<ActivityLogItem>, UiState<List<ActivityLogItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "خطا در دریافت گزارش فعالیت‌ها"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ChatMessageItem>>> = repository.observeMessages()
        .map<List<ChatMessageItem>, UiState<List<ChatMessageItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "خطا در دریافت گفتگوها"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val pendingEmailState: StateFlow<PendingEmailDraft?> = repository.observePendingEmail()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.e(TAG, "Failed observing pending email", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val preferencesState: StateFlow<UserPreferences> = repository.observePreferences()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.e(TAG, "Failed observing preferences", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences())

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _bannerError = MutableStateFlow<String?>(null)
    val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _needNotificationPermission = MutableStateFlow(false)
    val needNotificationPermission: StateFlow<Boolean> = _needNotificationPermission.asStateFlow()

    fun dismissBannerError() {
        _bannerError.value = null
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun consumeNotificationPermissionPrompt() {
        _needNotificationPermission.value = false
    }

    private fun currentTasks(): List<TaskItem> =
        (tasksState.value as? UiState.Success)?.data ?: emptyList()

    private fun currentNotes(): List<NoteItem> =
        (notesState.value as? UiState.Success)?.data ?: emptyList()

    private fun currentLogs(): List<ActivityLogItem> =
        (logsState.value as? UiState.Success)?.data ?: emptyList()

    private fun currentMessages(): List<ChatMessageItem> =
        (messagesState.value as? UiState.Success)?.data ?: emptyList()

    fun sendCommand(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isSending.value) return
        _bannerError.value = null

        viewModelScope.launch {
            _isSending.value = true
            try {
                repository.addMessage("user", text)

                // Exact slash commands matching telegram_assistant_bot.gs
                when (text) {
                    "/start" -> {
                        repository.addMessage(
                            "assistant",
                            "سلام! من دستیار کارپرداز شما هستم. چه کاری انجام بدهم؟"
                        )
                        return@launch
                    }
                    "/report" -> {
                        val reportText = buildDailyReportText()
                        repository.addMessage("assistant", reportText, listOf("📊 گزارش روزانه"))
                        return@launch
                    }
                }

                // Pending email confirmation flow matching telegram_assistant_bot.gs
                val pending = pendingEmailState.value
                if (pending != null) {
                    repository.clearPendingEmail()
                    if (text == "تایید" || text == "تأیید") {
                        val opened = phoneExecutor.openEmailComposer(pending)
                        repository.addLog("ایمیل به ${pending.to}")
                        val msg = if (opened) {
                            "ایمیل آماده ارسال شد و برنامه ایمیل گوشی باز شد."
                        } else {
                            "برنامه ایمیل روی گوشی پیدا نشد، اما پیش‌نویس ثبت شد."
                        }
                        repository.addMessage("assistant", msg, listOf("✉️ ایمیل تایید شد"))
                        return@launch
                    } else {
                        repository.addMessage("assistant", "ایمیل لغو شد.", listOf("✖️ ایمیل لغو شد"))
                        // Continue processing the user's new message just like the bot!
                    }
                }

                // Ask Gemini via Firebase AI Logic with structured JSON output
                val plan = aiService.askAssistant(
                    userText = text,
                    recentHistory = currentMessages(),
                    openTasks = currentTasks().filter { !it.done },
                    notes = currentNotes()
                )

                val summaries = mutableListOf<String>()
                for (action in plan.actions) {
                    val resultSummary = executeAction(action)
                    if (resultSummary.isNotBlank()) {
                        summaries.add(resultSummary)
                    }
                }

                val answer = buildString {
                    if (plan.reply.isNotBlank()) append(plan.reply)
                    if (summaries.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        append(summaries.joinToString("\n"))
                    }
                }.ifBlank { "درخواست شما بررسی شد." }

                repository.addMessage("assistant", answer, summaries)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini timed out", e)
                _bannerError.value = "زمان پاسخ‌گویی هوش مصنوعی به پایان رسید. لطفاً دوباره تلاش کنید."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed executing assistant command", e)
                _bannerError.value = e.localizedMessage ?: "خطا در ارتباط با هوش مصنوعی Gemini."
            } finally {
                _isSending.value = false
            }
        }
    }

    private suspend fun executeAction(action: AssistantAction): String {
        return when (action.type) {
            "add_task" -> {
                val res = repository.addTask(action.title, action.due)
                res.fold(
                    onSuccess = { seqId ->
                        val trigger = TehranTime.parseIsoToMillis(action.due)
                        if (trigger != null && trigger > System.currentTimeMillis() + 5_000L) {
                            if (!ReminderNotifier.hasNotificationPermission(appContext)) {
                                _needNotificationPermission.value = true
                            }
                            ReminderScheduler.scheduleTaskReminder(appContext, seqId, action.title, trigger)
                        }
                        "✅ کار #$seqId ثبت شد"
                    },
                    onFailure = { "خطا در ثبت کار: ${it.localizedMessage.orEmpty()}" }
                )
            }
            "done_task" -> {
                val target = currentTasks().firstOrNull { it.seqId == action.id.toLong() }
                if (target == null) {
                    "چنین کاری (#${action.id}) پیدا نشد"
                } else {
                    repository.setTaskDone(target, true).fold(
                        onSuccess = {
                            ReminderScheduler.cancelTaskReminder(appContext, target.seqId)
                            "✅ بسته شد: ${target.title}"
                        },
                        onFailure = { "خطا در بستن کار" }
                    )
                }
            }
            "add_note" -> {
                repository.addNote(action.text).fold(
                    onSuccess = { "📝 یادداشت شد" },
                    onFailure = { "خطا در ثبت یادداشت" }
                )
            }
            "add_event" -> {
                repository.addEvent(action.title, action.start, action.end).fold(
                    onSuccess = { "📅 رویداد ثبت شد: ${action.title}" },
                    onFailure = { "خطا در ثبت رویداد" }
                )
            }
            "email" -> {
                repository.savePendingEmail(action.to, action.subject, action.body).fold(
                    onSuccess = { "✉️ پیش‌نویس ایمیل برای ${action.to} آماده شد (منتظر تایید)" },
                    onFailure = { "خطا در ذخیره پیش‌نویس ایمیل" }
                )
            }
            "phone" -> {
                val macroUrl = preferencesState.value.macroUrl
                val statusMsg = when (action.command) {
                    "notify" -> {
                        val (shown, msg) = phoneExecutor.notifyPhone(action.value)
                        if (!shown) _needNotificationPermission.value = true
                        repository.addLog("فرمان گوشی: notify")
                        "📱 $msg"
                    }
                    "say" -> {
                        val msg = phoneExecutor.speak(action.value)
                        repository.addLog("فرمان گوشی: say")
                        "🔊 $msg"
                    }
                    "open_app" -> {
                        val (_, msg) = phoneExecutor.openApp(action.value)
                        repository.addLog("فرمان گوشی: open_app")
                        "📱 $msg"
                    }
                    else -> "فرمان گوشی ناشناخته: ${action.command}"
                }
                if (macroUrl.startsWith("https://")) {
                    val webhookResult = phoneExecutor.triggerMacroDroidWebhook(
                        macroUrl, action.command, action.value
                    )
                    val hookNote = webhookResult.getOrNull()
                        ?: "MacroDroid: ${webhookResult.exceptionOrNull()?.localizedMessage.orEmpty()}"
                    "$statusMsg\n$hookNote"
                } else {
                    statusMsg
                }
            }
            else -> ""
        }
    }

    fun confirmPendingEmail(draft: PendingEmailDraft) {
        viewModelScope.launch {
            repository.clearPendingEmail()
            val opened = phoneExecutor.openEmailComposer(draft)
            repository.addLog("ایمیل به ${draft.to}")
            val reply = if (opened) {
                "برنامه ایمیل با پیش‌نویس آماده باز شد."
            } else {
                "برنامه ایمیل روی گوشی یافت نشد."
            }
            repository.addMessage("assistant", reply, listOf("✉️ ایمیل تایید شد"))
            _toastMessage.value = reply
        }
    }

    fun cancelPendingEmail() {
        viewModelScope.launch {
            repository.clearPendingEmail()
            repository.addMessage("assistant", "ایمیل لغو شد.", listOf("✖️ ایمیل لغو شد"))
            _toastMessage.value = "پیش‌نویس ایمیل لغو شد."
        }
    }

    fun addManualTask(title: String, dueIso: String) {
        viewModelScope.launch {
            repository.addTask(title, dueIso).fold(
                onSuccess = { seqId ->
                    val trigger = TehranTime.parseIsoToMillis(dueIso)
                    if (trigger != null && trigger > System.currentTimeMillis() + 5_000L) {
                        if (!ReminderNotifier.hasNotificationPermission(appContext)) {
                            _needNotificationPermission.value = true
                        }
                        ReminderScheduler.scheduleTaskReminder(appContext, seqId, title.trim(), trigger)
                    }
                    _toastMessage.value = "کار #$seqId ثبت شد."
                },
                onFailure = { _bannerError.value = it.localizedMessage ?: "خطا در ثبت کار" }
            )
        }
    }

    fun toggleTaskDone(task: TaskItem) {
        viewModelScope.launch {
            val newDone = !task.done
            repository.setTaskDone(task, newDone).fold(
                onSuccess = {
                    if (newDone) {
                        ReminderScheduler.cancelTaskReminder(appContext, task.seqId)
                        _toastMessage.value = "بسته شد: ${task.title}"
                    }
                },
                onFailure = { _bannerError.value = it.localizedMessage ?: "خطا در بروزرسانی کار" }
            )
        }
    }

    fun deleteTask(task: TaskItem) {
        viewModelScope.launch {
            ReminderScheduler.cancelTaskReminder(appContext, task.seqId)
            repository.deleteTask(task.id).onFailure {
                _bannerError.value = it.localizedMessage ?: "خطا در حذف کار"
            }
        }
    }

    fun addManualNote(text: String) {
        viewModelScope.launch {
            repository.addNote(text).fold(
                onSuccess = { _toastMessage.value = "یادداشت ذخیره شد." },
                onFailure = { _bannerError.value = it.localizedMessage ?: "خطا در ثبت یادداشت" }
            )
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            repository.deleteNote(noteId).onFailure {
                _bannerError.value = it.localizedMessage ?: "خطا در حذف یادداشت"
            }
        }
    }

    fun deleteEvent(eventId: String) {
        viewModelScope.launch {
            repository.deleteEvent(eventId).onFailure {
                _bannerError.value = it.localizedMessage ?: "خطا در حذف رویداد"
            }
        }
    }

    fun openEventInCalendar(event: CalendarEventItem) {
        val opened = phoneExecutor.openCalendarInsert(event.title, event.startIso, event.endIso)
        if (!opened) {
            _toastMessage.value = "برنامه تقویم برای ثبت رویداد پیدا نشد."
        }
    }

    fun purgeCompletedTasks() {
        viewModelScope.launch {
            val doneList = currentTasks().filter { it.done }
            if (doneList.isEmpty()) {
                _toastMessage.value = "کار بسته‌شده‌ای برای پاک‌سازی نیست."
                return@launch
            }
            repository.purgeCompletedTasks(doneList).fold(
                onSuccess = { count -> _toastMessage.value = "$count کار انجام‌شده پاک‌سازی شد." },
                onFailure = { _bannerError.value = it.localizedMessage ?: "خطا در پاک‌سازی کارها" }
            )
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearMessages(currentMessages()).fold(
                onSuccess = { _toastMessage.value = "تاریخچه گفتگو پاک شد." },
                onFailure = { _bannerError.value = it.localizedMessage ?: "خطا در پاک کردن گفتگو" }
            )
        }
    }

    fun saveSettings(reportHour: Int, macroUrl: String, dailyReportEnabled: Boolean) {
        viewModelScope.launch {
            repository.savePreferences(
                reportHour = reportHour,
                macroUrl = macroUrl,
                dailyReportEnabled = dailyReportEnabled,
                currentNextTaskId = preferencesState.value.nextTaskId
            ).fold(
                onSuccess = {
                    if (dailyReportEnabled && !ReminderNotifier.hasNotificationPermission(appContext)) {
                        _needNotificationPermission.value = true
                    }
                    ReminderScheduler.scheduleDailyReport(appContext, reportHour, dailyReportEnabled)
                    _toastMessage.value = "تنظیمات ذخیره شد."
                },
                onFailure = {
                    _bannerError.value = it.localizedMessage ?: "خطا در ذخیره تنظیمات"
                }
            )
        }
    }

    fun testPhoneCommand(command: String, value: String) {
        viewModelScope.launch {
            val summary = executeAction(
                AssistantAction(type = "phone", command = command, value = value)
            )
            _toastMessage.value = summary.lineSequence().firstOrNull().orEmpty()
        }
    }

    fun buildDailyReportText(): String {
        val today = TehranTime.todayKey()
        val doneToday = currentLogs().filter { it.dateKey == today }
        val openTasks = currentTasks().filter { !it.done }
        val doneSection = if (doneToday.isEmpty()) "موردی نیست"
        else doneToday.joinToString("\n") { "• ${it.timeLabel} — ${it.message}" }
        val openSection = if (openTasks.isEmpty()) "موردی نیست"
        else openTasks.joinToString("\n") { "• #${it.seqId} ${it.title}" }
        return "📊 گزارش $today\n\nانجام‌شده:\n$doneSection\n\nکارهای باز:\n$openSection"
    }

    fun shareDailyReport() {
        val report = buildDailyReportText()
        phoneExecutor.shareText("گزارش روزانه کارپرداز", report)
    }

    fun notifyDailyReportNow() {
        val report = buildDailyReportText()
        val shown = ReminderNotifier.showNotification(
            appContext,
            "📊 گزارش روزانه کارپرداز",
            report
        )
        if (!shown) {
            _needNotificationPermission.value = true
        } else {
            _toastMessage.value = "گزارش روزانه در اعلان‌ها نمایش داده شد."
        }
    }

    override fun onCleared() {
        super.onCleared()
        phoneExecutor.shutdown()
    }
}
