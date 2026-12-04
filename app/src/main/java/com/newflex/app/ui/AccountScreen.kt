package com.newflex.app.ui

import android.Manifest
import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.newflex.app.BuildConfig
import com.newflex.app.data.AppUpdateInfo
import com.newflex.app.data.DEFAULT_GREETING
import com.newflex.app.data.FlexUser
import com.newflex.app.data.ProfilesApi
import com.newflex.app.data.PublicProfile
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReleaseNotifications
import com.newflex.app.data.ReviewDisplayItem
import com.newflex.app.data.ReviewResult
import com.newflex.app.data.ReviewsApi
import com.newflex.app.data.SupabaseAuth
import com.newflex.app.data.shortUserId
import com.newflex.app.data.TmdbApi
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

/** Website pages (also used from Settings — always the latest variant). */
private const val SITE_HOME_URL = "https://fayyaz12rajput.github.io/"
private const val SITE_DOWNLOAD_URL = "https://fayyaz12rajput.github.io/download.html"
private const val SITE_ABOUT_URL = "https://fayyaz12rajput.github.io/about.html"
private const val SITE_PRIVACY_URL = "https://fayyaz12rajput.github.io/privacy-policy.html"

/** Which review list the profile's stats detail view is showing. */
private enum class ReviewsDetailMode { ALL, BY_RATING, COMMENTS }

