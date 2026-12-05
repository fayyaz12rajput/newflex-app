package com.newflex.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Notifications center — everything released today: movies, TV shows
 * airing today, and new music on YouTube. Tapping a movie/TV item opens
 * its detail screen; tapping a song plays it in the app's own YouTube
 * player (via onItemClick, same as everywhere else).
 */
@Composable
fun NotificationsScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit,
    onBack: () -> Unit
) {
    val movies by viewModel.todayMovies.collectAsState()
    val tv by viewModel.todayTv.collectAsState()
    val music by viewModel.todayMusic.collectAsState()
    val loading by viewModel.todayLoading.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadTodayReleases() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Icon(
                imageVector = Icons.Filled.Notifications,
                contentDescription = null,
                tint = NewFlexCyan
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Notifications",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (loading && movies.isEmpty() && tv.isEmpty() && music.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(48.dp))
                CircularProgressIndicator(color = NewFlexCyan)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    SectionHeader(
                        title = "Movies released today",
                        subtitle = if (movies.isEmpty()) null else "${movies.size} new"
                    )
                }
                if (movies.isEmpty()) {
                    item { EmptyState(text = "No movie releases today.") }
                } else {
                    items(movies) { item -> SongRow(item = item, onClick = { onItemClick(item) }) }
                }
                // Ad 1 of 2 in the page body (patch 18): banner ads
                // live inside the body, scrolling with the content —
                // never in the header or footer.
                item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                item {
                    SectionHeader(
                        title = "TV shows airing today",
                        subtitle = if (tv.isEmpty()) null else "${tv.size} airing"
                    )
                }
                if (tv.isEmpty()) {
                    item { EmptyState(text = "No TV episodes airing today.") }
                } else {
                    items(tv) { item -> SongRow(item = item, onClick = { onItemClick(item) }) }
                }
                // Ad 2 of 2 in the page body (patch 18).
                item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                item {
                    SectionHeader(
                        title = "New music today",
                        subtitle = "New releases on YouTube"
                    )
                }
                if (music.isEmpty()) {
                    item { EmptyState(text = "No new music released today.") }
                } else {
                    items(music) { item ->
                        SongRow(item = item, onClick = { onItemClick(item) })
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}
