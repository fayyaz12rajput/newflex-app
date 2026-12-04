package com.newflex.app

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.google.android.gms.ads.MobileAds
import com.newflex.app.data.AppUpdateInfo
import com.newflex.app.data.AppUpdater
import com.newflex.app.data.AuthResult
import com.newflex.app.data.AuthSession
import com.newflex.app.data.FlexUser
import com.newflex.app.data.ProfilesApi
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReleaseNotifications
import com.newflex.app.data.SupabaseAuth
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.AccountScreen
import com.newflex.app.ui.AdsManager
import com.newflex.app.ui.AuthScreen
import com.newflex.app.ui.BannerAd
import com.newflex.app.ui.BrowseScreen
import com.newflex.app.ui.BrowseTab
import com.newflex.app.ui.ChatScreen
import com.newflex.app.ui.ConsentManager
import com.newflex.app.ui.DetailScreen
import com.newflex.app.ui.HomeScreen
import com.newflex.app.ui.ImageViewerScreen
import com.newflex.app.ui.InAppBrowserScreen
import com.newflex.app.ui.InboxScreen
import com.newflex.app.ui.NotificationsScreen
import com.newflex.app.ui.PersonScreen
import com.newflex.app.ui.PublicProfileScreen
import com.newflex.app.ui.SearchScreen
import com.newflex.app.ui.TrailersScreen
import com.newflex.app.ui.UpdateLockScreen
import com.newflex.app.ui.YouTubePlayerScreen
import com.newflex.app.ui.openInCustomTab
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexTheme
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val BOTTOM_TABS = listOf(
    BottomTab("home", "Home", Icons.Filled.Home),
    BottomTab("movies", "Movies", Icons.Filled.Movie),
    BottomTab("tv", "TV Shows", Icons.Filled.Tv),
    BottomTab("music", "Music", Icons.Filled.MusicNote),
    BottomTab("search", "Search", Icons.Filled.Search)
)

/** Website Download page — always serves the latest APK variant. */
private const val SITE_DOWNLOAD_URL = "https://fayyaz12rajput.github.io/download.html"

/** Routes that show the top bar (logo + search + account). */
private val TOP_BAR_ROUTES = BOTTOM_TABS.map { it.route } + "trailers"

private sealed interface AuthState {
    data object Checking : AuthState
    /** No account needed — the app opens straight into browsing. */
    data object Guest : AuthState
    data class LoggedIn(val user: FlexUser, val accessToken: String) : AuthState
}

