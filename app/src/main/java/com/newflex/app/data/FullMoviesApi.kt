package com.newflex.app.data

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Full-movie cache — Cloud Firestore collection `full_movies` in
 * the "New Flex" Firebase project (new-flex-98d76), document id =
 * the TMDB id as a string. Fields:
 *   tmdb_id (number), title, youtube_key (null when checked and no
 *   official free full movie exists), channel_id, channel_name,
 *   duration_seconds, checked_at.
 * Rules (firestore.rules): anyone can read; only signed-in users
 * can write — the app writes the resolved video id once per movie
 * so the YouTube search happens ONCE globally, not once per user
 * (the 10,000 units/day YouTube quota is shared across ALL users).
 * Guests fall back to resolving directly (one search per device,
 * disk-cached), exactly as before when the write failed.
 *
 * youtube_key is NULL when the movie was checked and no official free
 * full movie exists — that "not found" is cached too, so the search is
 * not repeated for the same movie.
 */

data class FullMovieCacheRow(
    val tmdbId: Int = 0,
    val title: String = "",
    val youtubeKey: String? = null,
    val channelId: String = "",
    val channelName: String = "",
    val durationSeconds: Int = 0,
    val checkedAt: String = ""
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): FullMovieCacheRow {
            fun s(key: String): String = (data[key] as? String) ?: ""
            return FullMovieCacheRow(
                tmdbId = (data["tmdb_id"] as? Number)?.toInt() ?: 0,
                title = s("title"),
                youtubeKey = data["youtube_key"] as? String,
                channelId = s("channel_id"),
                channelName = s("channel_name"),
                durationSeconds = (data["duration_seconds"] as? Number)?.toInt() ?: 0,
                checkedAt = s("checked_at")
            )
        }
    }
}

object FullMoviesApi {
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    /** The cached resolution for one movie, or null when never checked. */
    fun getCached(tmdbId: Int): FullMovieCacheRow? {
        return try {
            val doc = Tasks.await(
                db.collection("full_movies").document(tmdbId.toString()).get(),
                30, TimeUnit.SECONDS
            )
            val data = doc?.data ?: return null
            FullMovieCacheRow.fromMap(data)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Stores a resolution (found or not-found). Best effort — returns
     * false when the write fails; the caller then falls back to
     * resolving directly (one search per device, disk-cached) and
     * retries the shared cache on the next visit.
     */
    fun upsertCached(row: FullMovieCacheRow): Boolean {
        // A null youtube_key means "checked, not found" — Firestore
        // stores null map values as null fields, so a later read can
        // tell "checked" from "never checked". (The map is typed
        // <String, Any?> for that null, so it is cast for set().)
        val fields = hashMapOf<String, Any?>(
            "tmdb_id" to row.tmdbId,
            "title" to clean(row.title),
            "youtube_key" to row.youtubeKey?.takeIf { it.isNotBlank() }?.let { clean(it) },
            "channel_id" to clean(row.channelId),
            "channel_name" to clean(row.channelName),
            "duration_seconds" to row.durationSeconds,
            "checked_at" to nowIso()
        )
        return try {
            @Suppress("UNCHECKED_CAST")
            val data = fields as Map<String, Any>
            Tasks.await(
                db.collection("full_movies").document(row.tmdbId.toString())
                    .set(data, SetOptions.merge()),
                30, TimeUnit.SECONDS
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}
