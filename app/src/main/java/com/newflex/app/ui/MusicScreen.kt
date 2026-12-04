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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Music, Spotify-style: Top Artists as circular avatars, Top Songs list,
 * New Albums, Trending Albums and (when Spotify is connected) Featured
 * Playlists. With Spotify credentials the data comes from Spotify; without
 * them everything still works on the iTunes data.
 */
@Composable
fun MusicScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onArtistClick: (MusicArtist) -> Unit,
    onOpenLink: (String) -> Unit
) {
    val loading by viewModel.musicLoading.collectAsState()
    val topSongs by viewModel.topSongs.collectAsState()
    val newAlbums by viewModel.newAlbums.collectAsState()
    val topAlbums by viewModel.topAlbums.collectAsState()
    val artists by viewModel.musicArtists.collectAsState()
    val playlists by viewModel.featuredPlaylists.collectAsState()
    val spotifyOn = viewModel.spotifyConfigured

    // Genre categories: each chip shows its own songs (iTunes genre
    // search). "All" is the usual top-songs list.
    val selectedGenre by viewModel.musicGenre.collectAsState()
    val genreSongs by viewModel.genreSongs.collectAsState()
    val genreLoading by viewModel.genreLoading.collectAsState()
    val songsToShow = if (selectedGenre == "All") topSongs else genreSongs
    val songsTitle = if (selectedGenre == "All") "Top Songs Right Now" else "$selectedGenre Songs"
    val songsSubtitle = if (selectedGenre == "All") "Most-played songs" else "Top $selectedGenre songs"

    val totalCount = topSongs.size + newAlbums.size + topAlbums.size

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Music",
                    color = NewFlexWhite,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (spotifyOn) {
                        "Top artists, songs and albums — powered by Spotify"
                    } else {
                        "Top artists, songs and albums — $totalCount songs & albums"
                    },
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
            }
        }
        // Genre category chips.
        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                items(viewModel.musicGenres) { genre ->
                    val selected = genre == selectedGenre
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.loadMusicGenre(genre) },
                        label = { Text(text = genre, color = if (selected) NewFlexNavyLight else NewFlexWhite) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NewFlexCyan,
                            containerColor = NewFlexNavyLight
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        if (loading && topSongs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        }
        if (artists.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Top Artists",
                        subtitle = "Tap an artist to search their music"
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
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
        if (songsToShow.isNotEmpty()) {
            item {
                SectionHeader(
                    title = songsTitle,
                    subtitle = songsSubtitle
                )
            }
            itemsIndexed(songsToShow) { index, song ->
                SongRow(item = song, onClick = { onItemClick(song) })
                if (index == 4) {
                    NativeAdBox(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        if (selectedGenre != "All" && genreLoading && genreSongs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        }
        if (selectedGenre != "All" && !genreLoading && genreSongs.isEmpty()) {
            item { EmptyState("No $selectedGenre songs found right now.") }
        }
        if (newAlbums.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "New Album Releases",
                    subtitle = "Fresh albums, updated automatically",
                    items = newAlbums,
                    onItemClick = onItemClick
                )
            }
        }
        if (topAlbums.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Trending Albums",
                    subtitle = "Most-played albums right now",
                    items = topAlbums,
                    onItemClick = onItemClick
                )
            }
        }
        if (playlists.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Featured Playlists",
                        subtitle = "Picked by Spotify editors"
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                    ) {
                        items(playlists) { playlist ->
                            ReleasePosterCard(
                                item = playlist,
                                onClick = {
                                    playlist.externalUrl?.let { onOpenLink(it) }
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        if (!loading && topSongs.isEmpty() && newAlbums.isEmpty() && topAlbums.isEmpty()) {
            item { EmptyState("Could not load music. Check your connection and try again.") }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
