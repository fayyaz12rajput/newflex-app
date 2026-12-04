package com.newflex.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.data.Conversation
import com.newflex.app.data.MessagesApi
import com.newflex.app.data.ProfilesApi
import com.newflex.app.data.PublicProfile
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Chat inbox — WhatsApp-style: one row per person the user has chatted
 * with, latest message first. Each row shows the other user's photo on
 * the side, their account NAME on top, their GMAIL below the name
 * (instead of a phone number), the last message + time, and a green/red
 * presence dot on the photo (green = Online, seen in the last ~2 min;
 * red = Offline). Tapping a row reopens the 1:1 thread.
 *
 * All conversations persist in public.messages, so every conversation
 * stays in this list (the fetch window covers all of them). Polls every
 * 10 seconds while open (no Realtime SDK in this app).
 */
@Composable
fun InboxScreen(
    accessToken: String,
    meId: String,
    onBack: () -> Unit,
    onConversationClick: (String, String) -> Unit
) {
    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var peerProfiles by remember { mutableStateOf<Map<String, PublicProfile>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(meId) {
        while (true) {
            val list = withContext(Dispatchers.IO) {
                MessagesApi.getConversations(accessToken, meId)
            }
            conversations = list
            if (list.isNotEmpty()) {
                val profiles = withContext(Dispatchers.IO) {
                    ProfilesApi.getPublicProfiles(accessToken, list.map { it.peerId })
                }
                peerProfiles = profiles.associateBy { it.userId }
            }
            loading = false
            delay(10000)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = "Messages",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (loading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = NewFlexCyan) }
        } else if (conversations.isEmpty()) {
            Text(
                text = "No messages yet. Open someone's profile and tap Message to start a chat.",
                color = NewFlexMuted,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(conversations) { convo ->
                    val peer = peerProfiles[convo.peerId]
                    val avatar = peer?.avatarUrl
                    val email = peer?.email
                    val online = ProfilesApi.isOnline(peer?.lastSeen)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onConversationClick(convo.peerId, convo.peerName) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(48.dp)) {
                            if (!avatar.isNullOrBlank()) {
                                AsyncImage(
                                    model = avatar,
                                    contentDescription = "Profile photo",
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(NewFlexViolet),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = convo.peerName.firstOrNull()?.uppercase() ?: "?",
                                        color = NewFlexWhite,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            // Presence dot on the photo: green = Online,
                            // red = Offline.
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (online) Color(0xFF25D366) else Color(0xFFE53935)
                                    )
                                    .align(Alignment.BottomEnd)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = convo.peerName,
                                    color = NewFlexWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatInboxTime(convo.lastCreatedAt),
                                    color = NewFlexMuted,
                                    fontSize = 11.sp
                                )
                            }
                            if (!email.isNullOrBlank()) {
                                Text(
                                    text = email,
                                    color = NewFlexMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = (if (convo.lastSenderId == meId) "You: " else "") + convo.lastBody,
                                color = NewFlexMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "2026-12-04T07:00:00+00:00" -> "07:00" when today, else "2026-12-04". */
private fun formatInboxTime(iso: String): String {
    if (iso.length < 16) return iso.take(10)
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())
    return if (iso.take(10) == today) iso.substring(11, 16) else iso.take(10)
}
