package com.newflex.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Full-movie cache — Supabase table `public.full_movies` in the SAME
 * project as the app's auth (ptqabjgwahcomvvbftdk):
 *   tmdb_id int primary key, title text, youtube_key text,
 *   channel_id text, channel_name text, duration_seconds int,
 *   checked_at timestamptz.
 * RLS: anyone can read; anyone (anon key) can insert/update — the app
 * writes the resolved video id once per movie so the YouTube search
 * happens ONCE globally, not once per user (the 10,000 units/day
 * YouTube quota is shared across ALL users).
 *
 * youtube_key is NULL when the movie was checked and no official free
 * full movie exists — that "not found" is cached too, so the search is
 * not repeated for the same movie.
 *
 * SQL to create the table: supabase/full-movies-table.sql (run once in
 * the Supabase SQL editor). Until the table exists, getCached() returns
 * null and upsertCached() returns false — the app then resolves the
 * movie directly (one search per device, disk-cached) and retries the
 * shared cache on the next visit.
 */

@Serializable
data class FullMovieCacheRow(
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    val title: String = "",
    @SerialName("youtube_key") val youtubeKey: String? = null,
    @SerialName("channel_id") val channelId: String = "",
    @SerialName("channel_name") val channelName: String = "",
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("checked_at") val checkedAt: String = ""
)

object FullMoviesApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    private fun request(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("apikey", SupabaseAuth.anonKey)
            .addHeader("Authorization", "Bearer ${SupabaseAuth.anonKey}")
            .addHeader("Content-Type", "application/json")

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    /** The cached resolution for one movie, or null when never checked. */
    fun getCached(tmdbId: Int): FullMovieCacheRow? {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/full_movies" +
            "?tmdb_id=eq.$tmdbId&select=*&limit=1"
        return try {
            client.newCall(request(url).get().build())
                .execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body?.string() ?: ""
                    val rows = try {
                        json.decodeFromString<List<FullMovieCacheRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    rows.firstOrNull()
                }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Stores a resolution (found or not-found). Best effort — returns
     * false when the table does not exist yet or the write fails; the
     * caller then falls back to resolving directly.
     */
    fun upsertCached(row: FullMovieCacheRow): Boolean {
        val keyPart = if (row.youtubeKey.isNullOrBlank()) {
            "\"youtube_key\":null"
        } else {
            "\"youtube_key\":\"${clean(row.youtubeKey)}\""
        }
        val payload = "{\"tmdb_id\":${row.tmdbId}," +
            "\"title\":\"${clean(row.title)}\"," +
            "$keyPart," +
            "\"channel_id\":\"${clean(row.channelId)}\"," +
            "\"channel_name\":\"${clean(row.channelName)}\"," +
            "\"duration_seconds\":${row.durationSeconds}," +
            "\"checked_at\":\"${nowIso()}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/full_movies" +
            "?on_conflict=tmdb_id"
        return try {
            client.newCall(
                request(url)
                    .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }
}
