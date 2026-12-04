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
 * `email` and `last_seen` columns are legacy chat/presence fields:
 * chat and its Online/Offline presence were removed in v1.3 patch
 * (12), so the app no longer reads or writes them.
 * Social links live in the youtube_url, facebook_url, instagram_url,
 * tiktok_url and website_url columns (added by
 * supabase/profiles-social-columns.sql) and are written on every save.
 *
 * The app writes/updates the public row whenever the user saves their
 * profile. Users who never re-save have no public row — their public
 * profile falls back to the account name plus a
 * "profile not set up yet" note.
 */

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
    // Legacy chat field: the owner's Gmail. Chat was removed in
    // v1.3 patch (12), so the app no longer writes or shows it.
    // Never rendered on the public profile page. Blank when the
    // column (or the value) is missing.
    val email: String = "",
    // Legacy presence field: last time the app was in the foreground.
    // Chat presence was removed in v1.3 patch (12); the app no
    // longer writes or reads it.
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
            "\"greeting\":\"${clean(profile.greeting)}\"," +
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

}
