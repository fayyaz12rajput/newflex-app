package com.newflex.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * New Releases, Top Artists, then Moods & Genres (one horizontal row per
 * genre). Every section is a stacked category section with a horizontal
 * scrolling row underneath — no chips, no single song list. All data comes
 * from the YouTube Data API (official artist channels); tapping a song or
 * an artist's song plays it inside the app via the embedded YouTube
 * player. No Spotify, iTunes or Apple Music anywhere. No big headline at
 * the top — the page starts directly with the first section.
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
    val newAlbums by viewModel.newAlbums.collectAsState()
    val artists by viewModel.musicArtists.collectAsState()
    val genreSections by viewModel.genreSections.collectAsState()
    val youtubeOn = viewModel.youtubeConfigured

    val anythingShown = artists.isNotEmpty() || topSongs.isNotEmpty() ||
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
                    onItemClick = onItemClick
                )
            }
        }
        if (topSongs.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Charts",
                    subtitle = "Top music videos on YouTube right now",
                    items = topSongs,
                    onItemClick = onItemClick
                )
            }
        }
        if (newAlbums.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "New Releases",
                    subtitle = "Fresh releases from top artists",
                    items = newAlbums,
                    onItemClick = onItemClick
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
                        title = "Top Artists",
                        subtitle = "Official artists on YouTube — tap to search their music"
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
                        onItemClick = onItemClick
                    )
                }
            }
        }
        if (!loading && !anythingShown && youtubeOn) {
            item { EmptyState("Could not load music. Check your connection and try again.") }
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
    onItemClick: (ReleaseItem) -> Unit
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
                QuickPickCard(item = item, onClick = { onItemClick(item) })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun QuickPickCard(item: ReleaseItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NewFlexNavyLight)
            .clickable { onClick() }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = item.posterUrl,
            contentDescription = item.title,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = NewFlexWhite,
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
