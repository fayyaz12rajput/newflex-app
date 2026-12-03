package com.newflex.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.newflex.app.MainActivity
import com.newflex.app.R
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Daily release alerts — local only, no FCM server involved.
 *
 * A WorkManager periodic task runs around 9 AM, fetches today's releases
 * (TMDB movies/TV + Apple Music new albums) and posts one system
 * notification listing them. It only notifies when the user switched
 * notifications ON in My Account AND the Android 13+ POST_NOTIFICATIONS
 * runtime permission is granted.
 */
object ReleaseNotifications {
    private const val PREFS = "newflex_prefs"
    private const val KEY_ENABLED = "notifications_enabled"
    private const val WORK_NAME = "daily_release_check"
    const val CHANNEL_ID = "newflex_releases"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) schedule(context)
    }

    fun hasPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT < 33) true
        else ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    /** Enqueues the daily ~9 AM check (kept if already scheduled). */
    fun schedule(context: Context) {
        val delay = millisUntilNext9am()
        val request = PeriodicWorkRequestBuilder<ReleaseWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    private fun millisUntilNext9am(): Long {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID, "New Flex releases", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "New movies, series and songs released today" }
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }
}

/** Runs once a day (~9 AM) and posts today's releases as one notification. */
class ReleaseWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!ReleaseNotifications.isEnabled(context)) return Result.success()
        if (!ReleaseNotifications.hasPermission(context)) return Result.success()
        val today = TmdbApi.todayIso()
        val movies = TmdbApi.moviesReleasedToday()
        val tv = TmdbApi.airingTodayTv()
        val music = ItunesApi.newReleaseAlbums().filter { it.releaseDate == today }
        val titles = ArrayList<String>()
        movies.take(3).forEach { titles += "Movie: ${it.displayTitle}" }
        tv.take(3).forEach { titles += "Series: ${it.displayTitle}" }
        music.take(3).forEach { titles += "Song: ${it.title}" }
        if (titles.isEmpty()) return Result.success()
        val total = movies.size + tv.size + music.size
        val text = titles.joinToString("\n") +
            if (total > titles.size) "\n+${total - titles.size} more" else ""
        ReleaseNotifications.createChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pending = PendingIntent.getActivity(
            context, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ReleaseNotifications.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("New today on New Flex")
            .setContentText(titles.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(1001, notification)
        return Result.success()
    }
}
