package com.newflex.app.data

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.newflex.app.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Info about a newer New Flex release published on GitHub.
 * [publishedAtMillis] is the release's `published_at` (epoch ms) — it
 * drives the forced-update grace period: 14 days after this date the
 * old version locks. Null when GitHub did not return a date (then the
 * app warns but never locks, so a missing field can't lock anyone out).
 */
data class AppUpdateInfo(
    val version: String,
    val downloadUrl: String,
    val publishedAtMillis: Long? = null
)

/**
 * In-app update: checks the latest GitHub release and downloads the APK
 * with DownloadManager, then installs it with the system installer —
 * no uninstall of the old version is needed (same package, higher
 * versionCode, so Android upgrades in place and keeps accounts/data).
 *
 * The check runs on every app start; when a newer release is found Home
 * shows a prominent update dialog on every start (the Account screen
 * keeps its update section too). Forced update: 14 days after the new
 * release was published ([GRACE_PERIOD_MS], read from the release's
 * `published_at`), the old version LOCKS — the user sees only the lock
 * screen with a "Download New Version" button until they update. The
 * lock never touches the Supabase account; after updating, the same
 * account works again.
 *
 * The download receiver is registered for the activity's lifetime; if the app is killed before the download finishes,
 * [resumePendingInstall] picks the finished download up on the next start.
 */
object AppUpdater {
    private const val PREFS = "newflex_prefs"
    private const val KEY_LAST_CHECK = "last_update_check"
    private const val KEY_DISMISSED_UPDATE = "dismissed_update_version"
    private const val KEY_DOWNLOAD_ID = "update_download_id"
    private const val KEY_DOWNLOAD_FILE = "update_download_file"
    private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val LATEST_URL =
        "https://api.github.com/repos/fayyaz12rajput/newflex-app/releases/latest"

    /**
     * Forced update: 14 days after a new version is published, the old
     * version locks — the user cannot use the app until they update.
     * The lock never deletes or disables the Supabase account; after
     * updating, the same account works again.
     */
    const val GRACE_PERIOD_MS = 14L * 24 * 60 * 60 * 1000

    /** True when a newer version exists and its 14-day grace has ended. */
    fun isPastGrace(info: AppUpdateInfo): Boolean {
        val published = info.publishedAtMillis ?: return false
        return System.currentTimeMillis() - published > GRACE_PERIOD_MS
    }

    /**
     * Whole days of grace left for a newer version (0 on the last day),
     * or null when the release date is unknown. While this is non-null
     * the app warns on every start; once it hits the lock, [isPastGrace]
     * takes over instead.
     */
    fun graceDaysLeft(info: AppUpdateInfo): Long? {
        val published = info.publishedAtMillis ?: return null
        val remaining = GRACE_PERIOD_MS - (System.currentTimeMillis() - published)
        if (remaining <= 0) return null
        return remaining / (24L * 60 * 60 * 1000)
    }

    /**
     * Parses a GitHub `published_at` timestamp ("2026-12-04T11:37:12Z").
     * SimpleDateFormat (not java.time) so it works on every API level
     * this app supports (minSdk 24).
     */
    fun parsePublishedAt(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removeSuffix("Z").substringBefore(".")
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(cleaned)?.time
        } catch (_: Exception) {
            null
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isCheckDue(context: Context): Boolean {
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECK, 0L)
        return System.currentTimeMillis() - last >= CHECK_INTERVAL_MS
    }

    fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    /**
     * The Home update dialog's "Later" choice: remembers the dismissed
     * version so the dialog does not nag again for the same release.
     * A newer version still prompts.
     */
    fun isUpdateDismissed(context: Context, version: String): Boolean {
        val dismissed = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_UPDATE, null)
        return dismissed == version
    }

    fun dismissUpdate(context: Context, version: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_DISMISSED_UPDATE, version).apply()
    }

    /**
     * Returns update info when the latest GitHub tag is newer than this
     * build, including the release's publish date for the forced-update
     * grace period. Null when up to date, offline, or GitHub errors.
     * Runs on every app start; the Home dialog warns while a newer
     * version exists, and [isPastGrace] locks the old version 14 days
     * after the new release was published.
     */
    fun checkForUpdate(): AppUpdateInfo? {
        return try {
            val request = Request.Builder().url(LATEST_URL).get().build()
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string() ?: return null
            }
            val root = json.parseToJsonElement(body).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.content ?: return null
            val latest = tag.trimStart('v', 'V')
            if (compareVersions(latest, BuildConfig.VERSION_NAME) <= 0) return null
            val publishedAt = parsePublishedAt(
                root["published_at"]?.jsonPrimitive?.content
            )
            val assets = root["assets"]?.jsonArray ?: return null
            val asset = assets.firstOrNull {
                it.jsonObject["name"]?.jsonPrimitive?.content == "app-release.apk"
            } ?: assets.firstOrNull {
                it.jsonObject["name"]?.jsonPrimitive?.content == "app-debug.apk"
            } ?: return null
            val url = asset.jsonObject["browser_download_url"]?.jsonPrimitive?.content
                ?: return null
            AppUpdateInfo(version = latest, downloadUrl = url, publishedAtMillis = publishedAt)
        } catch (_: Exception) {
            null
        }
    }

    /** "1.10" > "1.2": compares dot-separated numbers, missing parts count as 0. */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".", "-").mapNotNull { it.toIntOrNull() }
        val pb = b.split(".", "-").mapNotNull { it.toIntOrNull() }
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val diff = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    /**
     * Starts the APK download into the public Downloads folder.
     * When the system "Install unknown apps" permission is not granted for
     * New Flex, opens that settings page first and returns false — the user
     * taps Update again after allowing it.
     */
    fun startDownload(activity: Activity, info: AppUpdateInfo): Boolean =
        startDownloadFromUrl(activity, info.downloadUrl, "New Flex ${info.version}")

    /**
     * Same download + auto-install flow as [startDownload], but for an
     * APK URL taken from anywhere — e.g. the Download link on the
     * website's Download page opened inside the app's in-app browser.
     * The file is named "NewFlex-latest.apk"; when the download
     * finishes, the registered receiver opens the install prompt
     * automatically, still inside the app — the user never leaves New Flex.
     */
    fun startDownloadFromUrl(activity: Activity, url: String, title: String): Boolean {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${activity.packageName}")
            }
            activity.startActivity(intent)
            return false
        }
        val fileName = "NewFlex-latest.apk"
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setDescription("Downloading update")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            .setMimeType("application/vnd.android.package-archive")
        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(request)
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_DOWNLOAD_ID, id)
            .putString(KEY_DOWNLOAD_FILE, fileName)
            .apply()
        return true
    }

    /** Registers the receiver that installs the APK once the download finishes. */
    fun registerDownloadReceiver(activity: Activity) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getLong(KEY_DOWNLOAD_ID, -1L)
                if (id != saved) return
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .remove(KEY_DOWNLOAD_ID).apply()
                installFromStoredFile(context)
            }
        }
        ContextCompat.registerReceiver(
            activity, receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    /** If a previous download already finished, install it now. */
    fun resumePendingInstall(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getLong(KEY_DOWNLOAD_ID, -1L)
        if (id < 0) return
        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = dm.query(DownloadManager.Query().setFilterById(id))
        cursor?.use {
            if (it.moveToFirst()) {
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    prefs.edit().remove(KEY_DOWNLOAD_ID).apply()
                    installFromStoredFile(activity)
                }
            }
        }
    }

    private fun installFromStoredFile(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fileName = prefs.getString(KEY_DOWNLOAD_FILE, null) ?: return
        val file = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            fileName
        )
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }
}
