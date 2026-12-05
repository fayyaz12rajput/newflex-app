package com.newflex.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ReleaseItem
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
    onItemClick: (ReleaseItem) -> Unit,
    onPersonClick: (Int) -> Unit = {},
    onArtistClick: (MusicArtist) -> Unit = {}
) {
    when (tab) {
        BrowseTab.MOVIES -> {
            LaunchedEffect(Unit) { viewModel.loadMovies() }
            val loading by viewModel.moviesLoading.collectAsState()
            val sections by viewModel.movieSections.collectAsState()
            BrowseContent(
                loading = loading,
                tmdbConfigured = viewModel.tmdbConfigured,
                sections = sections,
                onItemClick = onItemClick,
                onRetry = { viewModel.loadMovies() }
            )
        }
        BrowseTab.TV -> {
            LaunchedEffect(Unit) { viewModel.loadTv() }
            val loading by viewModel.tvLoading.collectAsState()
            val sections by viewModel.tvSections.collectAsState()
            val topPeople by viewModel.topPeople.collectAsState()
            BrowseContent(
                loading = loading,
                tmdbConfigured = viewModel.tmdbConfigured,
                sections = sections,
                onItemClick = onItemClick,
                onRetry = { viewModel.loadTv() },
                footer = {
                    PersonCircleRow(
                        title = "Top TV Stars",
                        subtitle = "Most popular actors right now — tap to see their profile",
                        people = topPeople,
                        onPersonClick = onPersonClick
                    )
                }
            )
        }
        BrowseTab.MUSIC -> {
            LaunchedEffect(Unit) { viewModel.loadMusic() }
            MusicScreen(
                viewModel = viewModel,
                onItemClick = onItemClick,
                onArtistClick = onArtistClick
            )
        }
    }
}

@Composable
private fun BrowseContent(
    loading: Boolean,
    tmdbConfigured: Boolean,
    sections: List<Pair<String, List<ReleaseItem>>>,
    onItemClick: (ReleaseItem) -> Unit,
    onRetry: () -> Unit = {},
    footer: (@Composable () -> Unit)? = null
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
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
        // Two banner ads inside the page body (patch 18): one
        // after the first section, one at the end of the sections —
        // never in the header or footer.
        val firstSectionIndex = sections.indexOfFirst { it.second.isNotEmpty() }
        val hasSections = firstSectionIndex >= 0
        sections.forEachIndexed { index, (sectionTitle, items) ->
            if (items.isNotEmpty()) {
                item {
                    ReleaseRowSection(
                        title = sectionTitle,
                        items = items,
                        onItemClick = onItemClick
                    )
                }
                if (index == firstSectionIndex) {
                    item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                }
            }
        }
        if (hasSections) {
            item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        if (footer != null) {
            item { footer() }
        }
        if (!loading && tmdbConfigured && sections.all { it.second.isEmpty() }) {
            // Patch 33 — a failed load says so, with a Retry button,
            // instead of a bare "nothing here" line nobody can act on.
            item {
                LoadErrorCard(
                    message = "Couldn't load. Check your connection and tap Retry.",
                    onRetry = onRetry
                )
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun SongRow(item: ReleaseItem, onClick: () -> Unit, isPlaying: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Patch 32 — audio only: a pause badge on the thumbnail shows
        // this song is playing; the row never becomes a player.
        Box(modifier = Modifier.size(56.dp)) {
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
    viewModel: NewFlexViewModel
) {
    val trailers by viewModel.trailers.collectAsState()
    val activity = LocalContext.current as? Activity
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (!viewModel.tmdbConfigured) {
            item { ApiKeyNoticeCard() }
        }
        if (trailers.isEmpty()) {
            item { EmptyState("No trailers yet. Add your free TMDB key to see trailers here.") }
        }
        itemsIndexed(trailers) { index, trailer ->
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                TrailerCard(
                    item = trailer,
                    onClick = { openVideoOnYouTube(activity, trailer.youtubeKey) }
                )
            }
            // Two banner ads inside the page body (patch 18): one
            // after the 3rd trailer, one at the end of the list.
            if (index == 2) {
                BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        if (trailers.isNotEmpty()) {
            item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
