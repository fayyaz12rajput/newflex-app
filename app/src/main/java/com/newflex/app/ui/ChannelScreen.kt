package com.newflex.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.YouTubeApi
import com.newflex.app.data.YtChannel
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A YouTube channel's page, inside the app: the channel's photo, name,
 * subscriber count and description on top, then ALL of the channel's
 * videos, songs and audios (its uploads playlist, newest first).
 * Tapping one plays it inline, right there in the list, with the same
 * autoplay player as everywhere else — never the YouTube app or a
 * browser. Data: channels.list (1 unit) + playlistItems.list (1 unit);
 * playback itself needs no API key.
 */
@Composable
fun ChannelScreen(channelId: String, onBack: () -> Unit) {
    var channel by remember { mutableStateOf<YtChannel?>(null) }
    var uploads by remember { mutableStateOf<List<ReleaseItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableStateOf(0) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    val activity = LocalContext.current as? Activity

    // Tap a video/song to play it inline, right there in the list.
    val togglePlay: (ReleaseItem) -> Unit = { item ->
        val key = item.youtubeKey
        if (!key.isNullOrBlank()) {
            if (playingKey == key) {
                playingKey = null
            } else {
                playInlineWithInterstitial(activity) { playingKey = key }
            }
        }
    }

    LaunchedEffect(channelId, reloadNonce) {
        loading = true
        loadError = false
        val result = withContext(Dispatchers.IO) {
            val ch = YouTubeApi.getChannelDetail(channelId)
            val ups = if (ch != null) YouTubeApi.getChannelUploads(channelId) else emptyList()
            ch to ups
        }
        channel = result.first
        uploads = result.second
        loading = false
        if (result.first == null) loadError = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NewFlexNavy)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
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
                text = "Channel",
                color = NewFlexWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        when {
            loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = NewFlexCyan)
            }

            loadError || channel == null -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                EmptyState("Couldn't load this channel.")
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { reloadNonce++ },
                    colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                ) {
                    Text(text = "Retry", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                }
            }

            else -> {
                val ch = channel!!
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val avatarUrl = ch.snippet.thumbnails?.high?.url
                                ?: ch.snippet.thumbnails?.medium?.url
                                ?: ch.snippet.thumbnails?.default?.url
                            if (avatarUrl != null) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = ch.snippet.title,
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(CircleShape)
                                        .background(NewFlexViolet),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ch.snippet.title.firstOrNull()?.uppercase() ?: "?",
                                        color = NewFlexWhite,
                                        fontSize = 36.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = ch.snippet.title,
                                color = NewFlexWhite,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            val subscribers = formatSubscribers(ch.statistics?.subscriberCount)
                            if (subscribers.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = subscribers,
                                    color = NewFlexMuted,
                                    fontSize = 13.sp
                                )
                            }
                            if (ch.snippet.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = ch.snippet.description,
                                    color = NewFlexMuted,
                                    fontSize = 13.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    // Ad 1 of 2 in the page body (patch 18):
                    // banner ads live inside the body, scrolling with
                    // the content — never in the header or footer.
                    item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                    // The channel page leads with its releasing songs
                    // (the newest uploads, loaded by themselves) and
                    // then the rest of its videos, songs and audios —
                    // all from this channel only, nothing from outside.
                    val releasingSongs = uploads.take(10)
                    val moreVideos = uploads.drop(10)
                    item {
                        SectionHeader(
                            title = "Releasing songs",
                            subtitle = if (releasingSongs.isEmpty()) null else "${releasingSongs.size} newest"
                        )
                    }
                    if (uploads.isEmpty()) {
                        item { EmptyState("No videos on this channel yet.") }
                    } else {
                        items(releasingSongs, key = { it.id }) { item ->
                            ChannelVideoItem(
                                item = item,
                                isPlaying = !item.youtubeKey.isNullOrBlank() &&
                                    item.youtubeKey == playingKey,
                                onToggle = { togglePlay(item) }
                            )
                        }
                        if (moreVideos.isNotEmpty()) {
                            item {
                                SectionHeader(
                                    title = "More videos & songs",
                                    subtitle = "${moreVideos.size}"
                                )
                            }
                            items(moreVideos, key = { it.id }) { item ->
                                ChannelVideoItem(
                                    item = item,
                                    isPlaying = !item.youtubeKey.isNullOrBlank() &&
                                        item.youtubeKey == playingKey,
                                    onToggle = { togglePlay(item) }
                                )
                            }
                        }
                    }
                    // Ad 2 of 2 in the page body (patch 18).
                    item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

/** "1234567" -> "1.2M subscribers". */
private fun formatSubscribers(raw: String?): String {
    val count = raw?.toLongOrNull() ?: return ""
    return when {
        count >= 1_000_000_000 -> "%.1fB subscribers".format(count / 1_000_000_000.0)
        count >= 1_000_000 -> "%.1fM subscribers".format(count / 1_000_000.0)
        count >= 1_000 -> "%,d subscribers".format(count)
        count == 1L -> "1 subscriber"
        else -> "$count subscribers"
    }
}

/** One channel video/song: a row normally, the inline player when playing. */
@Composable
private fun ChannelVideoItem(
    item: ReleaseItem,
    isPlaying: Boolean,
    onToggle: () -> Unit
) {
    if (isPlaying) {
        InlineYouTubePlayer(
            videoKey = item.youtubeKey ?: "",
            appTitle = item.title,
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        SongRow(item = item, onClick = onToggle)
    }
}
