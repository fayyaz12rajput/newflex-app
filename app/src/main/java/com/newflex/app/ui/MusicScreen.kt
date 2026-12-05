package com.newflex.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Music, YouTube only, in the YouTube Music home-page format — built
 * natively inside New Flex (NOT the YT Music app, NOT a youtube.com/music
 * WebView embed). Sections in YT Music home order: Quick Picks, Charts,
 * Top in Pakistan, Top in India, New Releases, Top Channels, then
 * Moods & Genres (one horizontal row per genre). The Charts row mixes
 * the US, Pakistan, India and UK music charts together — no single
 * fixed query limits it, so Pakistani, Indian, Punjabi, English and
 * other songs all appear in the one list; the Pakistan and India rows
 * are those regions' own charts, and the Moods & Genres shelf starts
 * with Pakistani, Bollywood and Punjabi rows for browsing by category.
 * Every section is a stacked category section with a horizontal
 * scrolling row underneath — no chips, no single song list. All data comes
 * from the YouTube Data API (official artist channels); tapping a song
 * plays its audio only — no player UI, tap again to stop (patch 32);
 * tapping a channel circle opens that artist's channel page inside
 * the app, with all its videos and songs. No Spotify, iTunes or Apple
 * Music anywhere. No big headline at the top — the page starts
 * directly with the first section.
 *
 * Limit: the YouTube Data API has no YT Music home / personalized-feed
 * endpoint, so there are no "Made for you" mixes here. The sections are
 * built from the available endpoints (videos.list chart=mostPopular
 * videoCategoryId=10, search, channels, playlists) in YT Music's home
 * style; it is our own native screen, not a pixel copy of their UI.
 */
