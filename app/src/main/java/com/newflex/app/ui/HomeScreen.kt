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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Session-only "Later" flag for the Home update warning: set when the
 * user dismisses the dialog, reset when the app process restarts — so
 * the warning shows again on the next app start while an update is
 * pending. (The old per-version SharedPreferences dismiss is gone;
 * the warning must not be silenced for a whole release.)
 */
private var updateWarningDismissedThisStart = false

@Composable
fun HomeScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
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

    // Inline players: a tapped trailer / song plays right there, in
    // place — the card itself becomes the player (autoplay).
    val activity = LocalContext.current as? Activity
    var trailerPlayingKey by remember { mutableStateOf<String?>(null) }
    var musicPlayingKey by remember { mutableStateOf<String?>(null) }

    // Prominent update dialog on Home: when a newer version is found the
    // app warns on EVERY app start while the update is pending (forced
    // update). "Later" hides it only for this app start — it is NOT
    // remembered across starts; the next cold start shows it again.
    // 14 days after the new release was published the old version locks
    // instead (see AppUpdater.isPastGrace / UpdateLockScreen), so the
    // dialog also shows how many grace days are left.
    var updateDismissed by remember(updateInfo?.version) {
        mutableStateOf(updateWarningDismissedThisStart)
    }
    val graceDays = updateInfo?.let { AppUpdater.graceDaysLeft(it) }
    if (updateInfo != null && !updateDismissed) {
        AlertDialog(
            onDismissRequest = {
                updateWarningDismissedThisStart = true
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
                    text = "Download it now — no need to uninstall first, your account and data stay as they are." +
                        if (graceDays != null) {
                            " Please update within $graceDays day${if (graceDays == 1L) "" else "s"} — " +
                                "after that this old version stops working until you update."
                        } else {
                            ""
                        },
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
                    updateWarningDismissedThisStart = true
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
                        if (graceDays != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Please update within $graceDays day${if (graceDays == 1L) "" else "s"} — " +
                                    "after that this old version stops working until you update.",
                                color = NewFlexRed,
                                fontSize = 13.sp
                            )
                        }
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
        // No big headline here: the page starts directly with the first
        // section (Trending) under the top bar — no "New Flex" title, no
        // tagline, no refresh icon in a header row.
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
