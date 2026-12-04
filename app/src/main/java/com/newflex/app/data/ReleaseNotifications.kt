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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** What actually released today — movies, TV and music, already filtered. */
data class TodayReleases(
    val movies: List<ReleaseItem>,
    val tv: List<ReleaseItem>,
    val music: List<ReleaseItem>
) {
    val total: Int get() = movies.size + tv.size + music.size
    val isEmpty: Boolean get() = total == 0
}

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

    /**
     * Fetches ONLY what released today — exact date match, nothing else.
     * Movies: TMDB discover is already date-filtered, but the returned
     * release_date is checked again client-side (TMDB's primary release
     * date can differ by region). TV: shows with an episode airing today,
     * most popular first. Music: albums whose Apple Music release date is
     * today. Each list is capped at 10, so the bell and the notification
     * never dump ~40 random items at once. Used by both the daily worker
     * and the in-app Notifications screen, so they always agree.
     */
    suspend fun fetchTodayReleases(): TodayReleases = withContext(Dispatchers.IO) {
        val today = TmdbApi.todayIso()
        val movies = TmdbApi.moviesReleasedToday()
            .filter { (it.releaseDate ?: "") == today }
            .sortedByDescending { it.voteCount ?: 0 }
            .take(MAX_TODAY_ITEMS)
            .map { it.toReleaseItem(ReleaseKind.MOVIE) }
        val tv = TmdbApi.airingTodayTv()
            .sortedByDescending { it.voteCount ?: 0 }
            .take(MAX_TODAY_ITEMS)
            .map { it.toReleaseItem(ReleaseKind.TV) }
        val music = ItunesApi.newReleaseAlbums()
            .filter { it.releaseDate == today }
            .take(MAX_TODAY_ITEMS)
        TodayReleases(movies, tv, music)
    }

    private const val MAX_TODAY_ITEMS = 10
}

/** Runs once a day (~9 AM) and posts today's releases as one notification. */
class ReleaseWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!ReleaseNotifications.isEnabled(context)) return Result.success()
        if (!ReleaseNotifications.hasPermission(context)) return Result.success()
        // Only today's releases — and NO notification at all when nothing
        // released today (previously the bell/list filled with ~40 items).
        val releases = ReleaseNotifications.fetchTodayReleases()
        if (releases.isEmpty) return Result.success()
        val titles = ArrayList<String>()
        releases.movies.take(3).forEach { titles += "Movie: ${it.title}" }
        releases.tv.take(3).forEach { titles += "Series: ${it.title}" }
        releases.music.take(3).forEach { titles += "Song: ${it.title}" }
        if (titles.isEmpty()) return Result.success()
        val total = releases.total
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
