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
 * Public profiles — Supabase table `public.profiles` in the SAME project
 * as the app's auth (ptqabjgwahcomvvbftdk):
 *   user_id uuid primary key, name text, country text, bio text,
 *   avatar_url text, greeting text, updated_at timestamptz, plus
 *   youtube_url, facebook_url, instagram_url, tiktok_url, website_url,
 *   email text, last_seen timestamptz.
 * RLS: anyone can read; the owner can insert/update their own row.
 *
 * A public profile NEVER shows phone or email on the profile PAGE —
 * those stay visible only to the owner on their own profile. The
 * `email` column exists for 1:1 CHAT only: chat rows and thread headers
 * show the other user's Gmail (WhatsApp-style, instead of a phone
 * number), and the public profile page never renders it. `last_seen`
 * is the presence heartbeat: the app stamps it while it is open, and
 * a contact counts as Online when it is within the last ~2 minutes.
 * Social links live in the youtube_url, facebook_url, instagram_url,
 * tiktok_url and website_url columns (added by
 * supabase/profiles-social-columns.sql) and are written on every save.
 *
 * The app writes/updates the public row whenever the user saves their
 * profile. Users who never re-save have no public row — their public
 * profile falls back to the name from their reviews plus a
 * "profile not set up yet" note.
 */

/** Default greeting shown when a conversation starts (the profile's auto-reply). */
const val DEFAULT_GREETING = "Hi! Thanks for messaging me, I'll reply soon."

@Serializable
data class PublicProfileRow(
    @SerialName("user_id") val userId: String = "",
    val name: String = "",
    val country: String = "",
    val bio: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val greeting: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    // Social links — columns of public.profiles (see
    // supabase/profiles-social-columns.sql); the UI hides the social row
    // when all of them are blank.
    @SerialName("youtube_url") val youtubeUrl: String = "",
    @SerialName("facebook_url") val facebookUrl: String = "",
    @SerialName("instagram_url") val instagramUrl: String = "",
    @SerialName("tiktok_url") val tiktokUrl: String = "",
    @SerialName("website_url") val websiteUrl: String = "",
    // Chat only: the owner's Gmail, written at profile save so chat
    // rows/headers can show it. Never rendered on the public profile
    // page. Blank when the column (or the value) is missing.
    val email: String = "",
    // Presence: last time the app was in the foreground (nullable —
    // null/missing means Offline).
    @SerialName("last_seen") val lastSeen: String? = null
)

/** A public profile as the UI sees it. */
data class PublicProfile(
    val userId: String,
    val name: String,
    val country: String,
    val bio: String,
    val avatarUrl: String,
    val greeting: String,
    val updatedAt: String = "",
    val youtubeUrl: String = "",
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val tiktokUrl: String = "",
    val websiteUrl: String = "",
    val email: String = "",
    val lastSeen: String? = null
)

object ProfilesApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    private fun request(accessToken: String, url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("apikey", SupabaseAuth.anonKey)
            .addHeader("Authorization", "Bearer ${accessToken.ifBlank { SupabaseAuth.anonKey }}")
            .addHeader("Content-Type", "application/json")

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    private fun PublicProfileRow.toPublicProfile() = PublicProfile(
        userId = userId, name = name, country = country, bio = bio,
        avatarUrl = avatarUrl, greeting = greeting, updatedAt = updatedAt,
        youtubeUrl = youtubeUrl, facebookUrl = facebookUrl,
        instagramUrl = instagramUrl, tiktokUrl = tiktokUrl, websiteUrl = websiteUrl,
        email = email, lastSeen = lastSeen
    )

    /** One public profile, or null when the user never saved one. */
    fun getPublicProfile(accessToken: String, userId: String): PublicProfile? {
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/profiles" +
            "?user_id=eq.$userId&select=*&limit=1"
        return try {
            client.newCall(request(accessToken, url).get().build())
                .execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body?.string() ?: ""
                    val rows = try {
                        json.decodeFromString<List<PublicProfileRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    rows.firstOrNull()?.toPublicProfile()
                }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Creates or updates the caller's public profile row, including the
     * social links. Best effort — returns false on failure; the profile
     * save in the app does not depend on it.
     */
    fun upsertPublicProfile(accessToken: String, profile: PublicProfile): Boolean {
        val payload = "{\"user_id\":\"${profile.userId}\"," +
            "\"name\":\"${clean(profile.name)}\"," +
            "\"country\":\"${clean(profile.country)}\"," +
            "\"bio\":\"${clean(profile.bio)}\"," +
            "\"avatar_url\":\"${clean(profile.avatarUrl)}\"," +
            "\"greeting\":\"${clean(profile.greeting.ifBlank { DEFAULT_GREETING })}\"," +
            "\"youtube_url\":\"${clean(profile.youtubeUrl)}\"," +
            "\"facebook_url\":\"${clean(profile.facebookUrl)}\"," +
            "\"instagram_url\":\"${clean(profile.instagramUrl)}\"," +
            "\"tiktok_url\":\"${clean(profile.tiktokUrl)}\"," +
            "\"website_url\":\"${clean(profile.websiteUrl)}\"," +
            "\"updated_at\":\"${nowIso()}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/profiles" +
            "?on_conflict=user_id"
        return try {
            client.newCall(
                request(accessToken, url)
                    .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    /** Public profiles for several users in one call (inbox peer rows). */
    fun getPublicProfiles(accessToken: String, userIds: List<String>): List<PublicProfile> {
        val ids = userIds.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return emptyList()
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/profiles" +
            "?user_id=in.(${ids.joinToString(",")})&select=*"
        return try {
            client.newCall(request(accessToken, url).get().build())
                .execute().use { response ->
                    if (!response.isSuccessful) return emptyList()
                    val body = response.body?.string() ?: ""
                    val rows = try {
                        json.decodeFromString<List<PublicProfileRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    rows.map { it.toPublicProfile() }
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Presence heartbeat: stamps the caller's public profile row with
     * the current time (public.profiles.last_seen). Best effort — a
     * missing row/column or a network failure just leaves the user
     * Offline until the next tick.
     */
    fun touchLastSeen(accessToken: String, userId: String): Boolean {
        if (userId.isBlank()) return false
        val payload = "{\"user_id\":\"$userId\",\"last_seen\":\"${nowIso()}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/profiles?on_conflict=user_id"
        return try {
            client.newCall(
                request(accessToken, url)
                    .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes the owner's Gmail into their public profile row so 1:1
     * chat can show it (WhatsApp-style rows show Gmail, not a phone
     * number). Best effort and separate from upsertPublicProfile, so a
     * missing `email` column can never break a profile save. The
     * public profile PAGE never renders this field.
     */
    fun updateEmail(accessToken: String, userId: String, email: String): Boolean {
        if (userId.isBlank() || email.isBlank()) return false
        val payload = "{\"user_id\":\"$userId\",\"email\":\"${clean(email)}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/profiles?on_conflict=user_id"
        return try {
            client.newCall(
                request(accessToken, url)
                    .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Presence: Online when last_seen is within the last ~2 minutes,
     * otherwise Offline. A missing/null/unparseable value is Offline.
     * last_seen arrives as ISO-8601 ("2026-12-04T14:00:00+00:00", with
     * an optional ".SSS" and a "Z" or offset); several shapes are tried.
     */
    fun isOnline(lastSeen: String?): Boolean {
        val seen = parseIso(lastSeen) ?: return false
        return System.currentTimeMillis() - seen <= 2 * 60 * 1000L
    }

    private fun parseIso(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US)
                format.timeZone = TimeZone.getTimeZone("UTC")
                val date = format.parse(value.trim())
                if (date != null) return date.time
            } catch (_: Exception) {
                // Try the next shape.
            }
        }
        return null
    }
}
