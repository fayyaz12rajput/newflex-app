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
 * Public profiles — Cloud Firestore collection `profiles` in the
 * "New Flex" Firebase project (new-flex-98d76), document id =
 * Firebase Auth uid. Fields:
 *   user_id, name, country, bio, avatar_url, greeting,
 *   updated_at, youtube_url, facebook_url, instagram_url,
 *   tiktok_url, website_url.
 * (The old table also had legacy email/last_seen columns, which
 * the app never wrote or showed — they are not in the Firestore
 * doc. Phone lives in the private `private_profiles` collection,
 * readable only by the owner — never public.)
 * Rules (firestore.rules): anyone can read; only the owner can
 * create/update their own doc.
 *
 * A public profile NEVER shows phone or email on the profile PAGE —
 * those stay visible only to the owner on their own profile.
 * Social links live in the youtube_url, facebook_url, instagram_url,
 * tiktok_url and website_url fields; the UI hides the social row
 * when all of them are blank.
 *
 * The app writes/updates the public row whenever the user saves their
 * profile. Users who never re-save have no public row — their public
 * profile falls back to the account name plus a
 * "profile not set up yet" note.
 */

data class PublicProfileRow(
    val userId: String = "",
    val name: String = "",
    val country: String = "",
    val bio: String = "",
    val avatarUrl: String = "",
    val greeting: String = "",
    val updatedAt: String = "",
    // Social links — fields of the Firestore profiles doc; the UI
    // hides the social row when all of them are blank.
    val youtubeUrl: String = "",
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val tiktokUrl: String = "",
    val websiteUrl: String = ""
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): PublicProfileRow {
            fun s(key: String): String = (data[key] as? String) ?: ""
            return PublicProfileRow(
                userId = s("user_id"),
                name = s("name"),
                country = s("country"),
                bio = s("bio"),
                avatarUrl = s("avatar_url"),
                greeting = s("greeting"),
                updatedAt = s("updated_at"),
                youtubeUrl = s("youtube_url"),
                facebookUrl = s("facebook_url"),
                instagramUrl = s("instagram_url"),
                tiktokUrl = s("tiktok_url"),
                websiteUrl = s("website_url")
            )
        }
    }
}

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
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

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
        instagramUrl = instagramUrl, tiktokUrl = tiktokUrl, websiteUrl = websiteUrl
        // email / lastSeen stay at their defaults ("", null): the
        // Firestore doc has no email/last_seen columns.
    )

    /** One public profile, or null when the user never saved one. */
    fun getPublicProfile(userId: String): PublicProfile? {
        return try {
            val doc = Tasks.await(
                db.collection("profiles").document(userId).get(),
                30, TimeUnit.SECONDS
            )
            val data = doc?.data ?: return null
            PublicProfileRow.fromMap(data).toPublicProfile()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Creates or updates the caller's public profile row, including the
     * social links. Best effort — returns false on failure; the profile
     * save in the app does not depend on it.
     */
    fun upsertPublicProfile(profile: PublicProfile): Boolean {
        val fields = hashMapOf<String, Any>(
            "user_id" to profile.userId,
            "name" to clean(profile.name),
            "country" to clean(profile.country),
            "bio" to clean(profile.bio),
            "avatar_url" to clean(profile.avatarUrl),
            "greeting" to clean(profile.greeting),
            "youtube_url" to clean(profile.youtubeUrl),
            "facebook_url" to clean(profile.facebookUrl),
            "instagram_url" to clean(profile.instagramUrl),
            "tiktok_url" to clean(profile.tiktokUrl),
            "website_url" to clean(profile.websiteUrl),
            "updated_at" to nowIso()
        )
        return try {
            Tasks.await(
                db.collection("profiles").document(profile.userId)
                    .set(fields, SetOptions.merge()),
                30, TimeUnit.SECONDS
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}
