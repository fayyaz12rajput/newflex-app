package com.newflex.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun HomeScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onTrailerClick: (TrailerItem) -> Unit,
    onSeeAllTrailers: () -> Unit,
    onMoviesTab: () -> Unit,
    onTvTab: () -> Unit,
    onMusicTab: () -> Unit
) {
    val loading by viewModel.homeLoading.collectAsState()
    val trendingMovies by viewModel.trendingMovies.collectAsState()
    val nowPlaying by viewModel.nowPlaying.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val trendingTv by viewModel.trendingTv.collectAsState()
    val newAlbums by viewModel.newAlbums.collectAsState()
    val trailers by viewModel.trailers.collectAsState()
    val tmdbConfigured = viewModel.tmdbConfigured

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "New Flex",
                        color = NewFlexWhite,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "New releases, all in one place",
                        color = NewFlexMuted,
                        fontSize = 13.sp
                    )
                }
                IconButton(onClick = {
                    viewModel.loadHome()
                    viewModel.loadMusic()
                }) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        tint = NewFlexCyan
                    )
                }
            }
        }

        if (!tmdbConfigured) {
            item { ApiKeyNoticeCard() }
        }

        if (loading && trendingMovies.isEmpty() && newAlbums.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = NewFlexCyan)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "Loading new releases…", color = NewFlexMuted)
                }
            }
        }

        if (trendingMovies.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Trending Movies",
                    subtitle = "Most talked about this week",
                    items = trendingMovies,
                    onItemClick = onItemClick,
                    onSeeAll = onMoviesTab
                )
            }
        }
        if (trendingMovies.isNotEmpty()) {
            item {
                NativeAdBox(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        if (nowPlaying.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Now Playing",
                    subtitle = "In cinemas now",
                    items = nowPlaying,
                    onItemClick = onItemClick,
                    onSeeAll = onMoviesTab
                )
            }
        }
        if (upcoming.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Coming Soon",
                    subtitle = "Upcoming releases — new titles appear automatically",
                    items = upcoming,
                    onItemClick = onItemClick,
                    onSeeAll = onMoviesTab
                )
            }
        }
        if (trendingTv.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "Trending Dramas & TV",
                    subtitle = "Most talked about shows this week",
                    items = trendingTv,
                    onItemClick = onItemClick,
                    onSeeAll = onTvTab
                )
            }
        }
        if (trailers.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Latest Trailers",
                        subtitle = "Official trailers of trending titles",
                        onSeeAll = onSeeAllTrailers
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                    ) {
                        trailers.take(3).forEach { trailer ->
                            TrailerCard(item = trailer, onClick = { onTrailerClick(trailer) })
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        if (newAlbums.isNotEmpty()) {
            item {
                ReleaseRowSection(
                    title = "New Music",
                    subtitle = "Fresh album releases",
                    items = newAlbums,
                    onItemClick = onItemClick,
                    onSeeAll = onMusicTab
                )
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
