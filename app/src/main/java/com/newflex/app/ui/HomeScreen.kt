package com.newflex.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.AppUpdateInfo
import com.newflex.app.data.AppUpdater
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun HomeScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onTrailerClick: (TrailerItem) -> Unit,
    onSeeAllTrailers: () -> Unit,
    onMoviesTab: () -> Unit,
    onTvTab: () -> Unit,
    onMusicTab: () -> Unit,
    onPersonClick: (Int) -> Unit,
    updateInfo: AppUpdateInfo? = null,
    updateBlocked: Boolean = false,
    onUpdateClick: () -> Unit = {}
) {
    val loading by viewModel.homeLoading.collectAsState()
    val trendingMovies by viewModel.trendingMovies.collectAsState()
    val nowPlaying by viewModel.nowPlaying.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val trendingTv by viewModel.trendingTv.collectAsState()
    val newAlbums by viewModel.newAlbums.collectAsState()
    val trailers by viewModel.trailers.collectAsState()
    val allMovies by viewModel.allMovies.collectAsState()
    val homeGenres by viewModel.homeGenres.collectAsState()
    val topPeople by viewModel.topPeople.collectAsState()
    val tmdbConfigured = viewModel.tmdbConfigured

    // Prominent update dialog on Home: when a newer version is found the
    // app checks on start and asks right here. "Later" dismisses it for
    // this version (the Account screen still shows the update card).
    val context = LocalContext.current
    var updateDismissed by remember(updateInfo?.version) {
        mutableStateOf(
            updateInfo?.let { AppUpdater.isUpdateDismissed(context, it.version) } ?: true
        )
    }
    if (updateInfo != null && !updateDismissed) {
        AlertDialog(
            onDismissRequest = {
                AppUpdater.dismissUpdate(context, updateInfo.version)
                updateDismissed = true
            },
            title = {
                Text(
                    text = "New update v${updateInfo.version} is available",
                    color = NewFlexWhite,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Download it now — no need to uninstall first, your account and data stay as they are.",
                    color = NewFlexMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        updateDismissed = true
                        onUpdateClick()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                ) {
                    Text(text = "Update", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    AppUpdater.dismissUpdate(context, updateInfo.version)
                    updateDismissed = true
                }) {
                    Text(text = "Later", color = NewFlexCyan)
                }
            }
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (updateInfo != null) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "New version ${updateInfo.version} available",
                            color = NewFlexWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap Update to download and install it — no need to uninstall first.",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                        if (updateBlocked) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Allow \"Install unknown apps\" for New Flex in system settings, then tap Update again.",
                                color = NewFlexRed,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onUpdateClick,
                            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                        ) {
                            Text(
                                text = "Update to ${updateInfo.version}",
                                color = NewFlexWhite,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        trailers.take(3).forEach { trailer ->
                            TrailerCard(item = trailer, onClick = { onTrailerClick(trailer) })
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        // Genre rows: Action, Comedy, Drama, Romance, Horror, Thriller, Sci-Fi, Animation.
        homeGenres.forEach { (genreTitle, genreItems) ->
            if (genreItems.isNotEmpty()) {
                item {
                    ReleaseRowSection(
                        title = genreTitle,
                        items = genreItems,
                        onItemClick = onItemClick,
                        onSeeAll = onMoviesTab
                    )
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
        // 200+ movies in one vertical grid (3 columns).
        if (allMovies.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "All Movies",
                    subtitle = "${allMovies.size} movies — popular, top rated, trending and more",
                    onSeeAll = onMoviesTab
                )
            }
            items(allMovies.chunked(3)) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { item ->
                        ReleasePosterGridCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        // Top 10 stars at the very bottom.
        if (topPeople.isNotEmpty()) {
            item {
                PersonCircleRow(
                    title = "Top 10 Stars",
                    subtitle = "Most popular actors right now — tap to see their profile",
                    people = topPeople,
                    onPersonClick = onPersonClick
                )
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
