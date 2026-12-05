package com.newflex.app.data

import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * New Flex account — Firebase Auth + Cloud Firestore, project
 * "New Flex" (new-flex-98d76). This replaced the previous backend's
 * auth in v1.4 patch (26): the phone's network cannot reach the old
 * backend at all (TCP connect fails), while Google/Firebase
 * endpoints work — so accounts now live in Firebase. FRESH base:
 * no old data was migrated; every user signs up fresh here, and
 * the old password is not needed. The old project itself is
 * untouched (still alive on the server); the app simply no longer
 * uses it.
 *
 * Profile fields live in Firestore collection `profiles`
 * (document id = Firebase Auth uid): user_id, name, country, bio,
 * avatar_url, greeting, youtube_url, facebook_url, instagram_url,
 * tiktok_url, website_url, updated_at — the same fields the app
 * used to write to the old backend's public.profiles table. Phone
 * is private: it lives in `private_profiles/{uid}` (owner-only
 * reads), never in the public profile. Email is the account
 * identity and cannot be changed from the app.
 *
 * Forgot password: Firebase emails a password-reset link to the
 * user's Gmail (Firebase's own reset page); they open the link,
 * set a new password, then log in with it. A Change Password
 * option is also on the Account screen for logged-in users.
 *
 * Sessions: the Firebase SDK persists the signed-in user itself
 * and refreshes its token automatically — no access/refresh token
 * is stored in the app any more (the old token session is gone).
 */
