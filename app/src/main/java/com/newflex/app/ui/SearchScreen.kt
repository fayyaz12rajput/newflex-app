package com.newflex.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun SearchScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit
) {
    // The query lives in the ViewModel so other screens (e.g. an artist tap
    // on the Music page) can open Search with a query already filled in.
    val query by viewModel.searchQuery.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val searching by viewModel.searching.collectAsState()

    // Patch 32 — a tapped song plays audio-only (no player UI);
    // anything else opens its detail page.
    val playingKey by SongAudioPlayer.currentKey.collectAsState()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            // No big "Search" headline: the page starts directly with the
            // search field under the top bar.
            Column(modifier = Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { viewModel.search(it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(text = "Search titles, shows, songs…", color = NewFlexMuted) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = NewFlexMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = NewFlexWhite,
                        unfocusedTextColor = NewFlexWhite,
                        focusedBorderColor = NewFlexCyan,
                        unfocusedBorderColor = NewFlexMuted,
                        cursorColor = NewFlexCyan
                    )
                )
            }
        }
        // Ad 1 of 2 in the page body (patch 18): banner ads live
        // inside the body, scrolling with the content — never in
        // the header or footer.
        item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        if (searching) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        }
        if (!searching && query.isNotBlank() && results.isEmpty()) {
            item { EmptyState("No results for \"$query\". Try another title.") }
        }
        if (!searching && query.isBlank()) {
            item {
                EmptyState("Type a movie, show or song name to search.")
            }
        }
        items(results) { item ->
            val key = item.youtubeKey
            val isMusic = item.kind == ReleaseKind.MUSIC_SONG ||
                item.kind == ReleaseKind.MUSIC_ALBUM
            SongRow(
                item = item,
                onClick = {
                    if (isMusic && !key.isNullOrBlank()) {
                        SongAudioPlayer.toggle(key)
                    } else {
                        onItemClick(item)
                    }
                },
                isPlaying = isMusic && !key.isNullOrBlank() && key == playingKey
            )
        }
        // Ad 2 of 2 in the page body (patch 18).
        if (results.isNotEmpty()) {
            item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
