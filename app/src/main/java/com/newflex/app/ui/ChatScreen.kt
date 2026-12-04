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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.data.ChatMessage
import com.newflex.app.data.DEFAULT_GREETING
import com.newflex.app.data.MessagesApi
import com.newflex.app.data.ProfilesApi
import com.newflex.app.data.PublicProfile
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1:1 chat with another New Flex user (login required).
 *
 * The other user's greeting is the thread's first message: when the
 * conversation opens, the profile owner's greeting shows at the top as
 * a bubble from them (their small auto-reply bot). It is rendered from
 * their public profile rather than stored as a message row, because
 * chat rows can only be inserted by their own sender.
 *
 * New messages are polled every 5 seconds while the chat is open
 * (no Realtime SDK in this app). The header shows the other user's
 * photo, name, Gmail, country and Online/Offline presence (green/red
 * dot, from public.profiles.last_seen, refreshed about every 30 s).
 */
@Composable
fun ChatScreen(
    otherUserId: String,
    otherUserName: String,
    accessToken: String,
    meId: String,
    meName: String,
    onBack: () -> Unit
) {
    var greeting by remember { mutableStateOf<String?>(null) }
    var peerProfile by remember { mutableStateOf<PublicProfile?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun refreshMessages() {
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                MessagesApi.getConversation(accessToken, meId, otherUserId)
            }
            messages = fresh
        }
    }

    LaunchedEffect(otherUserId) {
        val prof = withContext(Dispatchers.IO) {
            ProfilesApi.getPublicProfile(accessToken, otherUserId)
        }
        peerProfile = prof
        greeting = prof?.greeting?.ifBlank { null } ?: DEFAULT_GREETING
        refreshMessages()
        loading = false
        // Poll for new messages while the chat is open, and refresh the
        // peer's profile (presence) about every 30 seconds.
        var ticks = 0
        while (true) {
            delay(5000)
            refreshMessages()
            ticks++
            if (ticks % 6 == 0) {
                val fresh = withContext(Dispatchers.IO) {
                    ProfilesApi.getPublicProfile(accessToken, otherUserId)
                }
                if (fresh != null) peerProfile = fresh
            }
        }
    }

    // Keep the latest message visible.
    LaunchedEffect(messages.size) {
        val total = messages.size + 1 // +1 for the greeting bubble
        if (total > 0) {
            listState.scrollToItem(total - 1)
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || sending) return
        input = ""
        sending = true
        sendError = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                MessagesApi.sendMessage(
                    accessToken, meId, meName, otherUserId, otherUserName, text
                )
            }
            sending = false
            if (!ok) {
                sendError = "Could not send. Check your connection and try again."
            } else {
                refreshMessages()
            }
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
            val peer = peerProfile
            val avatar = peer?.avatarUrl
            val email = peer?.email
            val country = peer?.country
            val online = ProfilesApi.isOnline(peer?.lastSeen)
            Box(modifier = Modifier.size(40.dp)) {
                if (!avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = "Profile photo",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(NewFlexViolet),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = otherUserName.firstOrNull()?.uppercase() ?: "?",
                            color = NewFlexWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                // Presence dot on the photo: green = Online, red = Offline.
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(if (online) Color(0xFF25D366) else Color(0xFFE53935))
                        .align(Alignment.BottomEnd)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = otherUserName,
                    color = NewFlexWhite,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!email.isNullOrBlank()) {
                    Text(
                        text = email,
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (online) Color(0xFF25D366) else Color(0xFFE53935))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = (if (online) "Online" else "Offline") +
                            (if (!country.isNullOrBlank()) " • $country" else ""),
                        color = if (online) Color(0xFF25D366) else NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (loading) {
            Box(
                modifier = Modifier.fillMaxSize().weight(1f),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = NewFlexCyan) }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The profile owner's greeting — the thread's first message.
                item {
                    ChatBubble(
                        text = greeting ?: DEFAULT_GREETING,
                        name = otherUserName,
                        time = null,
                        mine = false
                    )
                }
                items(messages) { message ->
                    ChatBubble(
                        text = message.body,
                        name = if (message.senderId == meId) "You" else message.senderName,
                        time = formatChatTime(message.createdAt),
                        mine = message.senderId == meId
                    )
                }
            }
        }

        if (sendError != null) {
            Text(
                text = sendError ?: "",
                color = NewFlexMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 1000) input = it; sendError = null },
                modifier = Modifier.weight(1f),
                placeholder = { Text(text = "Message $otherUserName…", color = NewFlexMuted) },
                singleLine = false,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = NewFlexWhite,
                    unfocusedTextColor = NewFlexWhite,
                    focusedBorderColor = NewFlexCyan,
                    unfocusedBorderColor = NewFlexMuted,
                    cursorColor = NewFlexCyan
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = { send() },
                enabled = !sending && input.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(NewFlexViolet)
            ) {
                Icon(
                    imageVector = Icons.Filled.Send,
                    contentDescription = "Send",
                    tint = NewFlexWhite
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun ChatBubble(text: String, name: String, time: String?, mine: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start
    ) {
        Text(
            text = name,
            color = NewFlexMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
        Box(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp, topEnd = 16.dp,
                        bottomStart = if (mine) 16.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 16.dp
                    )
                )
                .background(if (mine) NewFlexViolet else NewFlexNavyLight)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(text = text, color = NewFlexWhite, fontSize = 15.sp)
        }
        if (time != null) {
            Text(
                text = time,
                color = NewFlexMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/** "2026-12-04T07:00:00+00:00" -> "2026-12-04 07:00". */
private fun formatChatTime(iso: String): String {
    return if (iso.length >= 16) {
        iso.take(10) + " " + iso.substring(11, 16)
    } else {
        iso.take(10)
    }
}
