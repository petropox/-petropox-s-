package com.example.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar
import java.util.TimeZone

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "یادآوری کارپرداز"
        val body = intent.getStringExtra(EXTRA_BODY) ?: ""
        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, (System.currentTimeMillis() and 0x7FFF).toInt())
        val isDailyReport = intent.getBooleanExtra(EXTRA_IS_DAILY_REPORT, false)

        ReminderNotifier.showNotification(context, title, body, notifId)

        if (isDailyReport) {
            val hour = intent.getIntExtra(EXTRA_REPORT_HOUR, 21)
            ReminderScheduler.scheduleDailyReport(context, hour, enabled = true)
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_IS_DAILY_REPORT = "extra_is_daily_report"
        const val EXTRA_REPORT_HOUR = "extra_report_hour"
    }
}

object ReminderNotifier {
    const val CHANNEL_ID = "karpardaz_reminders"
    private const val CHANNEL_NAME = "یادآوری‌ها و فرمان‌های کارپرداز"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "اعلان یادآوری کارها، گزارش روزانه و فرمان‌های گوشی"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ): Boolean {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) {
            return false
        }
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingTap = PendingIntent.getActivity(
            context,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingTap)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (e: SecurityException) {
            Log.w("ReminderNotifier", "Notification permission missing", e)
            false
        }
    }
}

object ReminderScheduler {
    private const val DAILY_REPORT_REQUEST_CODE = 2100

    fun scheduleTaskReminder(context: Context, taskSeqId: Long, title: String, triggerAtMillis: Long) {
        if (triggerAtMillis <= System.currentTimeMillis() + 5_000L) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, "⏰ یادآوری کارپرداز")
            putExtra(ReminderReceiver.EXTRA_BODY, "#$taskSeqId  $title")
            putExtra(ReminderReceiver.EXTRA_NOTIFICATION_ID, taskSeqId.toInt() + 5000)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            taskSeqId.toInt() + 5000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
    }

    fun cancelTaskReminder(context: Context, taskSeqId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            taskSeqId.toInt() + 5000,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
        }
    }

    fun scheduleDailyReport(context: Context, reportHour: Int, enabled: Boolean) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, "📊 گزارش روزانه کارپرداز")
            putExtra(ReminderReceiver.EXTRA_BODY, "برای مشاهده جمع‌بندی کارهای امروز و کارهای باز، برنامه را باز کنید.")
            putExtra(ReminderReceiver.EXTRA_NOTIFICATION_ID, DAILY_REPORT_REQUEST_CODE)
            putExtra(ReminderReceiver.EXTRA_IS_DAILY_REPORT, true)
            putExtra(ReminderReceiver.EXTRA_REPORT_HOUR, reportHour)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_REPORT_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!enabled) {
            alarmManager.cancel(pending)
            return
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
            set(Calendar.HOUR_OF_DAY, reportHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending)
    }
}
