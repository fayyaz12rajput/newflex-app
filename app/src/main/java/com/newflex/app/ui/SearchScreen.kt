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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun SearchScreen(
    viewModel: NewFlexViewModel,
    onItemClick: (ReleaseItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val results by viewModel.searchResults.collectAsState()
    val searching by viewModel.searching.collectAsState()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Search",
                    color = NewFlexWhite,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Find movies, shows and music",
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        viewModel.search(it)
                    },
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
                EmptyState("Type a movie, show or song name to search.\nMusic search works without any key.")
            }
        }
        items(results) { item ->
            SongRow(item = item, onClick = { onItemClick(item) })
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
