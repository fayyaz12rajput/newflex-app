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
 * Movie/TV reviews — Supabase table `public.reviews` in the SAME project
 * as the app's auth (ptqabjgwahcomvvbftdk), created with:
 *   user_id uuid, tmdb_id int, media_type text ('movie'/'tv'),
 *   rating smallint (1–5), review_text text,
 *   created_at / updated_at timestamptz,
 *   unique (user_id, tmdb_id, media_type) — one review per user per title.
 * RLS: anyone can read; a user can insert/update/delete only their own rows.
 * The reference DDL lives in supabase/reviews-table.sql.
 *
 * Calls follow the existing SupabaseAuth REST pattern (anon key + the
 * user's Bearer token, blocking OkHttp — call from Dispatchers.IO).
 * When the table is missing (PGRST205 / 404) the calls return a friendly
 * Error instead of crashing, so the app keeps working without reviews.
 */

/** One row of public.reviews, as returned by PostgREST. */
@Serializable
data class ReviewRow(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("media_type") val mediaType: String = "",
    val rating: Int = 0,
    @SerialName("review_text") val reviewText: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = ""
)

/** A user's review on one title (no id needed by the UI). */
data class UserReview(
    val tmdbId: Int,
    val mediaType: String,
    val rating: Int,
    val reviewText: String,
    val createdAt: String = "",
    val updatedAt: String = ""
)

/** One review plus the title/poster resolved from TMDB (profile list). */
data class ReviewDisplayItem(
    val review: UserReview,
    val title: String,
    val posterUrl: String? = null
)

sealed class ReviewResult<out T> {
    data class Ok<T>(val value: T) : ReviewResult<T>()
    /** The access token expired — the user needs to log in again. */
    data object AuthExpired : ReviewResult<Nothing>()
    /** Friendly message to show (table missing, network, …). */
    data class Error(val message: String) : ReviewResult<Nothing>()
}

object ReviewsApi {
    private const val TABLE_MISSING_MESSAGE =
        "Reviews are not set up yet. Please try again later."

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    private fun reviewsRequest(accessToken: String, url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("apikey", SupabaseAuth.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    private fun ReviewRow.toUserReview() = UserReview(
        tmdbId = tmdbId, mediaType = mediaType, rating = rating,
        reviewText = reviewText, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun isTableMissing(code: Int, body: String): Boolean =
        code == 404 || body.contains("PGRST205") ||
            body.contains("Could not find the table")

    /** The user's own review on one title, or null when they never rated it. */
    fun getMyReview(
        accessToken: String,
        userId: String,
        tmdbId: Int,
        mediaType: String
    ): ReviewResult<UserReview?> {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/reviews" +
            "?user_id=eq.$userId&tmdb_id=eq.$tmdbId&media_type=eq.$mediaType" +
            "&select=*&limit=1"
        return try {
            client.newCall(reviewsRequest(accessToken, url).get().build())
                .execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (response.code == 401) return ReviewResult.AuthExpired
                    if (!response.isSuccessful) {
                        return if (isTableMissing(response.code, body)) {
                            ReviewResult.Error(TABLE_MISSING_MESSAGE)
                        } else {
                            ReviewResult.Error(
                                "Could not load your review. Please try again."
                            )
                        }
                    }
                    val rows = try {
                        json.decodeFromString<List<ReviewRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    ReviewResult.Ok(rows.firstOrNull()?.toUserReview())
                }
        } catch (_: Exception) {
            ReviewResult.Error("Could not load your review. Check your connection.")
        }
    }

    /**
     * Saves (or updates) the user's review on one title — one review per
     * user per title, enforced by the unique constraint; the upsert
     * overwrites the old rating/text instead of creating a second row.
     */
    fun saveReview(
        accessToken: String,
        userId: String,
        tmdbId: Int,
        mediaType: String,
        rating: Int,
        reviewText: String
    ): ReviewResult<UserReview> {
        val safeRating = rating.coerceIn(1, 5)
        val payload = "{\"user_id\":\"$userId\",\"tmdb_id\":$tmdbId," +
            "\"media_type\":\"$mediaType\",\"rating\":$safeRating," +
            "\"review_text\":\"${clean(reviewText)}\",\"updated_at\":\"${nowIso()}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/reviews" +
            "?on_conflict=user_id,tmdb_id,media_type"
        return try {
            client.newCall(
                reviewsRequest(accessToken, url)
                    .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (response.code == 401) return ReviewResult.AuthExpired
                if (!response.isSuccessful) {
                    return if (isTableMissing(response.code, body)) {
                        ReviewResult.Error(TABLE_MISSING_MESSAGE)
                    } else {
                        ReviewResult.Error(
                            "Could not save your review. Please try again."
                        )
                    }
                }
                val rows = try {
                    json.decodeFromString<List<ReviewRow>>(body)
                } catch (_: Exception) {
                    emptyList()
                }
                val saved = rows.firstOrNull()?.toUserReview()
                    ?: UserReview(tmdbId, mediaType, safeRating, clean(reviewText))
                ReviewResult.Ok(saved)
            }
        } catch (_: Exception) {
            ReviewResult.Error("Could not save your review. Check your connection.")
        }
    }

    /** All of the user's reviews, newest first (shown on their profile). */
    fun getMyReviews(accessToken: String, userId: String): ReviewResult<List<UserReview>> {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/reviews" +
            "?user_id=eq.$userId&select=*&order=updated_at.desc&limit=50"
        return try {
            client.newCall(reviewsRequest(accessToken, url).get().build())
                .execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (response.code == 401) return ReviewResult.AuthExpired
                    if (!response.isSuccessful) {
                        return if (isTableMissing(response.code, body)) {
                            ReviewResult.Error(TABLE_MISSING_MESSAGE)
                        } else {
                            ReviewResult.Error(
                                "Could not load your reviews. Please try again."
                            )
                        }
                    }
                    val rows = try {
                        json.decodeFromString<List<ReviewRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    ReviewResult.Ok(rows.map { it.toUserReview() })
                }
        } catch (_: Exception) {
            ReviewResult.Error("Could not load your reviews. Check your connection.")
        }
    }

    /**
     * Deletes all of the user's reviews. Best-effort helper for account
     * deletion (runs before the auth user is deleted). Returns false on
     * failure — the caller ignores it and still deletes the account.
     */
    fun deleteMyReviews(accessToken: String, userId: String): Boolean {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/reviews?user_id=eq.$userId"
        return try {
            client.newCall(reviewsRequest(accessToken, url).delete().build())
                .execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }
}
