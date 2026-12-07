package com.digitalwardrobe.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.digitalwardrobe.app.data.AiStatus
import com.digitalwardrobe.app.data.AppApi
import com.digitalwardrobe.app.data.Session
import com.digitalwardrobe.app.data.SupabaseAuth
import java.util.concurrent.TimeUnit

data class AiStatusNotification(val title: String, val text: String)

/** Pure transition policy shared by the background monitor and its unit tests. */
fun aiStatusNotification(previous: String?, current: String, reason: String?): AiStatusNotification? = when {
    current == "off" -> null
    current in DOWN_STATUSES && (previous == null || previous == "ok") -> AiStatusNotification(
        "AI pictures stopped",
        friendlyAiReason(reason),
    )
    previous in DOWN_STATUSES && current == "ok" -> AiStatusNotification("AI pictures are working again", "AI pictures are working again")
    else -> null
}

private val DOWN_STATUSES = setOf("down", "unreachable")

/** The laptop reports the raw automation error ("Last pictures failed: locator.getAttribute: Timeout ..."); people get plain words. */
fun friendlyAiReason(reason: String?): String = when {
    reason.isNullOrBlank() -> "Clean pictures are not being drawn right now."
    reason.startsWith("Last pictures failed") -> "The last pictures failed on the laptop. It keeps retrying, and new pieces still save."
    else -> reason
}

class AiPictureMonitorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val auth = SupabaseAuth(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, context = applicationContext)
        val session = auth.restoreSession() ?: return Result.success()
        return try {
            checkAiPictureStatus(applicationContext, AppApi(BuildConfig.SITE_URL, auth), session)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

suspend fun checkAiPictureStatus(context: Context, api: AppApi, session: Session): Pair<AiStatus, Session> {
    val (status, updatedSession) = api.aiStatus(session)
    AiPictureStatusStore(context).record(status)?.let { postAiPictureNotification(context, it) }
    return status to updatedSession
}

object AiPictureWork {
    private const val UNIQUE_WORK = "ai_picture_status_monitor"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<AiPictureMonitorWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
    }
}

class AiPictureStatusStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("ai_picture_status", Context.MODE_PRIVATE)

    fun current(): AiStatus? {
        val status = preferences.getString(KEY_STATUS, null) ?: return null
        return AiStatus(status, preferences.getString(KEY_REASON, null), preferences.getString(KEY_SINCE, null))
    }

    fun record(status: AiStatus): AiStatusNotification? {
        val notification = aiStatusNotification(preferences.getString(KEY_STATUS, null), status.status, status.reason)
        val edit = preferences.edit().putString(KEY_STATUS, status.status).putString(KEY_REASON, status.reason)
            .putString(KEY_SINCE, status.since)
        // A dismissed banner stays hidden for the rest of this outage; once pictures work again, the next outage shows.
        if (status.status == "ok") edit.putBoolean(KEY_DISMISSED, false)
        edit.apply()
        return notification
    }

    fun isDismissed(): Boolean = preferences.getBoolean(KEY_DISMISSED, false)
    fun dismiss() = preferences.edit().putBoolean(KEY_DISMISSED, true).apply()

    private companion object {
        const val KEY_STATUS = "status"
        const val KEY_REASON = "reason"
        const val KEY_SINCE = "since"
        const val KEY_DISMISSED = "banner_dismissed"
    }
}

private fun postAiPictureNotification(context: Context, content: AiStatusNotification) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(NotificationChannel("ai_pictures", "AI pictures", NotificationManager.IMPORTANCE_DEFAULT))
    }
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
        context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        android.app.Notification.Builder(context, "ai_pictures")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(content.title).setContentText(content.text).setStyle(android.app.Notification.BigTextStyle().bigText(content.text))
            .setContentIntent(pendingIntent).setAutoCancel(true).build()
    } else {
        @Suppress("DEPRECATION")
        android.app.Notification.Builder(context)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(content.title).setContentText(content.text).setContentIntent(pendingIntent).setAutoCancel(true).build()
    }
    manager.notify(3017, notification)
}
