package com.newflex.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.NewFlexViewModel
import com.newflex.app.data.YouTubeApi.FullMovieResult
import com.newflex.app.data.ProviderInfo
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReviewHiding
import com.newflex.app.data.ReviewResult
import com.newflex.app.data.ReviewRow
import com.newflex.app.data.ReviewsApi
import com.newflex.app.data.TmdbVideo
import com.newflex.app.data.TrailerItem
import com.newflex.app.data.UserReview
import com.newflex.app.data.shortUserId
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexGold
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DetailScreen(
    kind: ReleaseKind,
    id: String,
    viewModel: NewFlexViewModel,
    onBack: () -> Unit,
    onTrailerClick: (TrailerItem) -> Unit,
    onPersonClick: (Int) -> Unit,
    onVideoClick: (TmdbVideo) -> Unit,
    onImageClick: (String) -> Unit,
    /** Opens the app's own YouTube player for a full movie. */
    onWatchFullMovie: (String) -> Unit = {},
    /** Null when browsing as a guest — reviews need an account. */
    accessToken: String? = null,
    userId: String? = null,
    onLoginClick: () -> Unit = {},
    /** Display name stored with the review (shown publicly). */
    userName: String = "",
    /** Opens a reviewer's public profile. */
    onReviewerClick: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val detail by viewModel.detail.collectAsState()
    val scope = rememberCoroutineScope()

    // Official free full movie on YouTube (movies only). Null while
    // resolving; Found shows the "Watch Full Movie" button below.
    val fullMovie by viewModel.fullMovie.collectAsState()

    // Resolve the full movie once the detail (title + release year) loads.
    val detailItem = detail.item
    LaunchedEffect(detailItem?.id, kind) {
        if (kind == ReleaseKind.MOVIE && detailItem != null) {
            val numericId = detailItem.id.toIntOrNull()
            if (numericId != null) {
                viewModel.loadFullMovie(
                    numericId,
                    detailItem.title,
                    detailItem.releaseDate.take(4).ifBlank { null }
                )
            }
        }
    }

    // The user's own rating/review on this title (movies & TV only).
    // Reviews are FINAL: once submitted, the form never re-opens and the
    // submitted review shows read-only — it cannot be edited or deleted.
    var myRating by remember { mutableStateOf(0) }
    var myReviewText by remember { mutableStateOf("") }
    var myReview by remember { mutableStateOf<UserReview?>(null) }
    var reviewSubmitted by remember { mutableStateOf(false) }
    var reviewNote by remember { mutableStateOf<String?>(null) }
    var reviewSaving by remember { mutableStateOf(false) }
    var reviewLoaded by remember { mutableStateOf(false) }
    val loggedIn = accessToken != null && !userId.isNullOrBlank()
    val tmdbId = id.toIntOrNull()

    // Everyone's reviews on this title (public list under the form).
    var publicReviews by remember { mutableStateOf<List<ReviewRow>>(emptyList()) }
    var publicLoaded by remember { mutableStateOf(false) }
    var publicError by remember { mutableStateOf<String?>(null) }
    var hiddenIds by remember { mutableStateOf(setOf<String>()) }
    var reportNote by remember { mutableStateOf(false) }

    LaunchedEffect(kind, id) {
        viewModel.loadDetail(kind, id)
    }

    // Load the user's existing review when the detail opens.
    LaunchedEffect(kind, id, accessToken, userId) {
        reviewLoaded = false
        reviewNote = null
        if (!loggedIn || tmdbId == null ||
            (kind != ReleaseKind.MOVIE && kind != ReleaseKind.TV)
        ) {
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            ReviewsApi.getMyReview(
                accessToken ?: "", userId ?: "", tmdbId,
                if (kind == ReleaseKind.TV) "tv" else "movie"
            )
        }
        when (result) {
            is ReviewResult.Ok -> {
                result.value?.let { review ->
                    myRating = review.rating
                    myReviewText = review.reviewText
                    myReview = review
                    reviewSubmitted = true
                }
                reviewLoaded = true
            }
            is ReviewResult.AuthExpired -> {
                reviewNote = "Your session expired. Please log in again to review."
                reviewLoaded = true
            }
            is ReviewResult.Error -> {
                // Reviews unavailable (e.g. table not set up yet) — the
                // section still shows, saving will report the same note.
                reviewNote = result.message
                reviewLoaded = true
            }
        }
    }

    // Load the public reviews for this title (guests read with the anon key).
    LaunchedEffect(kind, id) {
        publicLoaded = false
        publicError = null
        hiddenIds = ReviewHiding.hiddenReviewIds(context)
        if (tmdbId == null ||
            (kind != ReleaseKind.MOVIE && kind != ReleaseKind.TV)
        ) {
            publicLoaded = true
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            ReviewsApi.getReviewsForTitle(
                accessToken ?: "", tmdbId,
                if (kind == ReleaseKind.TV) "tv" else "movie"
            )
        }
        when (result) {
            is ReviewResult.Ok -> {
                publicReviews = result.value
                publicLoaded = true
            }
            is ReviewResult.AuthExpired -> {
                publicLoaded = true
            }
            is ReviewResult.Error -> {
                publicError = result.message
                publicLoaded = true
            }
        }
    }

    // Reviews this user reported are hidden locally (nothing is deleted).
    val visiblePublicReviews = publicReviews.filter { row ->
        row.id !in hiddenIds && !ReviewHiding.isUserHidden(context, row.userId)
    }

    fun saveReview() {
        if (!loggedIn || tmdbId == null) return
        if (myRating !in 1..5) {
            reviewNote = "Tap a star to rate this title first."
            return
        }
        reviewSaving = true
        reviewNote = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ReviewsApi.saveReview(
                    accessToken ?: "", userId ?: "", tmdbId,
                    if (kind == ReleaseKind.TV) "tv" else "movie",
                    myRating, myReviewText, userName
                )
            }
            reviewSaving = false
            when (result) {
                is ReviewResult.Ok -> {
                    myReview = result.value
                    reviewSubmitted = true
                    reviewNote = "Your review is saved — it shows on your profile. " +
                        "Reviews can't be edited after posting."
                }
                is ReviewResult.AuthExpired -> reviewNote = "Your session expired. Please log in again to review."
                is ReviewResult.Error -> reviewNote = result.message
            }
        }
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

        if (detail.loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(64.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = NewFlexCyan) }
            }
        } else if (detail.error != null) {
            item { EmptyState(detail.error ?: "Could not load this title.") }
        } else {
            val item = detail.item
            if (item != null) {
                item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                val banner = item.backdropUrl ?: item.posterUrl
                if (banner != null) {
                    AsyncImage(
                        model = banner,
                        contentDescription = item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Text(
                    text = item.title,
                    color = NewFlexWhite,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = NewFlexMuted,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.rating != null) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = NewFlexGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = String.format("%.1f", item.rating),
                            color = NewFlexWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        item.ratingCount?.let { count ->
                            Text(
                                text = " ($count votes)",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                    }
                    if (item.releaseDate.isNotBlank()) {
                        Text(
                            text = item.releaseDate,
                            color = NewFlexMuted,
                            fontSize = 14.sp
                        )
                    }
                }
                if (item.genres.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item.genres.take(4).forEach { genre ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
                            ) {
                                Text(
                                    text = genre,
                                    color = NewFlexCyan,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
                if (item.overview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "About",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.overview,
                        color = NewFlexMuted,
                        fontSize = 14.sp
                    )
                }
                if (detail.trailer != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = {
                            detail.trailer?.let {
                                // App's own label above the player: the
                                // movie's name as listed here + "Trailer".
                                viewModel.setPlayerLabel(item.title, "Trailer")
                                onTrailerClick(it)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = NewFlexWhite
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Watch Trailer", color = NewFlexWhite)
                    }
                }
                // Full movie (movies only): shown ONLY when an official,
                // free, embeddable full-length version was found on
                // YouTube. Nothing shows while resolving or when there is
                // none — no dead links, nothing fabricated. Most big new
                // releases are paid rentals on YouTube, so for those this
                // button simply never appears. Plays in-app (stream only,
                // no download, no re-hosting).
                if (kind == ReleaseKind.MOVIE) {
                    val found = fullMovie as? FullMovieResult.Found
                    if (found != null) {
                        val hours = found.durationSeconds / 3600
                        val minutes = (found.durationSeconds % 3600) / 60
                        val durationText = if (hours > 0) {
                            "$hours h ${minutes}m"
                        } else {
                            "$minutes min"
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                // App's own label above the player: the
                                // movie's name as listed here + "Full Movie".
                                viewModel.setPlayerLabel(item.title, "Full Movie")
                                onWatchFullMovie(found.youtubeKey)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = NewFlexRed)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = NewFlexWhite
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Watch Full Movie", color = NewFlexWhite)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Official full movie, free on YouTube • ${found.channelName} • $durationText",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                // Rate & review: 1–5 stars + optional text, stored in
                // Supabase. One review per user per title, and it is
                // FINAL — once submitted it shows read-only and the form
                // never re-opens. Movies & TV only; guests log in first.
                if (kind == ReleaseKind.MOVIE || kind == ReleaseKind.TV) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Rate & Review",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (!loggedIn) {
                        Text(
                            text = "Log in to rate and review this title.",
                            color = NewFlexMuted,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = onLoginClick) {
                            Text(text = "Log In to Review", color = NewFlexCyan)
                        }
                    } else if (!reviewLoaded) {
                        CircularProgressIndicator(color = NewFlexCyan)
                    } else if (reviewSubmitted && myReview != null) {
                        // Submitted review — read-only, final.
                        val submitted = myReview!!
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (star in 1..5) {
                                Icon(
                                    imageVector = if (star <= submitted.rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = null,
                                    tint = if (star <= submitted.rating) NewFlexGold else NewFlexMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        if (submitted.reviewText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = submitted.reviewText,
                                color = NewFlexWhite,
                                fontSize = 14.sp
                            )
                        }
                        if (submitted.updatedAt.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = submitted.updatedAt.take(10),
                                color = NewFlexMuted,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Your review is final — it can't be edited or removed.",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                        if (reviewNote != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = reviewNote ?: "",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (star in 1..5) {
                                IconButton(
                                    onClick = { myRating = star; reviewNote = null },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = if (star <= myRating) Icons.Filled.Star else Icons.Filled.StarBorder,
                                        contentDescription = "$star star${if (star > 1) "s" else ""}",
                                        tint = if (star <= myRating) NewFlexGold else NewFlexMuted,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = myReviewText,
                            onValueChange = { if (it.length <= 500) myReviewText = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(text = "Your review (optional)") },
                            placeholder = { Text(text = "What did you think of it?", color = NewFlexMuted) },
                            minLines = 2,
                            maxLines = 4,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = NewFlexWhite,
                                unfocusedTextColor = NewFlexWhite,
                                focusedBorderColor = NewFlexCyan,
                                unfocusedBorderColor = NewFlexMuted,
                                cursorColor = NewFlexCyan,
                                focusedLabelColor = NewFlexCyan,
                                unfocusedLabelColor = NewFlexMuted
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { saveReview() },
                            enabled = !reviewSaving && myRating in 1..5,
                            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                        ) {
                            Text(
                                text = if (reviewSaving) "Saving…" else "Save Review",
                                color = NewFlexWhite,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (reviewNote != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = reviewNote ?: "",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                    // Public reviews for this title — newest first, with
                    // the reviewer's name + unique ID (tap opens their
                    // public profile) and a Report option (hides it for
                    // this user only — nothing is deleted).
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Reviews",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (!publicLoaded) {
                        CircularProgressIndicator(
                            color = NewFlexCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    } else if (publicError != null) {
                        Text(
                            text = publicError ?: "",
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                    } else if (visiblePublicReviews.isEmpty()) {
                        Text(
                            text = "No reviews yet — be the first to rate this title.",
                            color = NewFlexMuted,
                            fontSize = 14.sp
                        )
                    } else {
                        visiblePublicReviews.forEach { row ->
                            val reviewerName = row.userName.ifBlank { "New Flex user" }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = reviewerName,
                                        color = NewFlexWhite,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            onReviewerClick(row.userId, reviewerName)
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = shortUserId(row.userId),
                                        color = NewFlexCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            onReviewerClick(row.userId, reviewerName)
                                        }
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    TextButton(
                                        onClick = {
                                            ReviewHiding.hideReview(context, row.id)
                                            hiddenIds = ReviewHiding.hiddenReviewIds(context)
                                            reportNote = true
                                        }
                                    ) {
                                        Text(text = "Report", color = NewFlexMuted, fontSize = 12.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                    for (star in 1..5) {
                                        Icon(
                                            imageVector = if (star <= row.rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                                            contentDescription = null,
                                            tint = if (star <= row.rating) NewFlexGold else NewFlexMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                if (row.reviewText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = row.reviewText,
                                        color = NewFlexMuted,
                                        fontSize = 13.sp
                                    )
                                }
                                if (row.createdAt.isNotBlank()) {
                                    Text(
                                        text = row.createdAt.take(10),
                                        color = NewFlexMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        if (reportNote) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Thanks for reporting. This review is hidden for you.",
                                color = NewFlexCyan,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                // Costing: budget and box-office revenue.
                if (detail.budget > 0 || detail.revenue > 0) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Costing",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (detail.budget > 0) {
                            Column {
                                Text(text = "Budget", color = NewFlexMuted, fontSize = 12.sp)
                                Text(
                                    text = formatMoney(detail.budget),
                                    color = NewFlexWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (detail.revenue > 0) {
                            Column {
                                Text(text = "Revenue", color = NewFlexMuted, fontSize = 12.sp)
                                Text(
                                    text = formatMoney(detail.revenue),
                                    color = NewFlexWhite,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                // Cast: photos + names, tap to open the person's profile.
                if (detail.cast.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Top Cast",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(detail.cast) { member ->
                            Column(
                                modifier = Modifier
                                    .width(84.dp)
                                    .clickable { onPersonClick(member.id) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AsyncImage(
                                    model = member.profileUrl(),
                                    contentDescription = member.name,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = member.name,
                                    color = NewFlexWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!member.character.isNullOrBlank()) {
                                    Text(
                                        text = member.character ?: "",
                                        color = NewFlexMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                // Images gallery: backdrops + posters, tap to view large.
                if (detail.images.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Photos",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(detail.images) { imageUrl ->
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = "Photo",
                                modifier = Modifier
                                    .width(150.dp)
                                    .height(100.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onImageClick(imageUrl) },
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
                // All videos (not only the trailer), each playable in-app.
                if (detail.videos.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Videos",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "All videos play inside the app — no YouTube login needed",
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    detail.videos.forEach { video ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onVideoClick(video) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Card(
                                shape = CircleShape,
                                colors = CardDefaults.cardColors(containerColor = NewFlexViolet)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = NewFlexWhite,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .padding(6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = video.name,
                                    color = NewFlexWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = video.type,
                                    color = NewFlexMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
                // Music items never reach this screen with an external
                // link anymore: tapping a song plays it in the app's own
                // YouTube player (MainActivity routes music items there
                // directly), so there is no "Open in Apple Music" button.
                if (detail.providers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Where to Watch",
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Legal streaming options in your country",
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    detail.providers.forEach { provider ->
                        ProviderRow(provider = provider)
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
            }
        }
    }
}

/** Readable money: 190000000 -> $190M, 1200000000 -> $1.2B. */
private fun formatMoney(value: Long): String {
    return when {
        value >= 1_000_000_000 -> "$" + String.format("%.1f", value / 1_000_000_000.0) + "B"
        value >= 1_000_000 -> "$" + String.format("%.0f", value / 1_000_000.0) + "M"
        value >= 1_000 -> "$" + (value / 1_000) + "K"
        else -> "$$value"
    }
}

@Composable
private fun ProviderRow(provider: ProviderInfo) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Card(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            AsyncImage(
                model = provider.logoUrl,
                contentDescription = provider.name,
                modifier = Modifier.size(40.dp),
                contentScale = ContentScale.Crop
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = provider.name, color = NewFlexWhite, fontSize = 14.sp)
    }
}
