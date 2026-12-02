package com.digitalwardrobe.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.digitalwardrobe.app.data.AppApi
import com.digitalwardrobe.app.data.SupabaseAuth
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class OutfitReminderSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("outfit_reminder", Context.MODE_PRIVATE)
    var enabled: Boolean get() = prefs.getBoolean("enabled", true); set(value) { prefs.edit().putBoolean("enabled", value).apply() }
    var hour: Int get() = prefs.getInt("hour", 20); set(value) { prefs.edit().putInt("hour", value.coerceIn(0, 23)).apply() }
    var minute: Int get() = prefs.getInt("minute", 0); set(value) { prefs.edit().putInt("minute", value.coerceIn(0, 59)).apply() }
}

object OutfitReminderWork {
    private const val UNIQUE = "outfit_evening_reminder"
    fun schedule(context: Context) {
        val app = context.applicationContext
        val settings = OutfitReminderSettings(app)
        if (!settings.enabled) { WorkManager.getInstance(app).cancelUniqueWork(UNIQUE); return }
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(settings.hour, settings.minute)
        if (!target.isAfter(now)) target = target.plusDays(1)
        val delay = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()
        val request = OneTimeWorkRequestBuilder<OutfitReminderWorker>().setInitialDelay(delay.coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork(UNIQUE, androidx.work.ExistingWorkPolicy.REPLACE, request)
    }
}

class OutfitReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val settings = OutfitReminderSettings(app)
        if (!settings.enabled) return Result.success()
        try {
            val auth = SupabaseAuth(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, context = app)
            val session = auth.restoreSession()
            if (session != null) {
                val tomorrow = LocalDate.now().plusDays(1)
                val (calendar, _) = AppApi(BuildConfig.SITE_URL, auth).getCalendarMonth(tomorrow.toString().take(7), session)
                val day = calendar.days.firstOrNull { it.date == tomorrow.toString() }
                reminderText(day)?.let { (title, text) -> postOutfitReminder(app, title, text, tomorrow.toString()) }
            }
        } catch (_: Exception) { /* Reminders are best effort; the next day's work is still scheduled. */ }
        OutfitReminderWork.schedule(app)
        return Result.success()
    }
}

private fun postOutfitReminder(context: Context, title: String, text: String, date: String) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel("outfit_reminders", "Outfit reminders", NotificationManager.IMPORTANCE_DEFAULT))
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra("open_calendar_date", date)
    }
    val pending = PendingIntent.getActivity(context, 4820, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) android.app.Notification.Builder(context, "outfit_reminders")
        .setSmallIcon(android.R.drawable.ic_menu_today).setContentTitle(title).setContentText(text)
        .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(pending).setAutoCancel(true).build()
    else @Suppress("DEPRECATION") android.app.Notification.Builder(context).setSmallIcon(android.R.drawable.ic_menu_today)
        .setContentTitle(title).setContentText(text).setContentIntent(pending).setAutoCancel(true).build()
    manager.notify(4820, notification)
}
