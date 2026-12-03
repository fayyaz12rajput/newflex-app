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
data class FlexUser(val email: String, val country: String, val name: String = "")

sealed class AuthResult {
    data class Success(val user: FlexUser, val accessToken: String, val refreshToken: String) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

object SupabaseAuth {
    private const val SUPABASE_URL = "https://ptqabjgwahcomvvbftdk.supabase.co"
    private const val SUPABASE_ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InB0cWFiamd3YWhjb212dmJmdGRrIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU4NDkxNDksImV4cCI6MjExMTQyNTE0OX0.sJsnEDpWVgvKhXK839YztlqF6wLmU5TbaFktoZ2UiFQ"

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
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
            val meta = userObj["user_metadata"]?.jsonObject
            val country = meta?.get("country")?.jsonPrimitive?.content ?: ""
            val name = meta?.get("name")?.jsonPrimitive?.content ?: ""
            FlexUser(email = email, country = country, name = name)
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
            client.newCall(request).execute().use { response ->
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
            AuthResult.Error("Network error: ${e.message ?: "could not reach the server"}. Please check your connection.")
        }
    }

    fun signIn(email: String, password: String): AuthResult {
        val payload = """{"email":"${email.trim()}","password":"$password"}"""
        val request = baseRequest("/auth/v1/token?grant_type=password")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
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
            AuthResult.Error("Network error: ${e.message ?: "could not reach the server"}. Please check your connection.")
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
     * Updates the logged-in user's profile (name and country, stored in
     * Supabase user_metadata). Returns null on success, or an error message.
     */
    fun updateProfile(accessToken: String, name: String, country: String): String? {
        val cleanName = name.trim().replace("\"", "").replace("\\", "")
        val cleanCountry = country.replace("\"", "").replace("\\", "")
        val payload = """{"data":{"name":"$cleanName","country":"$cleanCountry"}}"""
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
            .apply()
    }

    /** Updates only the stored profile fields (name/country), keeping tokens. */
    fun updateUser(context: Context, user: FlexUser) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_COUNTRY, user.country)
            .putString(KEY_NAME, user.name)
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
