package com.newflex.app.ui

import androidx.compose.foundation.background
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
import com.newflex.app.data.ReviewHiding
import com.newflex.app.data.shortUserId
import com.newflex.app.ui.theme.NewFlexCyan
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
 * username in chat or anywhere a user is named.
 *
 * Shows ONLY: photo, name, unique ID, country, bio and social icons.
 * Phone and email are NEVER shown here (privacy) — they stay visible
 * only to the owner on their own profile. Users who never saved a
 * public profile get a "profile not set up yet" note.
 */
@Composable
fun PublicProfileScreen(
    userId: String,
    accessToken: String?,
    meId: String?,
    onBack: () -> Unit,
    onOpenLink: (String) -> Unit,
    onMessageClick: (String, String) -> Unit,
    onLoginClick: () -> Unit
) {
    val context = LocalContext.current
    val loggedIn = accessToken != null
    val isOwn = meId != null && meId == userId
    var profile by remember { mutableStateOf<PublicProfile?>(null) }
    var profileMissing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var reported by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        val prof = withContext(Dispatchers.IO) {
            ProfilesApi.getPublicProfile(accessToken ?: "", userId)
        }
        profile = prof
        profileMissing = prof == null
        loading = false
    }

    // After reporting, show the thanks note briefly, then go back.
    LaunchedEffect(reported) {
        if (reported) {
            delay(1500)
            onBack()
        }
    }

    val displayName = profile?.name?.ifBlank { null } ?: "New Flex user"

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
