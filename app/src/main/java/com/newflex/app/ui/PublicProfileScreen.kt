package com.newflex.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.data.ProfilesApi
import com.newflex.app.data.PublicProfile
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReviewDisplayItem
import com.newflex.app.data.ReviewHiding
import com.newflex.app.data.ReviewResult
import com.newflex.app.data.ReviewsApi
import com.newflex.app.data.TmdbApi
import com.newflex.app.data.shortUserId
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexGold
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A user's PUBLIC profile inside the app — opened by tapping a
 * reviewer's name/ID in a review or comment.
 *
 * Shows ONLY: photo, name, unique ID, country, bio, social icons,
 * review stats and their reviews. Phone and email are NEVER shown
 * here (privacy) — they stay visible only to the owner on their own
 * profile. Users who never saved a public profile fall back to the
 * name from their reviews plus a "profile not set up yet" note.
 */
@Composable
fun PublicProfileScreen(
    userId: String,
    accessToken: String?,
    meId: String?,
    onBack: () -> Unit,
    onOpenLink: (String) -> Unit,
    onMessageClick: (String, String) -> Unit,
    onLoginClick: () -> Unit,
    onReviewClick: (ReleaseKind, Int) -> Unit
) {
    val context = LocalContext.current
    val loggedIn = accessToken != null
    val isOwn = meId != null && meId == userId
    var profile by remember { mutableStateOf<PublicProfile?>(null) }
    var profileMissing by remember { mutableStateOf(false) }
    var reviews by remember { mutableStateOf<List<ReviewDisplayItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var fallbackName by remember { mutableStateOf("") }
    var reported by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        val prof = withContext(Dispatchers.IO) {
            ProfilesApi.getPublicProfile(accessToken ?: "", userId)
        }
        profile = prof
        profileMissing = prof == null
        val result = withContext(Dispatchers.IO) {
            ReviewsApi.getMyReviews(accessToken ?: "", userId)
        }
        if (result is ReviewResult.Ok) {
            fallbackName = result.value.firstOrNull()?.userName ?: ""
            val items = withContext(Dispatchers.IO) {
                result.value.map { review ->
                    val detail = try {
                        if (review.mediaType == "tv") TmdbApi.tvDetail(review.tmdbId)
                        else TmdbApi.movieDetail(review.tmdbId)
                    } catch (_: Exception) {
                        null
                    }
                    ReviewDisplayItem(
                        review = review,
                        title = detail?.displayTitle ?: "Title #${review.tmdbId}",
                        posterUrl = detail?.posterUrl()
                    )
                }
            }
            reviews = items
        }
        loading = false
    }

    // After reporting, show the thanks note briefly, then go back.
    LaunchedEffect(reported) {
        if (reported) {
            delay(1500)
            onBack()
        }
    }

    val displayName = profile?.name?.ifBlank { null }
        ?: fallbackName.ifBlank { "New Flex user" }
    val totalReviews = reviews.size
    val averageRating = if (reviews.isEmpty()) 0.0
    else reviews.sumOf { it.review.rating }.toDouble() / reviews.size
    val totalComments = reviews.count { it.review.reviewText.isNotBlank() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = "Profile",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (loading) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(48.dp),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = NewFlexCyan) }
            return@Column
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val avatarModel: Any? = profile?.avatarUrl?.ifBlank { null }
                    if (avatarModel != null) {
                        AsyncImage(
                            model = avatarModel,
                            contentDescription = "Profile photo",
                            modifier = Modifier.size(80.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .background(NewFlexViolet),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName.firstOrNull()?.uppercase() ?: "?",
                                color = NewFlexWhite,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = displayName,
                            color = NewFlexWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        // YouTube-channel style @handle — the NF- unique ID.
                        Text(
                            text = "@" + shortUserId(userId),
                            color = NewFlexCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = profile?.country?.ifBlank { "Country not set" }
                                ?: "Country not set",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                if (profileMissing) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "This user hasn't set up their public profile yet.",
                        color = NewFlexMuted,
                        fontSize = 13.sp
                    )
                } else if (!profile?.bio.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = profile?.bio ?: "", color = NewFlexWhite, fontSize = 14.sp)
                }
                val socials = listOf(
                    SocialPlatform.YOUTUBE to (profile?.youtubeUrl ?: ""),
                    SocialPlatform.FACEBOOK to (profile?.facebookUrl ?: ""),
                    SocialPlatform.INSTAGRAM to (profile?.instagramUrl ?: ""),
                    SocialPlatform.TIKTOK to (profile?.tiktokUrl ?: ""),
                    SocialPlatform.WEBSITE to (profile?.websiteUrl ?: "")
                )
                if (socials.any { it.second.isNotBlank() }) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SocialLinksRow(links = socials, onOpenLink = onOpenLink)
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        // Review stats (same three numbers as on the owner's own profile).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReviewStatBox(
                label = "Reviews",
                value = totalReviews.toString(),
                modifier = Modifier.weight(1f)
            )
            ReviewStatBox(
                label = "Avg. Rating",
                value = String.format("%.1f", averageRating),
                modifier = Modifier.weight(1f)
            )
            ReviewStatBox(
                label = "Comments",
                value = totalComments.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (isOwn) {
            Text(
                text = "This is your public profile — this is how other users see it.",
                color = NewFlexMuted,
                fontSize = 13.sp
            )
        } else if (!loggedIn) {
            OutlinedButton(
                onClick = onLoginClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Log In to Message", color = NewFlexCyan, fontWeight = FontWeight.Bold)
            }
        } else {
            Button(
                onClick = { onMessageClick(userId, displayName) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
            ) {
                Text(text = "Message", color = NewFlexWhite, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Reviews",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Star ratings and reviews $displayName gave on movies and shows.",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (reviews.isEmpty()) {
            Text(
                text = "$displayName hasn't reviewed anything yet.",
                color = NewFlexMuted,
                fontSize = 14.sp
            )
        } else {
            reviews.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onReviewClick(
                                if (item.review.mediaType == "tv") ReleaseKind.TV else ReleaseKind.MOVIE,
                                item.review.tmdbId
                            )
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.posterUrl != null) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.title,
                            modifier = Modifier
                                .size(48.dp, 72.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp, 72.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(NewFlexNavyLight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "?", color = NewFlexMuted, fontSize = 18.sp)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            color = NewFlexWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                            for (star in 1..5) {
                                Icon(
                                    imageVector = if (star <= item.review.rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = null,
                                    tint = if (star <= item.review.rating) NewFlexGold else NewFlexMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        if (item.review.reviewText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.review.reviewText,
                                color = NewFlexMuted,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.review.updatedAt.isNotBlank()) {
                            Text(
                                text = item.review.updatedAt.take(10),
                                color = NewFlexMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        // Report this profile (local only — hides it for this user).
        if (!isOwn) {
            if (reported) {
                Text(
                    text = "Thanks for reporting. This profile is hidden for you.",
                    color = NewFlexCyan,
                    fontSize = 14.sp
                )
            } else {
                OutlinedButton(
                    onClick = {
                        ReviewHiding.hideUser(context, userId)
                        reported = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Report Profile", color = NewFlexRed, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
