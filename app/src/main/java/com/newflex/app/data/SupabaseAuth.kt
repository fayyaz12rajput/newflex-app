package com.newflex.app.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * New Flex account — Supabase Auth (GoTrue REST), same project as RAJYAZ.
 * The Supabase anon key is a public client key by design (safe to ship in the app).
 * Email confirmation is OFF in this project, so sign-up returns a session at once.
 *
 * Forgot password: the app cannot email an auto-generated password itself
 * (that needs a mail server plus the Supabase service key, which must never
 * ship inside an app). The secure equivalent is used instead: Supabase emails
 * a password-reset link to the user's Gmail; they open the link, set a new
 * password, then log in with it. A Change Password option is also on the
 * Account screen for logged-in users.
 */
/**
 * A New Flex user. Profile fields live in Supabase user_metadata
 * (name, country, phone, bio, avatar_url, youtube_url, facebook_url,
 * instagram_url, tiktok_url, website_url, greeting). Email is the
 * account identity and cannot be changed from the app.
 */
data class FlexUser(
    val email: String,
    val country: String,
    val name: String = "",
    val id: String = "",
    val avatarUrl: String = "",
    val youtubeUrl: String = "",
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val phone: String = "",
    val bio: String = "",
    val tiktokUrl: String = "",
    val websiteUrl: String = "",
    /** Profile greeting, stored on the account (chat was removed, so it is no longer shown anywhere). */
    val greeting: String = ""
)

sealed class AuthResult {
    data class Success(val user: FlexUser, val accessToken: String, val refreshToken: String) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

object SupabaseAuth {
    private const val SUPABASE_URL = "https://ptqabjgwahcomvvbftdk.supabase.co"
    private const val SUPABASE_ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InB0cWFiamd3YWhjb212dmJmdGRrIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU4NDkxNDksImV4cCI6MjExMTQyNTE0OX0.sJsnEDpWVgvKhXK839YztlqF6wLmU5TbaFktoZ2UiFQ"

    /** The Supabase REST base URL (shared by the app's APIs). */
    val restBaseUrl: String get() = SUPABASE_URL