/**
 * A New Flex user. Profile fields live in Firestore (see above).
 * Email is the account identity and cannot be changed from the app.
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
    data class Success(val user: FlexUser) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

object FlexAuth {
    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    private val storage: FirebaseStorage get() = FirebaseStorage.getInstance()

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    /** Unwraps Tasks.await's ExecutionException to the real cause. */
    private fun rootCause(e: Exception): Throwable {
        var t: Throwable = e
        while (t is ExecutionException && t.cause != null) t = t.cause!!
        return t
    }

    /**
     * Runs a Firebase call, retrying transient network failures.
     * On slow mobile data the first attempt can fail while the
     * server is fine — a retry (or two) is often enough. Only
     * network failures are retried (an auth error is an answer,
     * not a retry). Auth calls run on Dispatchers.IO, so the short
     * sleep between attempts never blocks the UI.
     */
    private fun <T> withRetry(attempts: Int = 3, block: () -> T): T {
        var lastError: Exception? = null
        repeat(attempts) { attempt ->
            try {
                return block()
            } catch (e: Exception) {
                val t = rootCause(e)
                if (t is FirebaseNetworkException || t is java.io.IOException) {
                    lastError = e
                    if (attempt < attempts - 1) Thread.sleep(1000L * (attempt + 1))
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: Exception("Network error")
    }

    /** Plain-language error for auth failures. */
    private fun friendlyError(e: Exception): String {
        val t = rootCause(e)
        val msg = t.message ?: ""
        return when {
            t is FirebaseAuthRecentLoginRequiredException ->
                "For security, please log in again and then try."
            t is FirebaseAuthUserCollisionException ->
                "An account with this email already exists. Try logging in instead."
            t is FirebaseAuthWeakPasswordException ->
                "Password must be at least 6 characters."
            t is FirebaseAuthInvalidCredentialsException ||
                t is FirebaseAuthInvalidUserException ||
                msg.contains("INVALID_LOGIN_CREDENTIALS", true) ||
                msg.contains("INVALID_CREDENTIAL", true) ||
                msg.contains("INVALID_EMAIL", true) ||
                msg.contains("INVALID_PASSWORD", true) ||
                msg.contains("USER_NOT_FOUND", true) ->
                "Invalid email or password. Please try again."
            t is FirebaseNetworkException || msg.contains("network", true) ->
                "Network error: could not reach the server. " +
                    "Please try Wi-Fi or another network, then try again."
            t is java.util.concurrent.TimeoutException ->
                "Network error: the server took too long to reply. Please try again."
            else -> "Something went wrong. Please try again."
        }
    }

    private fun profileDoc(uid: String) = db.collection("profiles").document(uid)
    private fun privateDoc(uid: String) = db.collection("private_profiles").document(uid)

    /** Phone number, stored privately (owner-only) — never public. */
    private fun loadPhone(uid: String): String {
        return try {
            val doc = Tasks.await(privateDoc(uid).get(), 30, TimeUnit.SECONDS)
            (doc?.data?.get("phone") as? String) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Builds the app's user from the Firebase Auth user plus the
     * Firestore profile row. Never null when the Auth user exists
     * (a missing profile row just means blank profile fields).
     */
    private fun loadUser(
        uid: String,
        email: String,
        displayName: String?,
        photoUrl: String?
    ): FlexUser {
        val data = try {
            val doc = Tasks.await(profileDoc(uid).get(), 30, TimeUnit.SECONDS)
            doc?.data ?: emptyMap<String, Any?>()
        } catch (_: Exception) {
            emptyMap<String, Any?>()
        }
        fun s(key: String): String = (data[key] as? String) ?: ""
        return FlexUser(
            email = email, country = s("country"),
            name = s("name").ifBlank { displayName ?: "" },
            id = uid,
            avatarUrl = s("avatar_url").ifBlank { photoUrl ?: "" },
            youtubeUrl = s("youtube_url"), facebookUrl = s("facebook_url"),
            instagramUrl = s("instagram_url"), phone = loadPhone(uid),
            bio = s("bio"), tiktokUrl = s("tiktok_url"),
            websiteUrl = s("website_url"), greeting = s("greeting")
        )
    }

    fun signUp(email: String, password: String, country: String, name: String = ""): AuthResult {
        val cleanEmail = email.trim()
        val cleanCountry = country.replace("\"", "").replace("\\", "")
        val cleanName = name.trim().replace("\"", "").replace("\\", "")
        return try {
            val result = withRetry {
                Tasks.await(
                    auth.createUserWithEmailAndPassword(cleanEmail, password),
                    60, TimeUnit.SECONDS
                )
            }
            val fbUser = result.user
                ?: return AuthResult.Error("Could not create your account. Please try again.")
            // Display name on the Auth user (best effort).
            try {
                Tasks.await(
                    fbUser.updateProfile(
                        UserProfileChangeRequest.Builder()
                            .setDisplayName(cleanName).build()
                    ),
                    30, TimeUnit.SECONDS
                )
            } catch (_: Exception) {
                // Non-fatal — the Firestore row below is the profile.
            }
            // Create the Firestore profile row (same fields as the old
            // public.profiles table). Best effort — the account itself
            // already exists even if this write fails.
            try {
                val fields = hashMapOf<String, Any>(
                    "user_id" to fbUser.uid,
                    "name" to cleanName,
                    "country" to cleanCountry,
                    "bio" to "",
                    "avatar_url" to "",
                    "greeting" to "",
                    "youtube_url" to "",
                    "facebook_url" to "",
                    "instagram_url" to "",
                    "tiktok_url" to "",
                    "website_url" to "",
                    "updated_at" to nowIso()
                )
                Tasks.await(profileDoc(fbUser.uid).set(fields), 30, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // The account exists; the profile row can be created
                // on the first profile save instead.
            }
            AuthResult.Success(loadUser(fbUser.uid, cleanEmail, cleanName, null))
        } catch (e: Exception) {
            AuthResult.Error(friendlyError(e))
        }
    }

    fun signIn(email: String, password: String): AuthResult {
        return try {
            val result = withRetry {
                Tasks.await(
                    auth.signInWithEmailAndPassword(email.trim(), password),
                    60, TimeUnit.SECONDS
                )
            }
            val fbUser = result.user
                ?: return AuthResult.Error("Could not read your account. Please try again.")
            AuthResult.Success(
                loadUser(
                    fbUser.uid,
                    fbUser.email ?: email.trim(),
                    fbUser.displayName,
                    fbUser.photoUrl?.toString()
                )
            )
        } catch (e: Exception) {
            AuthResult.Error(friendlyError(e))
        }
    }

    /**
     * The currently signed-in user, if any. The Firebase SDK
     * persists the session itself and refreshes its token, so this
     * is what keeps the login alive across app restarts. A reload
     * failure (offline) still returns the cached user.
     */
    fun getCurrentUser(): FlexUser? {
        val fbUser = auth.currentUser ?: return null
        return try {
            try {
                Tasks.await(fbUser.reload(), 30, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // Offline — use the cached user below.
            }
            val current = auth.currentUser ?: return null
            loadUser(
                current.uid,
                current.email ?: "",
                current.displayName,
                current.photoUrl?.toString()
            )
        } catch (_: Exception) {
            null
        }
    }

    fun signOut() {
        auth.signOut()
    }

    /**
     * Sends Firebase's password-reset link to the user's Gmail.
     * Returns null on success, or an error message to show.
     */
    fun sendPasswordReset(email: String): String? {
        return try {
            withRetry {
                Tasks.await(auth.sendPasswordResetEmail(email.trim()), 60, TimeUnit.SECONDS)
            }
            null
        } catch (e: Exception) {
            friendlyError(e)
        }
    }

    /**
     * Updates the logged-in user's profile: display name and photo
     * on the Auth user, and the full profile row in Firestore.
     * Fields default to "" (cleared) when not supplied. Returns
     * null on success, or an error message.
     */
    fun updateProfile(
        userId: String,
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
        val fbUser = auth.currentUser ?: return "Please log in again and try."
        return try {
            // Display name + photo on the Auth user (best effort).
            try {
                val request = UserProfileChangeRequest.Builder()
                    .setDisplayName(clean(name))
                    .apply {
                        if (avatarUrl.isNotBlank()) {
                            setPhotoUri(android.net.Uri.parse(avatarUrl))
                        }
                    }
                    .build()
                Tasks.await(fbUser.updateProfile(request), 30, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // Non-fatal — the Firestore row below is the profile.
            }
            val fields = hashMapOf<String, Any>(
                "user_id" to userId,
                "name" to clean(name),
                "country" to clean(country),
                "bio" to clean(bio),
                "avatar_url" to clean(avatarUrl),
                "greeting" to clean(greeting),
                "youtube_url" to clean(youtubeUrl),
                "facebook_url" to clean(facebookUrl),
                "instagram_url" to clean(instagramUrl),
                "tiktok_url" to clean(tiktokUrl),
                "website_url" to clean(websiteUrl),
                "updated_at" to nowIso()
            )
            Tasks.await(profileDoc(userId).set(fields, SetOptions.merge()), 30, TimeUnit.SECONDS)
            // Phone is private — its own owner-only document.
            Tasks.await(
                privateDoc(userId).set(mapOf("phone" to clean(phone)), SetOptions.merge()),
                30, TimeUnit.SECONDS
            )
            null
        } catch (e: Exception) {
            friendlyError(e)
        }
    }

    /**
     * Uploads a JPEG avatar to Firebase Storage (folder "avatars",
     * public read). The file path is
     * "<user id or sanitised email>/avatar-<epoch>.jpg".
     * Returns the download URL on success, or null on failure.
     * Storage must be enabled in the Firebase console.
     */
    fun uploadAvatar(userId: String, email: String, bytes: ByteArray): String? {
        val safeId = userId.ifBlank { email }.replace(Regex("[^A-Za-z0-9_@.-]"), "_")
        val path = "avatars/$safeId/avatar-${System.currentTimeMillis()}.jpg"
        return try {
            val ref = storage.reference.child(path)
            withRetry { Tasks.await(ref.putBytes(bytes), 60, TimeUnit.SECONDS) }
            Tasks.await(ref.downloadUrl, 30, TimeUnit.SECONDS)?.toString()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Changes the password of the logged-in user. Returns null on
     * success, or an error message to show. Firebase may ask the
     * user to log in again first if the session is old.
     */
    fun changePassword(newPassword: String): String? {
        val fbUser = auth.currentUser ?: return "Please log in again and try."
        return try {
            Tasks.await(fbUser.updatePassword(newPassword), 60, TimeUnit.SECONDS)
            null
        } catch (e: Exception) {
            friendlyError(e)
        }
    }

    /**
     * Permanently deletes the logged-in user's Firebase account and
     * their profile rows. Returns null on success, or an error
     * message to show.
     */
    fun deleteAccount(): String? {
        val fbUser = auth.currentUser ?: return "Please log in again and try."
        return try {
            try {
                Tasks.await(profileDoc(fbUser.uid).delete(), 30, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // Best effort — the account delete below is what matters.
            }
            try {
                Tasks.await(privateDoc(fbUser.uid).delete(), 30, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // Best effort.
            }
            Tasks.await(fbUser.delete(), 30, TimeUnit.SECONDS)
            null
        } catch (e: Exception) {
            friendlyError(e)
        }
    }
}
