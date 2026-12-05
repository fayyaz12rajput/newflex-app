package com.newflex.app.ui

import android.app.Activity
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.YouTubeApi.FullMovieResult
import com.newflex.app.data.ProviderInfo
import com.newflex.app.data.ReleaseKind
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexGold
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun DetailScreen(
    kind: ReleaseKind,
    id: String,
    viewModel: NewFlexViewModel,
    onBack: () -> Unit,
    onPersonClick: (Int) -> Unit,
    onImageClick: (String) -> Unit
) {
    val activity = LocalContext.current as? Activity
    val detail by viewModel.detail.collectAsState()

    // Official free full movie on YouTube (movies only). Null while
    // resolving; Found shows the "Watch Full Movie" button below.
    val fullMovie by viewModel.fullMovie.collectAsState()

    // Resolve the full movie once the detail (title + release year) loads.
    val detailItem = detail.item
    LaunchedEffect(detailItem?.id, kind) {
        if (kind == ReleaseKind.MOVIE && detailItem != null) {
            val numericId = detailItem.id.toIntOrNull()
            if (numericId != null) {
                viewModel.loadFullMovie(
                    numericId,
                    detailItem.title,
                    detailItem.releaseDate.take(4).ifBlank { null }
                )
            }
        }
    }

    // Inline player state: the tapped video plays right here in the
    // detail screen (banner for the trailer / full movie / music,
    // in place in the Videos rows) — no separate player screen, no
    // navigation away. Ads stay on: trailers/videos are gated by the
    // throttled rewarded ad, music by the throttled interstitial.
    var playingKey by remember { mutableStateOf<String?>(null) }
    var playingKind by remember { mutableStateOf("") }

    // Music songs/albums open directly on this screen and autoplay in
    // the banner — the song's own video id comes from the detail item.
    val musicKey = if (kind == ReleaseKind.MUSIC_SONG || kind == ReleaseKind.MUSIC_ALBUM) {
        detail.item?.youtubeKey
    } else {
        null
    }

    LaunchedEffect(kind, id) {
        viewModel.loadDetail(kind, id)
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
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
            }
        }

        if (detail.loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(64.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        } else if (detail.error != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EmptyState(detail.error ?: "Could not load this title.")
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.loadDetail(kind, id) },
                        colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                    ) {
                        Text(text = "Retry", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            val item = detail.item
            if (item != null) {
                item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                // The banner becomes the player, in place: a music song
                // autoplays here as soon as the detail loads; a trailer
                // or full movie plays here once its button is tapped.
                // The player is YouTube-watch style: video on top, its
                // title / channel / views below — no other text.
                val bannerKey = musicKey
                    ?: if (playingKind == "trailer" || playingKind == "full") playingKey else null
                val banner = item.backdropUrl ?: item.posterUrl
                if (bannerKey != null) {
                    // No .clip() on the player (patch 24): a rounded
                    // clip puts the WebView inside a Compose graphics
                    // layer, and Chromium's video surface cannot be
                    // composited out of that layer on this phone — it
                    // is one more way the picture goes black while
                    // the audio plays. The player is a black 16:9
                    // box already; square corners cost nothing.
                    InlineYouTubePlayer(
                        videoKey = bannerKey,
                        appTitle = item.title,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                } else if (banner != null) {
                    AsyncImage(
                        model = banner,
                        contentDescription = item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                // Ad 1 of 2 in the page body (patch 30b): moved up
                // here, right under the player, so it is visible
                // without scrolling — the old spot (after Photos)
                // was so far down the page that the detail screen
                // looked ad-free. Banner ads live inside the body,
                // scrolling with the content — never in the header
                // or footer.
                BannerAd(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = item.title,
                    color = NewFlexWhite,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = NewFlexMuted,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.rating != null) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = NewFlexGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = String.format("%.1f", item.rating),
                            color = NewFlexWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        item.ratingCount?.let { count ->
                            Text(
                                text = " ($count votes)",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                    }
                    if (item.releaseDate.isNotBlank()) {
                        Text(
                            text = item.releaseDate,
                            color = NewFlexMuted,
                            fontSize = 14.sp
                        )
                    }
                }
                if (item.genres.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item.genres.take(4).forEach { genre ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
                            ) {
                                Text(
                                    text = genre,
                                    color = NewFlexCyan,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
                if (item.overview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "About",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.overview,
                        color = NewFlexMuted,
                        fontSize = 14.sp
                    )
                }
                if (detail.trailer != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = {
                            detail.trailer?.let { trailer ->
                                if (playingKey == trailer.youtubeKey && playingKind == "trailer") {
                                    playingKey = null
                                    playingKind = ""
                                } else {
                                    playInlineWithRewarded(activity) {
                                        playingKey = trailer.youtubeKey
                                        playingKind = "trailer"
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = NewFlexWhite
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Watch Trailer", color = NewFlexWhite)
                    }
                }
                // Full movie (movies only): shown ONLY when an official,
                // free, embeddable full-length version was found on
                // YouTube. Nothing shows while resolving or when there is
                // none — no dead links, nothing fabricated. Most big new
                // releases are paid rentals on YouTube, so for those this
                // button simply never appears. Plays in-app (stream only,
                // no download, no re-hosting).
                if (kind == ReleaseKind.MOVIE) {
                    val found = fullMovie as? FullMovieResult.Found
                    if (found != null) {
                        val hours = found.durationSeconds / 3600
                        val minutes = (found.durationSeconds % 3600) / 60
                        val durationText = if (hours > 0) {
                            "$hours h ${minutes}m"
                        } else {
                            "$minutes min"
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (playingKey == found.youtubeKey && playingKind == "full") {
                                    playingKey = null
                                    playingKind = ""
                                } else {
                                    playingKey = found.youtubeKey
                                    playingKind = "full"
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = NewFlexRed)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = NewFlexWhite
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Watch Full Movie", color = NewFlexWhite)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Official full movie, free on YouTube • ${found.channelName} • $durationText",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                // Costing: budget and box-office revenue.
                if (detail.budget > 0 || detail.revenue > 0) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Costing",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (detail.budget > 0) {
                            Column {
                                Text(text = "Budget", color = NewFlexMuted, fontSize = 12.sp)
                                Text(
                                    text = formatMoney(detail.budget),
                                    color = NewFlexWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (detail.revenue > 0) {
                            Column {
                                Text(text = "Revenue", color = NewFlexMuted, fontSize = 12.sp)
                                Text(
                                    text = formatMoney(detail.revenue),
                                    color = NewFlexWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                // Cast: photos + names, tap to open the person's profile.
                if (detail.cast.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Top Cast",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(detail.cast) { member ->
                            Column(
                                modifier = Modifier
                                    .width(84.dp)
                                    .clickable { onPersonClick(member.id) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AsyncImage(
                                    model = member.profileUrl(),
                                    contentDescription = member.name,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = member.name,
                                    color = NewFlexWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!member.character.isNullOrBlank()) {
                                    Text(
                                        text = member.character ?: "",
                                        color = NewFlexMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                // Images gallery: backdrops + posters, tap to view large.
                if (detail.images.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Photos",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(detail.images) { imageUrl ->
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = "Photo",
                                modifier = Modifier
                                    .width(150.dp)
                                    .height(100.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onImageClick(imageUrl) },
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
                // All videos (not only the trailer), each playable in-app.
                if (detail.videos.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Videos",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    detail.videos.forEach { video ->
                        if (playingKey == video.key && playingKind == "video") {
                            InlineYouTubePlayer(
                                videoKey = video.key,
                                appTitle = video.name,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        playInlineWithRewarded(activity) {
                                            playingKey = video.key
                                            playingKind = "video"
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                            Card(
                                shape = CircleShape,
                                colors = CardDefaults.cardColors(containerColor = NewFlexViolet)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = NewFlexWhite,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .padding(6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = video.name,
                                    color = NewFlexWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = video.type,
                                    color = NewFlexMuted,
                                    fontSize = 12.sp
                                )
                            }
                            }
                        }
                    }
                }
                // Ad 2 of 2 in the page body (patch 18).
                Spacer(modifier = Modifier.height(20.dp))
                BannerAd(modifier = Modifier.padding(vertical = 8.dp))
                // Music items play in the banner above (autoplay) — there
                // is no "Open in Apple Music" button.
                if (detail.providers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Where to Watch",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Legal streaming options in your country",
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    detail.providers.forEach { provider ->
                        ProviderRow(provider = provider)
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
            }
        }
    }
}

/** Readable money: 190000000 -> $190M, 1200000000 -> $1.2B. */
private fun formatMoney(value: Long): String {
    return when {
        value >= 1_000_000_000 -> "$" + String.format("%.1f", value / 1_000_000_000.0) + "B"
        value >= 1_000_000 -> "$" + String.format("%.0f", value / 1_000_000.0) + "M"
        value >= 1_000 -> "$" + (value / 1_000) + "K"
        else -> "$$value"
    }
}

@Composable
private fun ProviderRow(provider: ProviderInfo) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Card(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            AsyncImage(
                model = provider.logoUrl,
                contentDescription = provider.name,
                modifier = Modifier.size(40.dp),
                contentScale = ContentScale.Crop
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = provider.name, color = NewFlexWhite, fontSize = 14.sp)
    }
}
