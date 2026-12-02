package com.newflex.app.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexGold
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexWhite

enum class BrowseTab { MOVIES, TV, MUSIC }

@Composable
fun BrowseScreen(
    tab: BrowseTab,
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit
) {
    when (tab) {
        BrowseTab.MOVIES -> {
            LaunchedEffect(Unit) { viewModel.loadMovies() }
            val loading by viewModel.moviesLoading.collectAsState()
            val popular by viewModel.popularMovies.collectAsState()
            val topRated by viewModel.topRatedMovies.collectAsState()
            val nowPlaying by viewModel.nowPlaying.collectAsState()
            val upcoming by viewModel.upcoming.collectAsState()
            BrowseContent(
                title = "Movies",
                subtitle = "New, popular and upcoming films",
                loading = loading,
                tmdbConfigured = viewModel.tmdbConfigured,
                sections = listOf(
                    "Now Playing" to nowPlaying,
                    "Popular Movies" to popular,
                    "Top Rated" to topRated,
                    "Coming Soon" to upcoming
                ),
                onItemClick = onItemClick
            )
        }
        BrowseTab.TV -> {
            LaunchedEffect(Unit) { viewModel.loadTv() }
            val loading by viewModel.tvLoading.collectAsState()
            val airing by viewModel.airingToday.collectAsState()
            val popular by viewModel.popularTv.collectAsState()
            val topRated by viewModel.topRatedTv.collectAsState()
            val trending by viewModel.trendingTv.collectAsState()
            BrowseContent(
                title = "Dramas & TV Shows",
                subtitle = "New episodes and trending series",
                loading = loading,
                tmdbConfigured = viewModel.tmdbConfigured,
                sections = listOf(
                    "Airing Today" to airing,
                    "Trending Shows" to trending,
                    "Popular Shows" to popular,
                    "Top Rated" to topRated
                ),
                onItemClick = onItemClick
            )
        }
        BrowseTab.MUSIC -> {
            LaunchedEffect(Unit) { viewModel.loadMusic() }
            val loading by viewModel.musicLoading.collectAsState()
            val topSongs by viewModel.topSongs.collectAsState()
            val newAlbums by viewModel.newAlbums.collectAsState()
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
                            text = "New songs and albums — no key needed",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                if (loading && topSongs.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) { CircularProgressIndicator(color = NewFlexCyan) }
                    }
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
                if (topSongs.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Top Songs Right Now",
                            subtitle = "Most-played songs"
                        )
                    }
                    itemsIndexed(topSongs) { index, song ->
                        SongRow(item = song, onClick = { onItemClick(song) })
                        if (index == 4) {
                            NativeAdBox(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        }
                    }
                }
                if (!loading && topSongs.isEmpty() && newAlbums.isEmpty()) {
                    item { EmptyState("Could not load music. Check your connection and try again.") }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun BrowseContent(
    title: String,
    subtitle: String,
    loading: Boolean,
    tmdbConfigured: Boolean,
    sections: List<Pair<String, List<ReleaseItem>>>,
    onItemClick: (ReleaseItem) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = title,
                    color = NewFlexWhite,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = subtitle, color = NewFlexMuted, fontSize = 13.sp)
            }
        }
        if (!tmdbConfigured) {
            item { ApiKeyNoticeCard() }
        }
        if (loading && sections.all { it.second.isEmpty() }) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        }
        sections.forEach { (sectionTitle, items) ->
            if (items.isNotEmpty()) {
                item {
                    ReleaseRowSection(
                        title = sectionTitle,
                        items = items,
                        onItemClick = onItemClick
                    )
                }
            }
        }
        if (!loading && tmdbConfigured && sections.all { it.second.isEmpty() }) {
            item { EmptyState("Nothing here yet. Check your connection and try again.") }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun SongRow(item: ReleaseItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Card(
            modifier = Modifier.size(56.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier.size(56.dp),
                contentScale = ContentScale.Crop
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = NewFlexWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                color = NewFlexMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.releaseDate.isNotBlank()) {
                Text(text = item.releaseDate, color = NewFlexMuted, fontSize = 11.sp)
            }
        }
        if (item.rating != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = NewFlexGold,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = String.format("%.1f", item.rating),
                    color = NewFlexWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TrailersScreen(
    viewModel: NewFlexViewModel,
    onTrailerClick: (TrailerItem) -> Unit
) {
    val trailers by viewModel.trailers.collectAsState()
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Videos & Trailers",
                    color = NewFlexWhite,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Official trailers of trending movies and shows",
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
            }
        }
        if (!viewModel.tmdbConfigured) {
            item { ApiKeyNoticeCard() }
        }
        if (trailers.isEmpty()) {
            item { EmptyState("No trailers yet. Add your free TMDB key to see trailers here.") }
        }
        items(trailers) { trailer ->
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                TrailerCard(item = trailer, onClick = { onTrailerClick(trailer) })
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