class MainActivity : ComponentActivity() {
    private val viewModel: NewFlexViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        // Ad consent (UMP): shows the consent form on first launch when
        // required; afterwards the user can change it in My Account.
        ConsentManager.requestConsent(this)
        AdsManager.loadInterstitial(this)
        AdsManager.loadRewarded(this)
        // Daily ~9 AM release alerts (only notifies when the user enabled
        // them in My Account) and the in-app update download receiver.
        ReleaseNotifications.schedule(this)
        AppUpdater.registerDownloadReceiver(this)
        AppUpdater.resumePendingInstall(this)
        // YouTube disk cache (music lists + quota guard live here).
        com.newflex.app.data.YouTubeApi.init(this)
        setContent {
            NewFlexTheme {
                val context = LocalContext.current
                val activity = context as ComponentActivity
                var authState by remember { mutableStateOf<AuthState>(AuthState.Checking) }
                var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
                var updateBlocked by remember { mutableStateOf(false) }
                // The app's own label above the in-app player (movie/song
                // name + "Trailer" / "Full Movie" / "Song"), set by the
                // screen that opened the player; cleared when leaving it.
                val playerLabel by viewModel.playerLabel.collectAsState()

                // In-app update check, on every app start. When a newer
                // GitHub release is found, Home shows a prominent dialog
                // (and the Account screen keeps its update section).
                LaunchedEffect(Unit) {
                    val info = withContext(Dispatchers.IO) { AppUpdater.checkForUpdate() }
                    if (info != null) updateInfo = info
                }

                val handleUpdateClick: () -> Unit = {
                    val info = updateInfo
                    if (info != null && !AppUpdater.startDownload(activity, info)) {
                        // "Install unknown apps" is not allowed yet — the
                        // settings page was opened; the banner explains it.
                        updateBlocked = true
                    }
                }

                // Restore the saved session. Supabase access tokens expire
                // after 1 hour, so a stored token is validated first and
                // refreshed with the saved refresh token when it is expired
                // or rejected — the login now persists until uninstall or
                // explicit log out, not just until the token expires.
                // With no saved session the app opens as a guest.
                LaunchedEffect(Unit) {
                    val saved = AuthSession.load(context)
                    if (saved == null) {
                        authState = AuthState.Guest
                    } else {
                        val restored = withContext(Dispatchers.IO) {
                            restoreSession(saved)
                        }
                        if (restored != null) {
                            val (user, access, refresh) = restored
                            if (access != saved.accessToken || refresh != saved.refreshToken) {
                                AuthSession.save(context, user, access, refresh)
                            }
                            authState = AuthState.LoggedIn(user, access)
                        } else {
                            AuthSession.clear(context)
                            authState = AuthState.Guest
                        }
                    }
                }

                // Presence heartbeat (chat Online/Offline): while logged in
                // and the app is in the foreground, stamp the public
                // profile's last_seen every ~60 s — and once immediately on
                // open/login. Guests have no profile row, so nothing runs
                // for them. Best effort: a failed stamp just leaves the
                // user Offline until the next tick.
                val heartbeatState = authState as? AuthState.LoggedIn
                LaunchedEffect(heartbeatState?.user?.id, heartbeatState?.accessToken) {
                    val userId = heartbeatState?.user?.id ?: return@LaunchedEffect
                    val token = heartbeatState.accessToken
                    while (true) {
                        if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            withContext(Dispatchers.IO) {
                                ProfilesApi.touchLastSeen(token, userId)
                            }
                        }
                        delay(60_000)
                    }
                }

                val loggedIn = authState is AuthState.LoggedIn
                val handleAuthSuccess: (FlexUser, String, String) -> Unit = { user, access, refresh ->
                    AuthSession.save(context, user, access, refresh)
                    authState = AuthState.LoggedIn(user, access)
                }
                val handleProfileUpdated: (FlexUser) -> Unit = { updatedUser ->
                    AuthSession.updateUser(context, updatedUser)
                    val current = authState as? AuthState.LoggedIn
                    if (current != null) {
                        authState = AuthState.LoggedIn(updatedUser, current.accessToken)
                    }
                }

                // Forced update: when a newer version was published more
                // than 14 days ago and this build still hasn't updated,
                // the old version LOCKS — the whole app is replaced by
                // the lock screen, for logged-in users and guests alike.
                // The only path out is the Download page in the in-app
                // browser. The check is async, so the app opens normally
                // until the result arrives; offline the check returns
                // null and the app stays usable (never locks on a guess).
                val isLocked = updateInfo?.let { AppUpdater.isPastGrace(it) } == true
                when {
                    authState == AuthState.Checking -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(color = NewFlexCyan) }
                    }
                    isLocked -> {
                        UpdateLockBranch(info = updateInfo!!, activity = activity)
                    }
                    else -> key(authState) {
                        MainNav(
                            viewModel = viewModel,
                            startDestination = "home",
                            loggedIn = loggedIn,
                            authState = authState,
                            onAuthSuccess = handleAuthSuccess,
                            onProfileUpdated = handleProfileUpdated,
                            updateInfo = updateInfo,
                            updateBlocked = updateBlocked,
                            onUpdateClick = handleUpdateClick,
                            onLogout = {
                                AuthSession.clear(context)
                                authState = AuthState.Guest
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * The forced-update lock branch: the lock screen, with its one path out
 * — "Download New Version" opens the website's Download page in the
 * in-app browser, and tapping the APK there hands the download to the
 * app's own DownloadManager + FileProvider install flow, so the new
 * version installs automatically inside the app.
 */
@Composable
private fun UpdateLockBranch(info: AppUpdateInfo, activity: Activity) {
    var showDownloadPage by remember { mutableStateOf(false) }
    if (showDownloadPage) {
        InAppBrowserScreen(
            url = SITE_DOWNLOAD_URL,
            title = "Download New Version",
            onBack = { showDownloadPage = false },
            onApkDownload = { url ->
                AppUpdater.startDownloadFromUrl(activity, url, "New Flex ${info.version}")
            }
        )
    } else {
        UpdateLockScreen(
            info = info,
            onDownloadClick = { showDownloadPage = true }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainNav(
    viewModel: NewFlexViewModel,
    startDestination: String,
    loggedIn: Boolean,
    authState: AuthState,
    onAuthSuccess: (FlexUser, String, String) -> Unit,
    onProfileUpdated: (FlexUser) -> Unit,
    updateInfo: AppUpdateInfo?,
    updateBlocked: Boolean,
    onUpdateClick: () -> Unit,
    onLogout: () -> Unit
) {
    val activity = LocalContext.current as ComponentActivity
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"
    val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }
    val showTopBar = TOP_BAR_ROUTES.any { it == currentRoute }
    val todayCount by viewModel.todayCount.collectAsState()
    val loggedInUser = (authState as? AuthState.LoggedIn)?.user

    // Interstitial before opening a detail; rewarded before the main trailer.
    // If no ad is ready yet, the action happens immediately.
    // Music items with a YouTube video id skip the detail screen entirely
    // and play straight in the app's own YouTube player.
    val openDetail: (ReleaseItem) -> Unit = { item ->
        val youtubeKey = item.youtubeKey
        if ((item.kind == ReleaseKind.MUSIC_SONG || item.kind == ReleaseKind.MUSIC_ALBUM) &&
            !youtubeKey.isNullOrBlank()
        ) {
            AdsManager.showInterstitial(activity) {
                // App's own label above the player: song name + "Song".
                viewModel.setPlayerLabel(item.title, "Song")
                navController.navigate("player/$youtubeKey")
            }
        } else {
            AdsManager.showInterstitial(activity) {
                navController.navigate("detail/${item.kind.name}/${item.id}")
            }
        }
    }
    // Trailers play INSIDE the app in the embedded YouTube player — no
    // Chrome Custom Tabs to youtube.com, no YouTube app, no external
    // browser. (Rewarded ad first, same throttled gate as before.)
    val openTrailer: (TrailerItem) -> Unit = { trailer ->
        AdsManager.showRewarded(activity) {
            navController.navigate("player/${trailer.youtubeKey}")
        }
    }
    // Any other link: YouTube watch/shorts/embed links open in the app's
    // own player; everything else (website pages, social profiles) opens
    // in Chrome Custom Tabs, falling back to the in-app WebView. The
    // profile's YouTube channel icon stays, but it opens in-app too.
    val openVideoInApp: (String) -> Unit = { videoUrl ->
        val youtubeKey = extractYouTubeKey(videoUrl)
        if (youtubeKey != null) {
            navController.navigate("player/$youtubeKey")
        } else {
            val opened = openInCustomTab(activity, videoUrl)
            if (!opened) {
                navController.navigate("web/${Uri.encode(videoUrl)}")
            }
        }
    }
    val openPerson: (Int) -> Unit = { personId ->
        navController.navigate("person/$personId")
    }

    Scaffold(
        containerColor = NewFlexNavy,
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = NewFlexNavy),
                    title = {
                        Text(
                            text = "New Flex",
                            color = NewFlexRed,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(onClick = {
                            navController.navigate("search") {
                                popUpTo("home") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = NewFlexWhite
                            )
                        }
                        // Bell: today's releases, with a count badge.
                        IconButton(onClick = { navController.navigate("notifications") }) {
                            if (todayCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text(text = todayCount.coerceAtMost(99).toString())
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Notifications,
                                        contentDescription = "Notifications",
                                        tint = NewFlexWhite
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Notifications,
                                    contentDescription = "Notifications",
                                    tint = NewFlexWhite
                                )
                            }
                        }
                        // Chat bubble: the 1:1 inbox. Guests are sent to
                        // the login screen first (guests cannot chat).
                        IconButton(onClick = {
                            if (loggedIn) {
                                navController.navigate("inbox")
                            } else {
                                navController.navigate("auth")
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Filled.ChatBubble,
                                contentDescription = "Messages",
                                tint = NewFlexWhite
                            )
                        }
                        IconButton(onClick = {
                            if (loggedIn) {
                                navController.navigate("account")
                            } else {
                                navController.navigate("auth")
                            }
                        }) {
                            // Show the user's profile photo when logged in
                            // and one is set; otherwise the account icon.
                            if (loggedIn && !loggedInUser?.avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = loggedInUser?.avatarUrl,
                                    contentDescription = "Account",
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = "Account",
                                    tint = NewFlexWhite
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                Column {
                    BannerAd()
                    NavigationBar(containerColor = NewFlexNavyLight) {
                        BOTTOM_TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo("home") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(text = tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NewFlexCyan,
                                    selectedTextColor = NewFlexCyan,
                                    unselectedIconColor = NewFlexMuted,
                                    unselectedTextColor = NewFlexMuted,
                                    indicatorColor = NewFlexNavy
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("auth") {
                AuthScreen(
                    onAuthSuccess = onAuthSuccess,
                    onContinueAsGuest = {
                        if (!navController.popBackStack()) {
                            navController.navigate("home")
                        }
                    }
                )
            }
            composable("account") {
                val state = authState as? AuthState.LoggedIn
                if (state != null) {
                    AccountScreen(
                        user = state.user,
                        accessToken = state.accessToken,
                        onBack = { navController.popBackStack() },
                        onLogout = onLogout,
                        onProfileUpdated = onProfileUpdated,
                        onOpenLink = openVideoInApp,
                        updateInfo = updateInfo,
                        updateBlocked = updateBlocked,
                        onUpdateClick = onUpdateClick,
                        onAccountDeleted = {
                            // The account is gone on the server — clear the
                            // local session and drop back to guest mode.
                            onLogout()
                        },
                        onReviewClick = { kind, tmdbId ->
                            navController.navigate("detail/${kind.name}/$tmdbId")
                        },
                        onDownloadNewVersionClick = {
                            // "Download New Versions" in Settings: the
                            // website Download page in the in-app browser;
                            // the APK download auto-installs in-app.
                            navController.navigate("webdl/${Uri.encode(SITE_DOWNLOAD_URL)}")
                        }
                    )
                } else {
                    AuthScreen(
                        onAuthSuccess = onAuthSuccess,
                        onContinueAsGuest = {
                            if (!navController.popBackStack()) {
                                navController.navigate("home")
                            }
                        }
                    )
                }
            }
            composable("inbox") {
                val state = authState as? AuthState.LoggedIn
                if (state != null) {
                    InboxScreen(
                        accessToken = state.accessToken,
                        meId = state.user.id,
                        onBack = { navController.popBackStack() },
                        onConversationClick = { peerId, peerName ->
                            navController.navigate("chat/$peerId/${Uri.encode(peerName)}")
                        }
                    )
                } else {
                    AuthScreen(
                        onAuthSuccess = onAuthSuccess,
                        onContinueAsGuest = {
                            if (!navController.popBackStack()) {
                                navController.navigate("home")
                            }
                        }
                    )
                }
            }
            composable(
                "profile/{userId}",
                arguments = listOf(
                    navArgument("userId") { type = NavType.StringType }
                )
            ) { entry ->
                val userId = entry.arguments?.getString("userId") ?: ""
                val state = authState as? AuthState.LoggedIn
                PublicProfileScreen(
                    userId = userId,
                    accessToken = state?.accessToken,
                    meId = state?.user?.id,
                    onBack = { navController.popBackStack() },
                    onOpenLink = openVideoInApp,
                    onMessageClick = { peerId, peerName ->
                        // Guests can't chat — send them to log in first.
                        if (state != null) {
                            navController.navigate("chat/$peerId/${Uri.encode(peerName)}")
                        } else {
                            navController.navigate("auth")
                        }
                    },
                    onLoginClick = { navController.navigate("auth") },
                    onReviewClick = { kind, tmdbId ->
                        navController.navigate("detail/${kind.name}/$tmdbId")
                    }
                )
            }
            composable(
                "chat/{userId}/{userName}",
                arguments = listOf(
                    navArgument("userId") { type = NavType.StringType },
                    navArgument("userName") { type = NavType.StringType }
                )
            ) { entry ->
                val otherId = entry.arguments?.getString("userId") ?: ""
                val otherName = entry.arguments?.getString("userName")?.let {
                    Uri.decode(it)
                } ?: ""
                val state = authState as? AuthState.LoggedIn
                if (state != null) {
                    ChatScreen(
                        otherUserId = otherId,
                        otherUserName = otherName,
                        accessToken = state.accessToken,
                        meId = state.user.id,
                        meName = state.user.name,
                        onBack = { navController.popBackStack() }
                    )
                } else {
                    AuthScreen(
                        onAuthSuccess = onAuthSuccess,
                        onContinueAsGuest = {
                            if (!navController.popBackStack()) {
                                navController.navigate("home")
                            }
                        }
                    )
                }
            }
            composable(
                "webdl/{url}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType }
                )
            ) { entry ->
                // Website Download page in the in-app browser: tapping
                // the APK hands the download to the app's own
                // DownloadManager + FileProvider install flow, so the
                // install prompt opens automatically — the user never
                // leaves the app.
                val link = entry.arguments?.getString("url")?.let {
                    Uri.decode(it)
                } ?: ""
                InAppBrowserScreen(
                    url = link,
                    title = "Download New Version",
                    onBack = { navController.popBackStack() },
                    onApkDownload = { downloadUrl ->
                        AppUpdater.startDownloadFromUrl(activity, downloadUrl, "New Flex update")
                    }
                )
            }
            composable("notifications") {
                NotificationsScreen(
                    viewModel = viewModel,
                    onItemClick = openDetail,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("home") {
                HomeScreen(
                    viewModel = viewModel,
                    onItemClick = openDetail,
                    onTrailerClick = openTrailer,
                    onSeeAllTrailers = { navController.navigate("trailers") },
                    onMoviesTab = { navController.navigate("movies") },
                    onTvTab = { navController.navigate("tv") },
                    onMusicTab = { navController.navigate("music") },
                    onPersonClick = openPerson,
                    updateInfo = updateInfo,
                    updateBlocked = updateBlocked,
                    onUpdateClick = onUpdateClick
                )
            }
            composable("movies") {
                BrowseScreen(
                    tab = BrowseTab.MOVIES,
                    viewModel = viewModel,
                    onItemClick = openDetail
                )
            }
            composable("tv") {
                BrowseScreen(
                    tab = BrowseTab.TV,
                    viewModel = viewModel,
                    onItemClick = openDetail,
                    onPersonClick = openPerson
                )
            }
            composable("music") {
                BrowseScreen(
                    tab = BrowseTab.MUSIC,
                    viewModel = viewModel,
                    onItemClick = openDetail,
                    onArtistClick = { artist ->
                        viewModel.search(artist.name)
                        navController.navigate("search") {
                            popUpTo("home") { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable("search") {
                SearchScreen(
                    viewModel = viewModel,
                    onItemClick = openDetail
                )
            }
            composable("trailers") {
                TrailersScreen(
                    viewModel = viewModel,
                    onTrailerClick = openTrailer
                )
            }
            composable(
                "detail/{kind}/{id}",
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType }
                )
            ) { entry ->
                val kindName = entry.arguments?.getString("kind") ?: "MOVIE"
                val id = entry.arguments?.getString("id") ?: ""
                val kind = try {
                    ReleaseKind.valueOf(kindName)
                } catch (_: IllegalArgumentException) {
                    ReleaseKind.MOVIE
                }
                DetailScreen(
                    kind = kind,
                    id = id,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onTrailerClick = openTrailer,
                    onPersonClick = openPerson,
                    onVideoClick = { video ->
                        // Extra videos count towards the same throttled
                        // rewarded gate as trailers (every 8th click).
                        AdsManager.showRewarded(activity) {
                            openVideoInApp("https://www.youtube.com/watch?v=${video.key}")
                        }
                    },
                    onWatchFullMovie = { youtubeKey ->
                        // Full movie plays straight in the app's own
                        // YouTube player (stream only, no download).
                        navController.navigate("player/$youtubeKey")
                    },
                    onImageClick = { imageUrl ->
                        navController.navigate("image/${Uri.encode(imageUrl)}")
                    },
                    accessToken = (authState as? AuthState.LoggedIn)?.accessToken,
                    userId = (authState as? AuthState.LoggedIn)?.user?.id,
                    onLoginClick = { navController.navigate("auth") },
                    userName = loggedInUser?.name ?: "",
                    onReviewerClick = { reviewerId, _ ->
                        // Tapping a reviewer's name/ID opens their public
                        // profile (phone/email never shown there).
                        navController.navigate("profile/$reviewerId")
                    }
                )
            }
            composable(
                "person/{id}",
                arguments = listOf(
                    navArgument("id") { type = NavType.IntType }
                )
            ) { entry ->
                val personId = entry.arguments?.getInt("id") ?: 0
                PersonScreen(
                    personId = personId,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onItemClick = openDetail
                )
            }
            composable(
                "image/{url}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType }
                )
            ) { entry ->
                val imageUrl = entry.arguments?.getString("url")?.let {
                    Uri.decode(it)
                } ?: ""
                ImageViewerScreen(
                    imageUrl = imageUrl,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                "player/{key}",
                arguments = listOf(
                    navArgument("key") { type = NavType.StringType }
                )
            ) { entry ->
                val key = entry.arguments?.getString("key") ?: ""
                val playerLabel by viewModel.playerLabel.collectAsState()
                YouTubePlayerScreen(
                    videoKey = key,
                    appLabel = playerLabel?.title ?: "",
                    appKind = playerLabel?.kind ?: "",
                    onBack = { navController.popBackStack() },
                    onLeave = { viewModel.clearPlayerLabel() }
                )
            }
            composable(
                "web/{url}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType }
                )
            ) { entry ->
                val link = entry.arguments?.getString("url")?.let {
                    Uri.decode(it)
                } ?: ""
                InAppBrowserScreen(
                    url = link,
                    title = "New Flex",
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

/**
 * Extracts a YouTube video id from a watch / shorts / embed / youtu.be
 * URL, or null when the URL is not a YouTube video link. YouTube links
 * never leave the app: they open in the embedded player instead.
 */
private fun extractYouTubeKey(url: String): String? {
    return try {
        val uri = Uri.parse(url.trim())
        val host = uri.host?.lowercase() ?: return null
        when {
            host == "youtu.be" -> uri.path?.trimStart('/')?.takeIf { it.isNotBlank() }
            host.endsWith("youtube.com") -> {
                val path = uri.path ?: ""
                when {
                    path.startsWith("/watch") ->
                        uri.getQueryParameter("v")?.takeIf { it.isNotBlank() }
                    path.startsWith("/embed/") || path.startsWith("/shorts/") ->
                        path.substringAfter("/").substringAfter("/")
                            .substringBefore("/").substringBefore("?")
                            .takeIf { it.isNotBlank() }
                    else -> null
                }
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Restores a saved Supabase session (blocking calls — run on Dispatchers.IO).
 * Returns the user plus the (possibly refreshed) access and refresh tokens,
 * or null when the session is gone and the user must log in again.
 * 1. If the access token is still valid, it is validated with /auth/v1/user.
 * 2. If it is expired (or rejected with 401), the saved refresh token is
 *    exchanged for fresh tokens — this is what keeps the login alive across
 *    app restarts after the 1-hour access token expires.
 */
private suspend fun restoreSession(
    saved: AuthSession.SavedSession
): Triple<FlexUser, String, String>? {
    if (!SupabaseAuth.isJwtExpired(saved.accessToken)) {
        val user = SupabaseAuth.getUser(saved.accessToken)
        if (user != null) {
            return Triple(user, saved.accessToken, saved.refreshToken)
        }
    }
    if (saved.refreshToken.isBlank()) return null
    return when (val result = SupabaseAuth.refreshSession(saved.refreshToken)) {
        is AuthResult.Success -> Triple(result.user, result.accessToken, result.refreshToken)
        is AuthResult.Error -> null
    }
}
