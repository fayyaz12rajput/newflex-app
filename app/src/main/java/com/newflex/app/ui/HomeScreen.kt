package com.newflex.app.ui

import android.app.Activity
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexWhite

// Updates come through Google Play — the app never downloads or installs
// APKs itself, so there is no update check or update dialog here
// (patch 22, Play Store setup).

@Composable
fun HomeScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onSeeAllTrailers: () -> Unit,
    onMoviesTab: () -> Unit,
    onTvTab: () -> Unit,
    onMusicTab: () -> Unit,
    onPersonClick: (Int) -> Unit
) {
    val loading by viewModel.homeLoading.collectAsState()
    val homeCoreReady by viewModel.homeCoreReady.collectAsState()
    val homeError by viewModel.homeError.collectAsState()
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

    // Inline players: a tapped trailer / song plays right there, in
    // place — the card itself becomes the player (autoplay).
    val activity = LocalContext.current as? Activity
    var trailerPlayingKey by remember { mutableStateOf<String?>(null) }
    var musicPlayingKey by remember { mutableStateOf<String?>(null) }

    // Patch 33 — "TMDB_API_KEY_MISSING" is a setup notice, not a load
    // failure: the ApiKeyNoticeCard below covers it, so it never
    // reaches the error card as raw text.
    val loadError = homeError?.takeIf { it != "TMDB_API_KEY_MISSING" }

    // Home only paints once the whole core set (trending movies, TV,
    // trailers, new music) is ready — before that it is just the
    // loading spinner. Without this gate the fast YouTube music list
    // painted on its own while the TMDB lists were still loading, so
    // opening the app showed a random music video instead of the
    // home page (patch 25).
    if (!homeCoreReady) {
        if (loadError != null) {
            // Patch 33 — a finished-but-failed load shows the error
            // card with Retry instead of spinning forever.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                LoadErrorCard(
                    message = loadError,
                    onRetry = { viewModel.loadHome() }
                )
            }
            return
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = NewFlexCyan)
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Loading new releases…", color = NewFlexMuted)
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        // No big headline here: the page starts directly with the first
        // section (Trending) under the top bar — no "New Flex" title, no
        // tagline, no refresh icon in a header row.
        if (!tmdbConfigured) {
            item { ApiKeyNoticeCard() }
        }

        // Patch 33 — a failed load says so, with a Retry button,
        // instead of leaving a black page.
        if (loadError != null) {
            item {
                LoadErrorCard(
                    message = loadError,
                    onRetry = { viewModel.loadHome() }
                )
            }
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
        // Ad 1 of 2 in the page body (patch 18): banner ads live
        // inside the body, scrolling with the content — never in
        // the header or footer.
        item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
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
                            TrailerCard(
                                item = trailer,
                                onClick = {
                                    if (trailerPlayingKey == trailer.youtubeKey) {
                                        trailerPlayingKey = null
                                    } else {
                                        playInlineWithRewarded(activity) {
                                            trailerPlayingKey = trailer.youtubeKey
                                        }
                                    }
                                },
                                isPlaying = trailer.youtubeKey == trailerPlayingKey
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        // Ad 2 of 2 in the page body (patch 18).
        item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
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
                    subtitle = "Fresh releases on YouTube",
                    items = newAlbums,
                    onItemClick = onItemClick,
                    onSeeAll = onMusicTab,
                    playingKey = musicPlayingKey,
                    onPlayClick = { item ->
                        val key = item.youtubeKey
                        if (key.isNullOrBlank()) {
                            onItemClick(item)
                        } else if (musicPlayingKey == key) {
                            musicPlayingKey = null
                        } else {
                            playInlineWithInterstitial(activity) { musicPlayingKey = key }
                        }
                    }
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
        // While the slow sections (All Movies extra pages, genre rows,
        // Top 10 Stars) are still loading, say so at the bottom instead
        // of leaving a dead empty area below the sections that already
        // loaded (New Music loads fast from YouTube while the TMDB
        // extra pages are still being fetched one after another).
        if (loading) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = NewFlexCyan)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "Loading more releases…", color = NewFlexMuted)
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
