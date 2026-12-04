package com.newflex.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan

/**
 * Music, YouTube only: vertically stacked category SECTIONS, each with
 * its heading and a HORIZONTAL scrolling row underneath — no chips, no
 * single song list. Sections in order: Top Artists, Top Songs, New
 * Releases, then one row per genre (Pop, Hip-Hop/Rap, Rock, R&B/Soul,
 * Dance, Electronic, Latin, Country, K-Pop). All data comes from the
 * YouTube Data API (official artist channels); tapping a song or an
 * artist's song plays it inside the app via the embedded YouTube
 * player. No Spotify, iTunes or Apple Music anywhere. No big headline
 * at the top — the page starts directly with the first section.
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
        if (topSongs.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Top Songs",
                    subtitle = "Most-played music videos on YouTube",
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
