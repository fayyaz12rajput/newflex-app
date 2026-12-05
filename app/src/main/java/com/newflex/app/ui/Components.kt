package com.newflex.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexGold
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite

@Composable
fun SectionHeader(title: String, subtitle: String? = null, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = NewFlexWhite
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NewFlexMuted
                )
            }
        }
        if (onSeeAll != null) {
            Text(
                text = "See all",
                color = NewFlexCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { onSeeAll() }
                    .padding(4.dp)
            )
        }
    }
}

@Composable
fun ReleasePosterCard(item: ReleaseItem, onClick: () -> Unit, isPlaying: Boolean = false) {
    // Patch 32 — audio only: a playing song keeps its poster; the
    // pause badge on it shows the song is playing. No player anywhere.
    Column(
        modifier = Modifier
            .width(128.dp)
            .clickable { onClick() }
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(192.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxWidth().height(192.dp),
                    contentScale = ContentScale.Crop
                )
                if (item.rating != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = NewFlexGold,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = String.format("%.1f", item.rating),
                            color = NewFlexWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .background(NewFlexViolet, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = "Playing",
                            tint = NewFlexWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = NewFlexWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (item.releaseDate.isNotBlank()) {
            Text(
                text = item.releaseDate,
                color = NewFlexMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                color = NewFlexMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ReleaseRowSection(
    title: String,
    subtitle: String? = null,
    items: List<ReleaseItem>,
    onItemClick: (ReleaseItem) -> Unit,
    onSeeAll: (() -> Unit)? = null,
    /** The youtubeKey currently playing audio-only in this row (music). */
    playingKey: String? = null,
    /** When set, taps on items with a youtubeKey play audio-only instead of opening the detail. */
    onPlayClick: ((ReleaseItem) -> Unit)? = null
) {
    if (items.isEmpty()) return
    Column {
        SectionHeader(title = title, subtitle = subtitle, onSeeAll = onSeeAll)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
        ) {
            items(items) { item ->
                val playable = onPlayClick != null && !item.youtubeKey.isNullOrBlank()
                ReleasePosterCard(
                    item = item,
                    onClick = { if (playable) onPlayClick!!(item) else onItemClick(item) },
                    isPlaying = item.youtubeKey != null && item.youtubeKey == playingKey
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

/**
 * Patch 32 — a trailer card is just a card now: tapping it (or the
 * "Watch on YouTube" option under it) opens the trailer in YouTube's
 * own player inside the app (Custom Tab) after the pre-video ad.
 * No in-app player anywhere.
 */
@Composable
fun TrailerCard(item: TrailerItem, onClick: () -> Unit) {
    Column {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() },
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(190.dp)) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .background(NewFlexViolet.copy(alpha = 0.9f), RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play trailer",
                        tint = NewFlexWhite,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = item.title,
                    color = NewFlexWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.releaseDate.isNotBlank()) {
                    Text(
                        text = item.releaseDate,
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
        TextButton(
            onClick = onClick,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Text(
                text = "Watch on YouTube",
                color = NewFlexCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ApiKeyNoticeCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2118))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = NewFlexGold,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Movies & TV need a free TMDB key",
                    color = NewFlexWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Create a free account at themoviedb.org, go to Settings > API, copy your API key, and add it in app/build.gradle.kts (TMDB_API_KEY). Music works without any key, and new releases will then appear automatically.",
                    color = NewFlexMuted,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * Patch 33 — visible load failure with a Retry button, in the same
 * card style as [ApiKeyNoticeCard]. Shown when a load finishes with
 * no data at all, so a failed load never looks like an empty black
 * page again. The message already says what went wrong ("check your
 * connection", "timed out", "service isn't responding"); the button
 * retries the same load.
 */
@Composable
fun LoadErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1A1A))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = NewFlexGold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Couldn't load",
                        color = NewFlexWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = message,
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = NewFlexCyan),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    text = "Retry",
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
fun ReleasePosterGridCard(
    item: ReleaseItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clickable { onClick() }
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                    contentScale = ContentScale.Crop
                )
                if (item.rating != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = NewFlexGold,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = String.format("%.1f", item.rating),
                            color = NewFlexWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = NewFlexWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (item.releaseDate.isNotBlank()) {
            Text(
                text = item.releaseDate,
                color = NewFlexMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

/** One circular avatar (actor/star) with the name below it. */
@Composable
fun PersonCircleCard(person: com.newflex.app.data.TmdbPerson, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(
            model = person.profileUrl(),
            contentDescription = person.name,
            modifier = Modifier
                .size(76.dp)
                .clip(androidx.compose.foundation.shape.CircleShape),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = person.name,
            color = NewFlexWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!person.knownForDepartment.isNullOrBlank()) {
            Text(
                text = person.knownForDepartment ?: "",
                color = NewFlexMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

/** Horizontal row of circular star avatars. */
@Composable
fun PersonCircleRow(
    title: String,
    subtitle: String? = null,
    people: List<com.newflex.app.data.TmdbPerson>,
    onPersonClick: (Int) -> Unit
) {
    if (people.isEmpty()) return
    Column {
        SectionHeader(title = title, subtitle = subtitle)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
        ) {
            items(people) { person ->
                PersonCircleCard(person = person, onClick = { onPersonClick(person.id) })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

/** One circular artist avatar (YouTube Top Artists row). */
@Composable
fun MusicArtistCircleCard(artist: com.newflex.app.data.MusicArtist, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(
            model = artist.imageUrl,
            contentDescription = artist.name,
            modifier = Modifier
                .size(76.dp)
                .clip(androidx.compose.foundation.shape.CircleShape),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = artist.name,
            color = NewFlexWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (artist.followers.isNotBlank()) {
            Text(
                text = "${artist.followers} followers",
                color = NewFlexMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyState(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = NewFlexMuted, fontSize = 14.sp)
    }
}
