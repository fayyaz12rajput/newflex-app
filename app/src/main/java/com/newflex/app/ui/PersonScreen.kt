package com.newflex.app.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.ReleaseItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Actor / person profile: big photo, name, biography, and known-for
 * movies & TV shows. Tapping a known-for title opens its detail screen.
 */
@Composable
fun PersonScreen(
    personId: Int,
    viewModel: NewFlexViewModel,
    onBack: () -> Unit,
    onItemClick: (ReleaseItem) -> Unit
) {
    val state by viewModel.person.collectAsState()

    LaunchedEffect(personId) {
        viewModel.loadPerson(personId)
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = NewFlexWhite
                    )
                }
            }
        }

        if (state.loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(64.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        } else if (state.error != null) {
            item { EmptyState(state.error ?: "Could not load this person.") }
        } else {
            val person = state.person
            if (person != null) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Row {
                            if (person.profileUrl() != null) {
                                AsyncImage(
                                    model = person.profileUrl(),
                                    contentDescription = person.name,
                                    modifier = Modifier
                                        .size(150.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = person.name,
                                    color = NewFlexWhite,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!person.knownForDepartment.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = person.knownForDepartment ?: "",
                                        color = NewFlexCyan,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (!person.birthday.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Born: ${person.birthday}",
                                        color = NewFlexMuted,
                                        fontSize = 13.sp
                                    )
                                }
                                if (!person.placeOfBirth.isNullOrBlank()) {
                                    Text(
                                        text = person.placeOfBirth ?: "",
                                        color = NewFlexMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                        if (!person.biography.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "Biography",
                                color = NewFlexWhite,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = person.biography ?: "",
                                color = NewFlexMuted,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                if (state.movieCredits.isNotEmpty()) {
                    item {
                        ReleaseRowSection(
                            title = "Known For — Movies",
                            items = state.movieCredits,
                            onItemClick = onItemClick
                        )
                    }
                }
                // Ad 1 of 2 in the page body (patch 18): banner ads
                // live inside the body, scrolling with the content —
                // never in the header or footer.
                if (state.movieCredits.isNotEmpty()) {
                    item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                }
                if (state.tvCredits.isNotEmpty()) {
                    item {
                        ReleaseRowSection(
                            title = "Known For — TV Shows",
                            items = state.tvCredits,
                            onItemClick = onItemClick
                        )
                    }
                }
            }
        }
        // Ad 2 of 2 in the page body (patch 18).
        if (state.tvCredits.isNotEmpty() || state.movieCredits.isNotEmpty()) {
            item { BannerAd(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
