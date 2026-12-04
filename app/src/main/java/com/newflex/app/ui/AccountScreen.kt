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
import com.newflex.app.data.FlexUser
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReleaseNotifications
import com.newflex.app.data.ReviewDisplayItem
import com.newflex.app.data.ReviewResult
import com.newflex.app.data.ReviewsApi
import com.newflex.app.data.SupabaseAuth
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

/**
 * My Account — the user's public profile (photo, name, country, phone,
 * email, bio, social links and their reviews) as a VIEW, with an Edit
 * button that switches to edit mode. Also: release notifications, app
 * update, change password, privacy settings (ad consent), account
 * deletion, and log out.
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
    onReviewClick: (ReleaseKind, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val activity = context as? Activity
    // Edit fields are re-initialised whenever the saved user changes.
    var editing by remember { mutableStateOf(false) }
    var name by remember(user) { mutableStateOf(user.name) }
    var country by remember(user) { mutableStateOf(user.country) }
    var countryExpanded by remember { mutableStateOf(false) }
    var avatarUrl by remember(user) { mutableStateOf(user.avatarUrl) }
    var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var uploadingAvatar by remember { mutableStateOf(false) }
    var youtube by remember(user) { mutableStateOf(user.youtubeUrl) }
    var facebook by remember(user) { mutableStateOf(user.facebookUrl) }
    var instagram by remember(user) { mutableStateOf(user.instagramUrl) }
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

    fun openSocial(raw: String) {
        val url = raw.trim()
        if (url.isBlank()) return
        val full = if (url.startsWith("http://") || url.startsWith("https://")) url
            else "https://$url"
        onOpenLink(full)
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
                    bio = bio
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
                    phone = phone.trim(), bio = bio.trim()
                )
                onProfileUpdated(updated)
                editing = false
                info = "Your profile has been updated."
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = "My Account",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            if (!editing) {
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { editing = true }) {
                    Text(text = "Edit", color = NewFlexCyan, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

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
                                .size(72.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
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
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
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
                if (user.youtubeUrl.isNotBlank() || user.facebookUrl.isNotBlank() ||
                    user.instagramUrl.isNotBlank()
                ) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(text = "My channels", color = NewFlexMuted, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    if (user.youtubeUrl.isNotBlank()) {
                        Text(
                            text = "YouTube: ${user.youtubeUrl}",
                            color = NewFlexCyan,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openSocial(user.youtubeUrl) }
                                .padding(vertical = 4.dp)
                        )
                    }
                    if (user.facebookUrl.isNotBlank()) {
                        Text(
                            text = "Facebook: ${user.facebookUrl}",
                            color = NewFlexCyan,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openSocial(user.facebookUrl) }
                                .padding(vertical = 4.dp)
                        )
                    }
                    if (user.instagramUrl.isNotBlank()) {
                        Text(
                            text = "Instagram: ${user.instagramUrl}",
                            color = NewFlexCyan,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openSocial(user.instagramUrl) }
                                .padding(vertical = 4.dp)
                        )
                    }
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

        // ---- My reviews (profile view only) ----
        if (!editing && reviewsAvailable) {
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

        Text(
            text = "Change Password",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Set a new password for your account.",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it; error = null; info = null },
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
            onValueChange = { confirmPassword = it; error = null; info = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "Confirm new password") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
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
            onClick = { doChangePassword() },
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
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Privacy Settings",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Change your ad consent choices (shown when you first opened the app).",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = { activity?.let { ConsentManager.showPrivacyOptions(it) } },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Privacy settings", color = NewFlexCyan, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Log Out", color = NewFlexRed, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = { showDeleteDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Delete Account", color = NewFlexRed, fontWeight = FontWeight.Bold)
        }
        if (error != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = error ?: "", color = Color(0xFFF87171), fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            color = NewFlexMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Movie & TV data: TMDB • Music: Apple Music",
            color = NewFlexMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}