/**
 * My Account — the user's public profile (photo, name, country, phone,
 * email, bio, social icons and their reviews) as a VIEW, with an Edit
 * button that switches to edit mode and a Settings icon that opens the
 * Settings menu. The view shows ONLY the user's information, review
 * stats and reviews — Change Password, Privacy, Delete Account and
 * Log Out all live inside Settings, each row collapsed by default.
 * Social links show as brand icons only (no text names); tapping one
 * opens it inside the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    user: FlexUser,
    accessToken: String,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onProfileUpdated: (FlexUser) -> Unit,
    onOpenLink: (String) -> Unit,
    updateInfo: AppUpdateInfo? = null,
    updateBlocked: Boolean = false,
    onUpdateClick: () -> Unit = {},
    onAccountDeleted: () -> Unit = {},
    onReviewClick: (ReleaseKind, Int) -> Unit = { _, _ -> },
    /** Opens the website's Download page in the in-app browser (APK download + install in-app). */
    onDownloadNewVersionClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    // Edit fields are re-initialised whenever the saved user changes.
    var editing by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var settingsExpanded by remember { mutableStateOf<String?>(null) }
    var name by remember(user) { mutableStateOf(user.name) }
    var country by remember(user) { mutableStateOf(user.country) }
    var countryExpanded by remember { mutableStateOf(false) }
    var avatarUrl by remember(user) { mutableStateOf(user.avatarUrl) }
    var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var uploadingAvatar by remember { mutableStateOf(false) }
    var youtube by remember(user) { mutableStateOf(user.youtubeUrl) }
    var facebook by remember(user) { mutableStateOf(user.facebookUrl) }
    var instagram by remember(user) { mutableStateOf(user.instagramUrl) }
    var tiktok by remember(user) { mutableStateOf(user.tiktokUrl) }
    var website by remember(user) { mutableStateOf(user.websiteUrl) }
    var greeting by remember(user) { mutableStateOf(user.greeting) }
    var phone by remember(user) { mutableStateOf(user.phone) }
    var bio by remember(user) { mutableStateOf(user.bio) }
    var notificationsOn by remember { mutableStateOf(ReleaseNotifications.isEnabled(context)) }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The user's reviews (shown on the profile view). Loads once when the
    // screen opens; when reviews are unavailable the section stays hidden.
    var myReviews by remember { mutableStateOf<List<ReviewDisplayItem>>(emptyList()) }
    var reviewsLoading by remember { mutableStateOf(false) }
    var reviewsAvailable by remember { mutableStateOf(false) }
    var reviewsDetailMode by remember { mutableStateOf<ReviewsDetailMode?>(null) }
    LaunchedEffect(user.id, accessToken) {
        reviewsLoading = true
        val result = withContext(Dispatchers.IO) {
            ReviewsApi.getMyReviews(accessToken, user.id)
        }
        when (result) {
            is ReviewResult.Ok -> {
                val items = withContext(Dispatchers.IO) {
                    result.value.map { review ->
                        val detail = try {
                            if (review.mediaType == "tv") TmdbApi.tvDetail(review.tmdbId)
                            else TmdbApi.movieDetail(review.tmdbId)
                        } catch (_: Exception) {
                            null
                        }
                        ReviewDisplayItem(
                            review = review,
                            title = detail?.displayTitle ?: "Title #${review.tmdbId}",
                            posterUrl = detail?.posterUrl()
                        )
                    }
                }
                myReviews = items
                reviewsAvailable = true
            }
            else -> {
                // Auth expired or reviews not set up — hide the section.
                reviewsAvailable = false
            }
        }
        reviewsLoading = false
    }

    // Pick a photo from the gallery; it shows immediately and uploads
    // to Supabase Storage in the background.
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pickedAvatarUri = uri
        uploadingAvatar = true
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (_: Exception) {
                    null
                }
            }
            if (bytes == null) {
                uploadingAvatar = false
                error = "Could not read that photo. Please try another one."
                return@launch
            }
            val url = withContext(Dispatchers.IO) {
                SupabaseAuth.uploadAvatar(accessToken, user.id, user.email, bytes)
            }
            uploadingAvatar = false
            if (url == null) {
                error = "Photo upload failed. The 'avatars' storage bucket may " +
                    "not be set up yet — please try again later."
            } else {
                avatarUrl = url
                info = "Photo uploaded. Tap Save Profile to keep it."
            }
        }
    }

    // Android 13+ notification permission, asked when the user turns the
    // release alerts on.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            ReleaseNotifications.setEnabled(context, true)
            notificationsOn = true
            info = "Notifications turned on. You will get an alert when a new " +
                "movie, series or song releases."
        } else {
            notificationsOn = false
            error = "Notification permission denied. Allow notifications for " +
                "New Flex in system settings to get release alerts."
        }
    }

    fun onNotificationsToggle(on: Boolean) {
        error = null
        info = null
        if (!on) {
            ReleaseNotifications.setEnabled(context, false)
            notificationsOn = false
            info = "Release notifications turned off."
            return
        }
        if (ReleaseNotifications.hasPermission(context)) {
            ReleaseNotifications.setEnabled(context, true)
            notificationsOn = true
            info = "Notifications turned on. You will get an alert when a new " +
                "movie, series or song releases."
        } else {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = NewFlexWhite,
        unfocusedTextColor = NewFlexWhite,
        focusedBorderColor = NewFlexCyan,
        unfocusedBorderColor = NewFlexMuted,
        cursorColor = NewFlexCyan,
        focusedLabelColor = NewFlexCyan,
        unfocusedLabelColor = NewFlexMuted
    )

    fun doSaveProfile() {
        error = null
        info = null
        if (country.isBlank()) {
            error = "Please select your country."
            return
        }
        busy = true
        scope.launch {
            val saveError = withContext(Dispatchers.IO) {
                SupabaseAuth.updateProfile(
                    accessToken, name, country,
                    avatarUrl = avatarUrl,
                    youtubeUrl = youtube,
                    facebookUrl = facebook,
                    instagramUrl = instagram,
                    phone = phone,
                    bio = bio,
                    tiktokUrl = tiktok,
                    websiteUrl = website,
                    greeting = greeting
                )
            }
            busy = false
            if (saveError != null) {
                error = saveError
            } else {
                val updated = user.copy(
                    name = name.trim(), country = country, avatarUrl = avatarUrl,
                    youtubeUrl = youtube.trim(), facebookUrl = facebook.trim(),
                    instagramUrl = instagram.trim(),
                    phone = phone.trim(), bio = bio.trim(),
                    tiktokUrl = tiktok.trim(), websiteUrl = website.trim(),
                    greeting = greeting.trim()
                )
                onProfileUpdated(updated)
                editing = false
                info = "Your profile has been updated."
                // Keep the PUBLIC profile in step: other users see this row.
                // Best effort — a failure here does not undo the save.
                scope.launch {
                    withContext(Dispatchers.IO) {
                        ProfilesApi.upsertPublicProfile(
                            accessToken,
                            PublicProfile(
                                userId = user.id,
                                name = name.trim(),
                                country = country,
                                bio = bio.trim(),
                                avatarUrl = avatarUrl,
                                greeting = greeting.trim().ifBlank { DEFAULT_GREETING },
                                youtubeUrl = youtube.trim(),
                                facebookUrl = facebook.trim(),
                                instagramUrl = instagram.trim(),
                                tiktokUrl = tiktok.trim(),
                                websiteUrl = website.trim()
                            )
                        )
                        // Chat rows show the owner's Gmail — keep it in the
                        // public row (best effort; the public profile page
                        // never renders it).
                        ProfilesApi.updateEmail(accessToken, user.id, user.email)
                    }
                }
            }
        }
    }

    fun doChangePassword() {
        error = null
        info = null
        if (newPassword.length < 6) {
            error = "New password must be at least 6 characters."
            return
        }
        if (newPassword != confirmPassword) {
            error = "Passwords do not match."
            return
        }
        busy = true
        scope.launch {
            val changeError = withContext(Dispatchers.IO) {
                SupabaseAuth.changePassword(accessToken, newPassword)
            }
            busy = false
            if (changeError != null) {
                error = changeError
            } else {
                info = "Your password has been changed."
                newPassword = ""
                confirmPassword = ""
                settingsExpanded = null
            }
        }
    }

    fun doDeleteAccount() {
        error = null
        deleting = true
        scope.launch {
            // Best effort: remove the user's reviews first, then the account.
            withContext(Dispatchers.IO) {
                ReviewsApi.deleteMyReviews(accessToken, user.id)
            }
            val deleteError = withContext(Dispatchers.IO) {
                SupabaseAuth.deleteAccount(accessToken)
            }
            deleting = false
            showDeleteDialog = false
            if (deleteError != null) {
                error = deleteError
            } else {
                onAccountDeleted()
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleting) showDeleteDialog = false },
            title = {
                Text(
                    text = "Delete your account?",
                    color = NewFlexWhite,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This permanently deletes your account, profile and reviews, and signs you out. This cannot be undone.",
                    color = NewFlexMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = { doDeleteAccount() },
                    enabled = !deleting,
                    colors = ButtonDefaults.buttonColors(containerColor = NewFlexRed)
                ) {
                    Text(
                        text = if (deleting) "Deleting…" else "Delete",
                        color = NewFlexWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    enabled = !deleting
                ) {
                    Text(text = "Cancel", color = NewFlexCyan)
                }
            }
        )
    }

    // Review stats for the profile view.
    val totalReviews = myReviews.size
    val averageRating = if (myReviews.isEmpty()) 0.0
    else myReviews.sumOf { it.review.rating }.toDouble() / myReviews.size
    val totalComments = myReviews.count { it.review.reviewText.isNotBlank() }
    val detailReviews = when (reviewsDetailMode) {
        ReviewsDetailMode.ALL -> myReviews
        ReviewsDetailMode.BY_RATING -> myReviews.sortedByDescending { it.review.rating }
        ReviewsDetailMode.COMMENTS -> myReviews.filter { it.review.reviewText.isNotBlank() }
        null -> emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (showSettings) {
                    showSettings = false
                    settingsExpanded = null
                } else {
                    onBack()
                }
            }) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = if (showSettings) "Settings" else "My Account",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            if (!editing && !showSettings) {
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { editing = true }) {
                    Text(text = "Edit", color = NewFlexCyan, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = { showSettings = true }) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Settings",
                        tint = NewFlexWhite
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (showSettings) {
            SettingsContent(
                settingsExpanded = settingsExpanded,
                onExpand = { key ->
                    settingsExpanded = if (settingsExpanded == key) null else key
                },
                newPassword = newPassword,
                onNewPasswordChange = { newPassword = it; error = null; info = null },
                confirmPassword = confirmPassword,
                onConfirmPasswordChange = { confirmPassword = it; error = null; info = null },
                onChangePassword = { doChangePassword() },
                busy = busy,
                error = error,
                info = info,
                onPrivacyPolicyClick = { onOpenLink(SITE_PRIVACY_URL) },
                onPrivacySettingsClick = { activity?.let { ConsentManager.showPrivacyOptions(it) } },
                onDeleteClick = { showDeleteDialog = true },
                onLogoutClick = onLogout,
                onHomeClick = { onOpenLink(SITE_HOME_URL) },
                onDownloadClick = onDownloadNewVersionClick,
                onAboutClick = { onOpenLink(SITE_ABOUT_URL) }
            )
            return@Column
        }

        // ---- Public profile (view) ----
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Circular profile photo, or initials when none is set.
                    val avatarModel: Any? = pickedAvatarUri ?: avatarUrl.ifBlank { null }
                    if (avatarModel != null) {
                        AsyncImage(
                            model = avatarModel,
                            contentDescription = "Profile photo",
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .background(NewFlexViolet),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (user.name.ifBlank { user.email })
                                    .firstOrNull()?.uppercase() ?: "?",
                                color = NewFlexWhite,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = user.name.ifBlank { "New Flex user" },
                            color = NewFlexWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        // YouTube-channel style @handle — the NF- unique ID.
                        Text(
                            text = "@" + shortUserId(user.id),
                            color = NewFlexCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(text = user.email, color = NewFlexMuted, fontSize = 13.sp)
                        Text(
                            text = user.country.ifBlank { "Country not set" },
                            color = NewFlexMuted,
                            fontSize = 13.sp
                        )
                        if (user.phone.isNotBlank()) {
                            Text(text = user.phone, color = NewFlexMuted, fontSize = 13.sp)
                        }
                    }
                }
                if (user.bio.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = user.bio, color = NewFlexWhite, fontSize = 14.sp)
                }
                val socials = listOf(
                    SocialPlatform.YOUTUBE to user.youtubeUrl,
                    SocialPlatform.FACEBOOK to user.facebookUrl,
                    SocialPlatform.INSTAGRAM to user.instagramUrl,
                    SocialPlatform.TIKTOK to user.tiktokUrl,
                    SocialPlatform.WEBSITE to user.websiteUrl
                )
                if (socials.any { it.second.isNotBlank() }) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SocialLinksRow(links = socials, onOpenLink = onOpenLink)
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        // ---- Edit mode (only after tapping Edit) ----
        if (editing) {
            Text(
                text = "Edit Profile",
                color = NewFlexWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Change your photo, name, country, phone, bio or social links.",
                color = NewFlexMuted,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatarModel: Any? = pickedAvatarUri ?: avatarUrl.ifBlank { null }
                if (avatarModel != null) {
                    AsyncImage(
                        model = avatarModel,
                        contentDescription = "Profile photo",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(NewFlexViolet),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = NewFlexWhite
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    OutlinedButton(
                        onClick = { avatarPicker.launch("image/*") },
                        enabled = !uploadingAvatar
                    ) {
                        Text(
                            text = if (avatarUrl.isBlank() && pickedAvatarUri == null) "Add Photo"
                            else "Change Photo",
                            color = NewFlexCyan
                        )
                    }
                    if (uploadingAvatar) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = "Uploading photo…", color = NewFlexMuted, fontSize = 12.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Your name") },
                singleLine = true,
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            ExposedDropdownMenuBox(
                expanded = countryExpanded,
                onExpandedChange = { countryExpanded = it }
            ) {
                OutlinedTextField(
                    value = country,
                    onValueChange = {},
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth(),
                    readOnly = true,
                    label = { Text(text = "Country") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryExpanded)
                    },
                    colors = fieldColors
                )
                ExposedDropdownMenu(
                    expanded = countryExpanded,
                    onDismissRequest = { countryExpanded = false }
                ) {
                    COUNTRIES.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(text = item, color = NewFlexWhite) },
                            onClick = {
                                country = item
                                countryExpanded = false
                                error = null
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Phone number (optional)") },
                placeholder = { Text(text = "+92 3XX XXXXXXX", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = bio,
                onValueChange = { if (it.length <= 200) bio = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Bio (optional)") },
                placeholder = { Text(text = "A few words about you", color = NewFlexMuted) },
                minLines = 2,
                maxLines = 4,
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = greeting,
                onValueChange = { if (it.length <= 200) greeting = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Chat greeting (optional)") },
                placeholder = { Text(text = DEFAULT_GREETING, color = NewFlexMuted) },
                minLines = 2,
                maxLines = 3,
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Shown automatically when someone starts a chat with you.",
                color = NewFlexMuted,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "My channels (optional)",
                color = NewFlexWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = youtube,
                onValueChange = { youtube = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "YouTube channel URL") },
                placeholder = { Text(text = "https://youtube.com/@yourchannel", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = facebook,
                onValueChange = { facebook = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Facebook URL") },
                placeholder = { Text(text = "https://facebook.com/yourpage", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = instagram,
                onValueChange = { instagram = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Instagram URL or username") },
                placeholder = { Text(text = "https://instagram.com/yourname", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = tiktok,
                onValueChange = { tiktok = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "TikTok URL or username") },
                placeholder = { Text(text = "https://tiktok.com/@yourname", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = website,
                onValueChange = { website = it; error = null; info = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Website URL") },
                placeholder = { Text(text = "https://yourwebsite.com", color = NewFlexMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (error != null) {
                Text(text = error ?: "", color = Color(0xFFF87171), fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (info != null) {
                Text(text = info ?: "", color = NewFlexCyan, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))
            }
            Button(
                onClick = { doSaveProfile() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
            ) {
                if (busy) {
                    CircularProgressIndicator(color = NewFlexWhite)
                } else {
                    Text(text = "Save Profile", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { editing = false; error = null; info = null },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Cancel", color = NewFlexMuted, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        // ---- Review stats + My reviews (profile view only) ----
        if (!editing && reviewsAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ReviewStatBox(
                    label = "Reviews",
                    value = totalReviews.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = { reviewsDetailMode = ReviewsDetailMode.ALL }
                )
                ReviewStatBox(
                    label = "Avg. Rating",
                    value = String.format("%.1f", averageRating),
                    modifier = Modifier.weight(1f),
                    onClick = { reviewsDetailMode = ReviewsDetailMode.BY_RATING }
                )
                ReviewStatBox(
                    label = "Comments",
                    value = totalComments.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = { reviewsDetailMode = ReviewsDetailMode.COMMENTS }
                )
            }
            Spacer(modifier = Modifier.height(24.dp))

            if (reviewsDetailMode != null) {
                // Tapped stat: the detailed list (per title, rating,
                // review/comment, date).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (reviewsDetailMode) {
                            ReviewsDetailMode.ALL -> "Your Reviews"
                            ReviewsDetailMode.BY_RATING -> "Your Reviews — by Rating"
                            ReviewsDetailMode.COMMENTS -> "Your Comments"
                            null -> "Your Reviews"
                        },
                        color = NewFlexWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { reviewsDetailMode = null }) {
                        Text(text = "Back", color = NewFlexCyan, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap a title to open it.",
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (detailReviews.isEmpty()) {
                    Text(
                        text = "Nothing here yet.",
                        color = NewFlexMuted,
                        fontSize = 14.sp
                    )
                } else {
                    detailReviews.forEach { item ->
                        ReviewListItem(item = item, onReviewClick = onReviewClick)
                    }
                }
            } else {
                Text(
                    text = "My Reviews",
                    color = NewFlexWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Star ratings and reviews you gave on movies and shows.",
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (reviewsLoading) {
                    CircularProgressIndicator(color = NewFlexCyan)
                } else if (myReviews.isEmpty()) {
                    Text(
                        text = "You haven't reviewed anything yet. Open a movie or show and rate it.",
                        color = NewFlexMuted,
                        fontSize = 14.sp
                    )
                } else {
                    myReviews.forEach { item ->
                        ReviewListItem(item = item, onReviewClick = onReviewClick)
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        Text(
            text = "Release Notifications",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Get an alert when a new movie, series or song releases.",
                    color = NewFlexMuted,
                    fontSize = 13.sp
                )
                Text(
                    text = "A bell in the top bar also lists today's releases.",
                    color = NewFlexMuted,
                    fontSize = 12.sp
                )
            }
            Switch(
                checked = notificationsOn,
                onCheckedChange = { onNotificationsToggle(it) }
            )
        }
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "App Update",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (updateInfo != null) {
            Text(
                text = "New version ${updateInfo.version} is available.",
                color = NewFlexWhite,
                fontSize = 14.sp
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
                    color = Color(0xFFF87171),
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onUpdateClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
            ) {
                Text(text = "Update to ${updateInfo.version}", color = NewFlexWhite, fontWeight = FontWeight.Bold)
            }
        } else {
            Text(
                text = "You are on version ${BuildConfig.VERSION_NAME} — the latest available.",
                color = NewFlexMuted,
                fontSize = 13.sp
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        if (error != null) {
            Text(text = error ?: "", color = Color(0xFFF87171), fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (info != null) {
            Text(text = info ?: "", color = NewFlexCyan, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        Text(
            text = "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            color = NewFlexMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Movie & TV data: TMDB • Music: YouTube",
            color = NewFlexMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/** One review row (poster, title, stars, text, date) — tap opens the title. */
@Composable
private fun ReviewListItem(
    item: ReviewDisplayItem,
    onReviewClick: (ReleaseKind, Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onReviewClick(
                    if (item.review.mediaType == "tv") ReleaseKind.TV else ReleaseKind.MOVIE,
                    item.review.tmdbId
                )
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.posterUrl != null) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier
                    .size(48.dp, 72.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp, 72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(NewFlexNavyLight),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "?", color = NewFlexMuted, fontSize = 18.sp)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = NewFlexWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (star in 1..5) {
                    Icon(
                        imageVector = if (star <= item.review.rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = null,
                        tint = if (star <= item.review.rating) NewFlexGold else NewFlexMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            if (item.review.reviewText.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.review.reviewText,
                    color = NewFlexMuted,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.review.updatedAt.isNotBlank()) {
                Text(
                    text = item.review.updatedAt.take(10),
                    color = NewFlexMuted,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/** One tappable review stat (Total Reviews / Avg. Rating / Comments). */
@Composable
fun ReviewStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) {
        Modifier.clickable { onClick() }
    } else {
        Modifier
    }
    Card(
        modifier = modifier.then(clickableModifier),
        colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = NewFlexWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(text = label, color = NewFlexMuted, fontSize = 12.sp)
        }
    }
}

/**
 * Settings — every topic is a row, collapsed by default; tapping a row
 * expands it (or opens the page, for links). All links open inside the
 * app's in-app browser, never an external browser.
 */
@Composable
private fun SettingsContent(
    settingsExpanded: String?,
    onExpand: (String) -> Unit,
    newPassword: String,
    onNewPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
    onChangePassword: () -> Unit,
    busy: Boolean,
    error: String?,
    info: String?,
    onPrivacyPolicyClick: () -> Unit,
    onPrivacySettingsClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onHomeClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAboutClick: () -> Unit
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = NewFlexWhite,
        unfocusedTextColor = NewFlexWhite,
        focusedBorderColor = NewFlexCyan,
        unfocusedBorderColor = NewFlexMuted,
        cursorColor = NewFlexCyan,
        focusedLabelColor = NewFlexCyan,
        unfocusedLabelColor = NewFlexMuted
    )

    SettingsRow(
        title = "Change Password",
        subtitle = "Set a new password for your account.",
        expanded = settingsExpanded == "password",
        onClick = { onExpand("password") }
    ) {
        OutlinedTextField(
            value = newPassword,
            onValueChange = onNewPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "New password") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = onConfirmPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "Confirm new password") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (error != null) {
            Text(text = error, color = Color(0xFFF87171), fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (info != null) {
            Text(text = info, color = NewFlexCyan, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        Button(
            onClick = onChangePassword,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
        ) {
            if (busy) {
                CircularProgressIndicator(color = NewFlexWhite)
            } else {
                Text(text = "Change Password", color = NewFlexWhite, fontWeight = FontWeight.Bold)
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    SettingsRow(
        title = "Privacy",
        subtitle = "Privacy policy and your ad consent choices.",
        expanded = settingsExpanded == "privacy",
        onClick = { onExpand("privacy") }
    ) {
        SettingsLinkRow(
            title = "Privacy Policy",
            subtitle = "How New Flex handles your data.",
            onClick = onPrivacyPolicyClick
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Change your ad consent choices (shown when you first opened the app).",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onPrivacySettingsClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Privacy settings", color = NewFlexCyan, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    SettingsRow(
        title = "Delete Account",
        subtitle = "Permanently delete your account, profile and reviews.",
        expanded = settingsExpanded == "delete",
        onClick = { onExpand("delete") }
    ) {
        Text(
            text = "This permanently deletes your account, profile and reviews, and signs you out. This cannot be undone.",
            color = NewFlexMuted,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onDeleteClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Delete Account", color = NewFlexRed, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    SettingsRow(
        title = "Log Out",
        subtitle = "Sign out of your account on this device.",
        expanded = settingsExpanded == "logout",
        onClick = { onExpand("logout") }
    ) {
        Text(
            text = "You will need to log in again to review, chat or see your profile.",
            color = NewFlexMuted,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onLogoutClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Log Out", color = NewFlexRed, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(modifier = Modifier.height(24.dp))

    Text(
        text = "Website",
        color = NewFlexWhite,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "Opens inside the app — you never leave New Flex.",
        color = NewFlexMuted,
        fontSize = 13.sp
    )
    Spacer(modifier = Modifier.height(12.dp))
    SettingsLinkRow(
        title = "Home",
        subtitle = "New Flex website — new movies, shows and music.",
        onClick = onHomeClick
    )
    Spacer(modifier = Modifier.height(12.dp))
    SettingsLinkRow(
        title = "Download New Versions",
        subtitle = "Get the latest New Flex APK — download and install in-app.",
        onClick = onDownloadClick
    )
    Spacer(modifier = Modifier.height(12.dp))
    SettingsLinkRow(
        title = "About Us",
        subtitle = "What New Flex is and how it works.",
        onClick = onAboutClick
    )
    Spacer(modifier = Modifier.height(12.dp))
    SettingsLinkRow(
        title = "Privacy Policy",
        subtitle = "How New Flex handles your data.",
        onClick = onPrivacyPolicyClick
    )
    Spacer(modifier = Modifier.height(24.dp))
    if (error != null) {
        Text(text = error, color = Color(0xFFF87171), fontSize = 14.sp)
        Spacer(modifier = Modifier.height(8.dp))
    }
    if (info != null) {
        Text(text = info, color = NewFlexCyan, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(8.dp))
    }
}

/** One collapsible Settings row. */
@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = NewFlexWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (subtitle.isNotBlank()) {
                        Text(text = subtitle, color = NewFlexMuted, fontSize = 13.sp)
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = NewFlexMuted
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }
}

/** One Settings link row — tapping opens the page inside the app. */
@Composable
private fun SettingsLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = NewFlexWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (subtitle.isNotBlank()) {
                    Text(text = subtitle, color = NewFlexMuted, fontSize = 13.sp)
                }
            }
            Icon(
                imageVector = Icons.Filled.OpenInNew,
                contentDescription = "Open",
                tint = NewFlexCyan,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
