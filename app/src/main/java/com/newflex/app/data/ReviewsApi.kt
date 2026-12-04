package com.newflex.app.data

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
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
 *   rating smallint (1–5), review_text text, user_name text,
 *   created_at / updated_at timestamptz,
 *   unique (user_id, tmdb_id, media_type) — one review per user per title.
 * RLS: anyone can read; a user can insert/update/delete only their own rows.
 * The reference DDL lives in supabase/reviews-table.sql.
 *
 * Reviews are FINAL: once a review is submitted it cannot be edited or
 * deleted from the app — the detail screen shows it read-only and never
 * re-opens the form for that title. (The unique constraint enforces one
 * review per user per title on the server as well.)
 *
 * Calls follow the existing SupabaseAuth REST pattern (anon key + the
 * user's Bearer <redacted>, blocking OkHttp — call from Dispatchers.IO).
 * When the table is missing (PGRST205 / 404) the calls return a friendly
 * Error instead of crashing, so the app keeps working without reviews.
 */

/** Short public ID shown beside a reviewer's name: "NF-" + first 8 of the UUID. */
fun shortUserId(userId: String): String =
    "NF-" + userId.take(8).uppercase(Locale.US)

/** One row of public.reviews, as returned by PostgREST. */
@Serializable
data class ReviewRow(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("media_type") val mediaType: String = "",
    val rating: Int = 0,
    @SerialName("review_text") val reviewText: String = "",
    @SerialName("user_name") val userName: String = "",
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
    val updatedAt: String = "",
    val userId: String = "",
    /** Display name stored at insert; blank for rows written before the column existed. */
    val userName: String = ""
) {
    /** Name shown publicly; falls back to a generic label for old rows. */
    val displayName: String get() = userName.ifBlank { "New Flex user" }
}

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

/**
 * Local-only hiding for the Report option: reporting a review (or a
 * profile) hides it for the current user on this device only — nothing
 * is deleted on the server.
 */
object ReviewHiding {
    private const val PREFS = "newflex_hidden"
    private const val KEY_REVIEWS = "hidden_review_ids"
    private const val KEY_USERS = "hidden_user_ids"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hiddenReviewIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_REVIEWS, emptySet()) ?: emptySet()

    fun hideReview(context: Context, reviewId: String) {
        val ids = hiddenReviewIds(context).toMutableSet()
        ids.add(reviewId)
        prefs(context).edit().putStringSet(KEY_REVIEWS, ids).apply()
    }

    fun hiddenUserIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_USERS, emptySet()) ?: emptySet()

    fun hideUser(context: Context, userId: String) {
        val ids = hiddenUserIds(context).toMutableSet()
        ids.add(userId)
        prefs(context).edit().putStringSet(KEY_USERS, ids).apply()
    }

    fun isUserHidden(context: Context, userId: String): Boolean =
        userId.isNotBlank() && hiddenUserIds(context).contains(userId)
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

    /** Public reads (e.g. a guest browsing reviews) use the anon key. */
    private fun publicToken(accessToken: String): String =
        accessToken.ifBlank { SupabaseAuth.anonKey }

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    private fun ReviewRow.toUserReview() = UserReview(
        tmdbId = tmdbId, mediaType = mediaType, rating = rating,
        reviewText = reviewText, createdAt = createdAt, updatedAt = updatedAt,
        userId = userId, userName = userName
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
     * Saves the user's review on one title — one review per user per
     * title, enforced by the unique constraint. The upsert is only a
     * server-side safety net: the app treats a submitted review as final
     * and never shows the form again for that title, so it is never edited
     * or deleted from the app. The display name is stored in `user_name`
     * so public review lists can show who wrote each review.
     */
    fun saveReview(
        accessToken: String,
        userId: String,
        tmdbId: Int,
        mediaType: String,
        rating: Int,
        reviewText: String,
        userName: String = ""
    ): ReviewResult<UserReview> {
        val safeRating = rating.coerceIn(1, 5)
        val payload = "{\"user_id\":\"$userId\",\"tmdb_id\":$tmdbId," +
            "\"media_type\":\"$mediaType\",\"rating\":$safeRating," +
            "\"review_text\":\"${clean(reviewText)}\"," +
            "\"user_name\":\"${clean(userName)}\"," +
            "\"updated_at\":\"${nowIso()}\"}"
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
                    ?: UserReview(tmdbId, mediaType, safeRating, clean(reviewText), userId = userId, userName = clean(userName))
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
     * All public reviews for one title, newest first — shown on the
     * detail screen under the user's own review. Guests read with the
     * anon key (RLS allows anyone to read reviews).
     */
    fun getReviewsForTitle(
        accessToken: String,
        tmdbId: Int,
        mediaType: String
    ): ReviewResult<List<ReviewRow>> {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/reviews" +
            "?tmdb_id=eq.$tmdbId&media_type=eq.$mediaType" +
            "&select=*&order=created_at.desc&limit=50"
        return try {
            client.newCall(
                reviewsRequest(publicToken(accessToken), url).get().build()
            ).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (response.code == 401) return ReviewResult.AuthExpired
                if (!response.isSuccessful) {
                    return if (isTableMissing(response.code, body)) {
                        ReviewResult.Error(TABLE_MISSING_MESSAGE)
                    } else {
                        ReviewResult.Error(
                            "Could not load reviews. Please try again."
                        )
                    }
                }
                val rows = try {
                    json.decodeFromString<List<ReviewRow>>(body)
                } catch (_: Exception) {
                    emptyList()
                }
                ReviewResult.Ok(rows)
            }
        } catch (_: Exception) {
            ReviewResult.Error("Could not load reviews. Check your connection.")
        }
    }

    /**
     * Deletes all of the user's reviews. Best-effort helper for account
     * deletion (runs before the auth user is deleted). Returns false on
     * failure — the caller ignores it and still deletes the account.
     * There is NO per-review delete in the app: reviews are final once
     * posted and can only disappear with the whole account.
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