    /** The public anon key (shared by the app's APIs). */
    val anonKey: String get() = SUPABASE_ANON_KEY

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    private fun baseRequest(path: String): Request.Builder =
        Request.Builder()
            .url("$SUPABASE_URL$path")
            .addHeader("apikey", SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer $SUPABASE_ANON_KEY")
            .addHeader("Content-Type", "application/json")

    private fun userRequest(accessToken: String, path: String): Request.Builder =
        Request.Builder()
            .url("$SUPABASE_URL$path")
            .addHeader("apikey", SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")

    private fun parseUser(body: String): FlexUser? {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val userObj = root["user"]?.jsonObject ?: root
            val email = userObj["email"]?.jsonPrimitive?.content ?: ""
            if (email.isBlank()) return null
            val id = userObj["id"]?.jsonPrimitive?.content ?: ""
            val meta = userObj["user_metadata"]?.jsonObject
            val country = meta?.get("country")?.jsonPrimitive?.content ?: ""
            val name = meta?.get("name")?.jsonPrimitive?.content ?: ""
            val avatarUrl = meta?.get("avatar_url")?.jsonPrimitive?.content ?: ""
            val youtubeUrl = meta?.get("youtube_url")?.jsonPrimitive?.content ?: ""
            val facebookUrl = meta?.get("facebook_url")?.jsonPrimitive?.content ?: ""
            val instagramUrl = meta?.get("instagram_url")?.jsonPrimitive?.content ?: ""
            val phone = meta?.get("phone")?.jsonPrimitive?.content ?: ""
            val bio = meta?.get("bio")?.jsonPrimitive?.content ?: ""
            val tiktokUrl = meta?.get("tiktok_url")?.jsonPrimitive?.content ?: ""
            val websiteUrl = meta?.get("website_url")?.jsonPrimitive?.content ?: ""
            val greeting = meta?.get("greeting")?.jsonPrimitive?.content ?: ""
            FlexUser(
                email = email, country = country, name = name, id = id,
                avatarUrl = avatarUrl, youtubeUrl = youtubeUrl,
                facebookUrl = facebookUrl, instagramUrl = instagramUrl,
                phone = phone, bio = bio, tiktokUrl = tiktokUrl,
                websiteUrl = websiteUrl, greeting = greeting
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTokens(body: String): Pair<String, String> {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val access = root["access_token"]?.jsonPrimitive?.content ?: ""
            val refresh = root["refresh_token"]?.jsonPrimitive?.content ?: ""
            access to refresh
        } catch (_: Exception) {
            "" to ""
        }
    }

    private fun errorMessage(body: String, fallback: String): String {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            root["msg"]?.jsonPrimitive?.content
                ?: root["message"]?.jsonPrimitive?.content
                ?: root["error_description"]?.jsonPrimitive?.content
                ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    /**
     * Runs a network call, retrying transient connection failures.
     * On slow mobile data the first attempt can fail while the
     * server is fine — a retry (or two) is often enough. Only
     * IOExceptions are retried (an HTTP error is an answer, not a
     * retry). Auth calls run on Dispatchers.IO, so the short sleep
     * between attempts never blocks the UI.
     */
    private fun <T> withRetry(attempts: Int = 3, block: () -> T): T {
        var lastError: java.io.IOException? = null
        repeat(attempts) { attempt ->
            try {
                return block()
            } catch (e: java.io.IOException) {
                lastError = e
                if (attempt < attempts - 1) Thread.sleep(1000L * (attempt + 1))
            }
        }
        throw lastError ?: java.io.IOException("Network error")
    }

    /**
     * Plain-language network error. A failed connect usually means the
     * phone's network cannot reach Supabase — not a wrong password —
     * so the message says to try Wi-Fi or another network.
     */
    private fun networkErrorMessage(e: Exception): String {
        val detail = e.message ?: "could not reach the server"
        return if (detail.contains("Failed to connect", ignoreCase = true)) {
            "Network error: could not reach the server ($detail). " +
                "Please try Wi-Fi or another network, then try again."
        } else {
            "Network error: $detail. Please check your connection."
        }
    }

    fun signUp(email: String, password: String, country: String, name: String = ""): AuthResult {
        val cleanEmail = email.trim()
        val cleanCountry = country.replace("\"", "").replace("\\", "")
        val cleanName = name.trim().replace("\"", "").replace("\\", "")
        val payload = """
            {"email":"$cleanEmail","password":"$password",
             "data":{"country":"$cleanCountry","name":"$cleanName"}}
        """.trimIndent()
        val request = baseRequest("/auth/v1/signup")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            withRetry { client.newCall(request).execute() }.use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return AuthResult.Error(errorMessage(body, "Sign up failed. Please try again."))
                }
                val (access, refresh) = parseTokens(body)
                val user = parseUser(body)
                    ?: return AuthResult.Error("Could not read your account. Please try logging in.")
                if (access.isEmpty()) {
                    // Email confirmation may still be required in some projects.
                    return AuthResult.Error("Account created. Please check your email to confirm, then log in.")
                }
                AuthResult.Success(user, access, refresh)
            }
        } catch (e: Exception) {
            AuthResult.Error(networkErrorMessage(e))
        }
    }

    fun signIn(email: String, password: String): AuthResult {
        val payload = """{"email":"${email.trim()}","password":"$password"}"""
        val request = baseRequest("/auth/v1/token?grant_type=password")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            withRetry { client.newCall(request).execute() }.use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val msg = errorMessage(body, "Login failed. Please check your email and password.")
                    val friendly = if (msg.contains("Invalid login credentials", true)) {
                        "Invalid email or password. Please try again."
                    } else {
                        msg
                    }
                    return AuthResult.Error(friendly)
                }
                val (access, refresh) = parseTokens(body)
                val user = parseUser(body)
                    ?: return AuthResult.Error("Could not read your account. Please try again.")
                AuthResult.Success(user, access, refresh)
            }
        } catch (e: Exception) {
            AuthResult.Error(networkErrorMessage(e))
        }
    }

    /**
     * Refreshes an expired access token with the saved refresh token
     * (GoTrue: POST /auth/v1/token?grant_type=refresh_token). Supabase
     * access tokens expire after 1 hour — without this call a user who
     * closes and reopens the app later is silently logged out. Returns
     * fresh tokens (the refresh token is rotated, so save both).
     */
    fun refreshSession(refreshToken: String): AuthResult {
        val payload = """{"refresh_token":"$refreshToken"}"""
        val request = baseRequest("/auth/v1/token?grant_type=refresh_token")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            withRetry { client.newCall(request).execute() }.use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return AuthResult.Error(
                        errorMessage(body, "Your session expired. Please log in again.")
                    )
                }
                val (access, refresh) = parseTokens(body)
                val user = parseUser(body)
                    ?: return AuthResult.Error("Could not read your account. Please log in again.")
                if (access.isEmpty()) {
                    return AuthResult.Error("Your session expired. Please log in again.")
                }
                AuthResult.Success(user, access, refresh)
            }
        } catch (e: Exception) {
            AuthResult.Error(networkErrorMessage(e))
        }
    }

    /**
     * True when a JWT access token's `exp` claim is in the past.
     * Unparseable tokens return false (validated by the server instead).
     */
    fun isJwtExpired(token: String): Boolean {
        return try {
            val parts = token.split(".")
            if (parts.size < 2) return false
            val decoded = android.util.Base64.decode(
                parts[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP
            )
            val exp = json.parseToJsonElement(String(decoded, Charsets.UTF_8))
                .jsonObject["exp"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: return false
            exp * 1000L <= System.currentTimeMillis()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Permanently deletes the logged-in user's Supabase account
     * (DELETE /auth/v1/user with the user's token). Returns null on
     * success, or an error message to show.
     */
    fun deleteAccount(accessToken: String): String? {
        val request = userRequest(accessToken, "/auth/v1/user").delete().build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    errorMessage(body, "Could not delete your account. Please try again or email us at mfayyazrajput1@gmail.com.")
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            "Network error: ${e.message ?: "could not reach the server"}. Please check your connection."
        }
    }

    /**
     * Sends Supabase's password-reset link to the user's Gmail.
     * Returns null on success, or an error message to show.
     */
    fun sendPasswordReset(email: String): String? {
        val payload = """{"email":"${email.trim()}"}"""
        val request = baseRequest("/auth/v1/recover")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    errorMessage(body, "Could not send the reset link. Please try again.")
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            "Network error: ${e.message ?: "could not reach the server"}. Please check your connection."
        }
    }

    /**
     * Updates the logged-in user's profile (name, country, phone, bio,
     * avatar URL and social links, stored in Supabase user_metadata).
     * Fields default to "" (cleared) when not supplied. Returns null on
     * success, or an error message.
     */
    fun updateProfile(
        accessToken: String,
        name: String,
        country: String,
        avatarUrl: String = "",
        youtubeUrl: String = "",
        facebookUrl: String = "",
        instagramUrl: String = "",
        phone: String = "",
        bio: String = "",
        tiktokUrl: String = "",
        websiteUrl: String = "",
        greeting: String = ""
    ): String? {
        val clean: (String) -> String = { it.trim().replace("\"", "").replace("\\", "") }
        val payload = "{\"data\":{\"name\":\"" + clean(name) + "\",\"country\":\"" + clean(country) + "\",\"avatar_url\":\"" + clean(avatarUrl) + "\",\"youtube_url\":\"" + clean(youtubeUrl) + "\",\"facebook_url\":\"" + clean(facebookUrl) + "\",\"instagram_url\":\"" + clean(instagramUrl) + "\",\"phone\":\"" + clean(phone) + "\",\"bio\":\"" + clean(bio) + "\",\"tiktok_url\":\"" + clean(tiktokUrl) + "\",\"website_url\":\"" + clean(websiteUrl) + "\",\"greeting\":\"" + clean(greeting) + "\"}}"
        val request = userRequest(accessToken, "/auth/v1/user")
            .put(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    errorMessage(body, "Could not save your profile. Please log in again and try.")
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            "Network error: ${e.message ?: "could not reach the server"}. Please check your connection."
        }
    }

    /**
     * Uploads a JPEG avatar to Supabase Storage bucket "avatars" (public).
     * The file path is "<user id or sanitised email>/avatar-<epoch>.jpg".
     * Returns the public URL on success, or null on failure. The bucket must
     * exist in the Supabase dashboard with a policy that lets a logged-in
     * user upload their own files.
     */
    fun uploadAvatar(accessToken: String, userId: String, email: String, bytes: ByteArray): String? {
        val safeId = userId.ifBlank { email }.replace(Regex("[^A-Za-z0-9_@.-]"), "_")
        val path = "$safeId/avatar-${System.currentTimeMillis()}.jpg"
        val request = Request.Builder()
            .url("$SUPABASE_URL/storage/v1/object/avatars/$path")
            .addHeader("apikey", SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "image/jpeg")
            .post(bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null
                else "$SUPABASE_URL/storage/v1/object/public/avatars/$path"
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Changes the password of the logged-in user (uses the saved access token).
     * Returns null on success, or an error message to show.
     */
    fun changePassword(accessToken: String, newPassword: String): String? {
        val payload = """{"password":"$newPassword"}"""
        val request = userRequest(accessToken, "/auth/v1/user")
            .put(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    errorMessage(body, "Could not change your password. Please log in again and try.")
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            "Network error: ${e.message ?: "could not reach the server"}. Please check your connection."
        }
    }

    fun getUser(accessToken: String): FlexUser? {
        val request = userRequest(accessToken, "/auth/v1/user").get().build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                parseUser(response.body?.string() ?: "")
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** Session kept in plain SharedPreferences (no DataStore dependency). */
object AuthSession {
    private const val PREFS = "newflex_auth"
    private const val KEY_ACCESS = "access_token"
    private const val KEY_REFRESH = "refresh_token"
    private const val KEY_EMAIL = "email"
    private const val KEY_COUNTRY = "country"
    private const val KEY_NAME = "name"
    private const val KEY_AVATAR = "avatar_url"
    private const val KEY_YOUTUBE = "youtube_url"
    private const val KEY_FACEBOOK = "facebook_url"
    private const val KEY_INSTAGRAM = "instagram_url"
    private const val KEY_PHONE = "phone"
    private const val KEY_BIO = "bio"
    private const val KEY_TIKTOK = "tiktok_url"
    private const val KEY_WEBSITE = "website_url"
    private const val KEY_GREETING = "greeting"

    data class SavedSession(
        val accessToken: String,
        val refreshToken: String,
        val email: String,
        val country: String
    )

    fun save(context: Context, user: FlexUser, accessToken: String, refreshToken: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACCESS, accessToken)
            .putString(KEY_REFRESH, refreshToken)
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_COUNTRY, user.country)
            .putString(KEY_NAME, user.name)
            .putString(KEY_AVATAR, user.avatarUrl)
            .putString(KEY_YOUTUBE, user.youtubeUrl)
            .putString(KEY_FACEBOOK, user.facebookUrl)
            .putString(KEY_INSTAGRAM, user.instagramUrl)
            .putString(KEY_PHONE, user.phone)
            .putString(KEY_BIO, user.bio)
            .putString(KEY_TIKTOK, user.tiktokUrl)
            .putString(KEY_WEBSITE, user.websiteUrl)
            .putString(KEY_GREETING, user.greeting)
            .apply()
    }

    /** Updates only the stored profile fields (name/country/avatar/links/phone/bio), keeping tokens. */
    fun updateUser(context: Context, user: FlexUser) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_COUNTRY, user.country)
            .putString(KEY_NAME, user.name)
            .putString(KEY_AVATAR, user.avatarUrl)
            .putString(KEY_YOUTUBE, user.youtubeUrl)
            .putString(KEY_FACEBOOK, user.facebookUrl)
            .putString(KEY_INSTAGRAM, user.instagramUrl)
            .putString(KEY_PHONE, user.phone)
            .putString(KEY_BIO, user.bio)
            .putString(KEY_TIKTOK, user.tiktokUrl)
            .putString(KEY_WEBSITE, user.websiteUrl)
            .putString(KEY_GREETING, user.greeting)
            .apply()
    }

    fun load(context: Context): SavedSession? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        if (access.isBlank()) return null
        return SavedSession(
            accessToken = access,
            refreshToken = prefs.getString(KEY_REFRESH, "") ?: "",
            email = prefs.getString(KEY_EMAIL, "") ?: "",
            country = prefs.getString(KEY_COUNTRY, "") ?: ""
        )
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