@Composable
fun MusicScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onArtistClick: (MusicArtist) -> Unit
) {
    val loading by viewModel.musicLoading.collectAsState()
    val topSongs by viewModel.topSongs.collectAsState()
    val topPakistan by viewModel.topPakistan.collectAsState()
    val topIndia by viewModel.topIndia.collectAsState()
    val newAlbums by viewModel.newAlbums.collectAsState()
    val artists by viewModel.musicArtists.collectAsState()
    val genreSections by viewModel.genreSections.collectAsState()
    val youtubeOn = viewModel.youtubeConfigured

    // Patch 32 — songs play AUDIO ONLY: tapping a song starts its
    // audio (no player UI); tapping it again stops it. The playing
    // state is shared (SongAudioPlayer) so every screen shows the
    // same song as playing.
    val playingKey by SongAudioPlayer.currentKey.collectAsState()
    val onPlaySong: (ReleaseItem) -> Unit = { item ->
        val key = item.youtubeKey
        if (key.isNullOrBlank()) {
            onItemClick(item)
        } else {
            SongAudioPlayer.toggle(key)
        }
    }

    val anythingShown = artists.isNotEmpty() || topSongs.isNotEmpty() ||
        topPakistan.isNotEmpty() || topIndia.isNotEmpty() ||
        newAlbums.isNotEmpty() || genreSections.any { it.second.isNotEmpty() }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (loading && !anythingShown) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        }
        if (!youtubeOn && !anythingShown && !loading) {
            item {
                EmptyState(
                    "Music is not set up yet — the YouTube key is missing. " +
                        "Songs will appear once the app is updated."
                )
            }
        }
        // Quick Picks — YT Music home's first shelf: compact song cards
        // from the current chart (no extra API call — same top-songs data).
        if (topSongs.isNotEmpty()) {
            item {
                QuickPicksSection(
                    items = topSongs.take(10),
                    onItemClick = onItemClick,
                    playingKey = playingKey,
                    onPlayClick = onPlaySong
                )
            }
        }
        // Ad 1 of 2 in the page body (patch 18): banner ads live
        // inside the body, scrolling with the content — never in
        // the header or footer.
        item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        if (topSongs.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Charts",
                    subtitle = "Top music videos on YouTube right now",
                    items = topSongs,
                    onItemClick = onItemClick,
                    playingKey = playingKey,
                    onPlayClick = onPlaySong
                )
            }
        }
        // Top in Pakistan — the Pakistan music chart (region PK), so
        // Pakistani songs show here instead of only English songs.
        if (topPakistan.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Top in Pakistan",
                    subtitle = "Top Pakistani songs on YouTube",
                    items = topPakistan,
                    onItemClick = onItemClick,
                    playingKey = playingKey,
                    onPlayClick = onPlaySong
                )
            }
        }
        // Top in India — the India music chart (region IN): Indian /
        // Bollywood songs.
        if (topIndia.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Top in India",
                    subtitle = "Top Indian and Bollywood songs on YouTube",
                    items = topIndia,
                    onItemClick = onItemClick,
                    playingKey = playingKey,
                    onPlayClick = onPlaySong
                )
            }
        }
        if (newAlbums.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "New Releases",
                    subtitle = "Fresh releases from top artists",
                    items = newAlbums,
                    onItemClick = onItemClick,
                    playingKey = playingKey,
                    onPlayClick = onPlaySong
                )
            }
            item {
                NativeAdBox(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        if (artists.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Top Channels",
                        subtitle = "Official artist channels on YouTube — tap to open their channel"
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        items(artists) { artist ->
                            MusicArtistCircleCard(
                                artist = artist,
                                onClick = { onArtistClick(artist) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        // Ad 2 of 2 in the page body (patch 18).
        item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        // Moods & Genres — YT Music home's genre shelf: one horizontal
        // row per genre, each with its own heading.
        if (genreSections.any { it.second.isNotEmpty() }) {
            item {
                SectionHeader(
                    title = "Moods & Genres",
                    subtitle = "Browse songs by mood and genre"
                )
            }
        }
        genreSections.forEach { (genre, songs) ->
            if (songs.isNotEmpty()) {
                item {
                    ReleaseRowSection(
                        title = genre,
                        subtitle = "Top $genre songs on YouTube",
                        items = songs,
                        onItemClick = onItemClick,
                        playingKey = playingKey,
                        onPlayClick = onPlaySong
                    )
                }
            }
        }
        if (!loading && !anythingShown && youtubeOn) {
            // Patch 33 — a failed load says so, with a Retry button,
            // instead of a bare line nobody can act on.
            item {
                LoadErrorCard(
                    message = "Could not load music. Check your connection and tap Retry.",
                    onRetry = { viewModel.loadMusic() }
                )
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

/**
 * Quick Picks — the YT Music home shelf: a horizontal row of compact
 * song cards (small thumbnail + title + artist). Tapping a card plays
 * the song in-app, exactly like tapping a poster in the other rows.
 */
@Composable
private fun QuickPicksSection(
    items: List<ReleaseItem>,
    onItemClick: (ReleaseItem) -> Unit,
    playingKey: String? = null,
    onPlayClick: ((ReleaseItem) -> Unit)? = null
) {
    if (items.isEmpty()) return
    Column {
        SectionHeader(
            title = "Quick Picks",
            subtitle = "Handpicked for you — tap to play"
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)
        ) {
            items(items) { item ->
                val playable = onPlayClick != null && !item.youtubeKey.isNullOrBlank()
                QuickPickCard(
                    item = item,
                    onClick = { if (playable) onPlayClick!!(item) else onItemClick(item) },
                    isPlaying = item.youtubeKey != null && item.youtubeKey == playingKey
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun QuickPickCard(item: ReleaseItem, onClick: () -> Unit, isPlaying: Boolean = false) {
    // Patch 32 — audio only: the card stays a card; a pause badge on
    // the thumbnail (and a cyan title) shows this song is playing.
    Row(
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NewFlexNavyLight)
            .clickable { onClick() }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop
            )
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = "Playing",
                        tint = NewFlexWhite,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = if (isPlaying) NewFlexCyan else NewFlexWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val artist = item.subtitle.ifBlank { item.releaseDate }
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    color = NewFlexMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
