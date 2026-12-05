package com.newflex.app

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.google.android.gms.ads.MobileAds
import com.google.firebase.auth.FirebaseAuth
import com.newflex.app.data.FlexAuth
import com.newflex.app.data.FlexUser
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.ReleaseNotifications
import com.newflex.app.ui.AccountScreen
import com.newflex.app.ui.AudioPlayerHost
import com.newflex.app.ui.AdsManager
import com.newflex.app.ui.AuthScreen
import com.newflex.app.ui.BrowseScreen
import com.newflex.app.ui.BrowseTab
import com.newflex.app.ui.ChannelScreen
import com.newflex.app.ui.ConsentManager
import com.newflex.app.ui.DetailScreen
import com.newflex.app.ui.HomeScreen
import com.newflex.app.ui.ImageViewerScreen
import com.newflex.app.ui.InAppBrowserScreen
import com.newflex.app.ui.NotificationsScreen
import com.newflex.app.ui.PersonScreen
import com.newflex.app.ui.PublicProfileScreen
import com.newflex.app.ui.SearchScreen
import com.newflex.app.ui.SongAudioPlayer
import com.newflex.app.ui.TrailersScreen
import com.newflex.app.ui.openInCustomTab
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexTheme
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val BOTTOM_TABS = listOf(
    BottomTab("home", "Home", Icons.Filled.Home),
    BottomTab("movies", "Movies", Icons.Filled.Movie),
    BottomTab("tv", "TV", Icons.Filled.Tv),
    BottomTab("music", "Music", Icons.Filled.MusicNote),
    BottomTab("search", "Search", Icons.Filled.Search)
)

/** Routes that show the top bar (logo + search + account). */
private val TOP_BAR_ROUTES = BOTTOM_TABS.map { it.route } + "trailers"

private sealed interface AuthState {
    data object Checking : AuthState
    /** No account needed — the app opens straight into browsing. */
    data object Guest : AuthState
    data class LoggedIn(val user: FlexUser) : AuthState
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
        // them in My Account).
        ReleaseNotifications.schedule(this)
        // YouTube disk cache (music lists + quota guard live here).
        com.newflex.app.data.YouTubeApi.init(this)
        setContent {
            NewFlexTheme {
                val context = LocalContext.current
                var authState by remember { mutableStateOf<AuthState>(AuthState.Checking) }
                // Restore the saved session. Firebase Auth persists
                // the signed-in user itself and refreshes its token,
                // so the login persists until uninstall or explicit
                // log out. With no signed-in user the app opens as a
                // guest.
                LaunchedEffect(Unit) {
                    val user = withContext(Dispatchers.IO) {
                        FlexAuth.getCurrentUser()
                    }
                    authState = if (user != null) {
                        AuthState.LoggedIn(user)
                    } else {
                        AuthState.Guest
                    }
                }
                // Follow the SDK's persisted session as well as the
                // first check above: if Firebase restores the user a
                // moment after launch, the app still lands on LoggedIn
                // instead of Guest. The listener only ever upgrades
                // to LoggedIn — Guest comes only from the first check
                // or from an explicit log out — so a sign-in is never
                // lost by a late restore, and it never ends on its own.
                val authScope = rememberCoroutineScope()
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { fbAuth ->
                        if (fbAuth.currentUser != null && authState !is AuthState.LoggedIn) {
                            authScope.launch {
                                val user = withContext(Dispatchers.IO) {
                                    FlexAuth.getCurrentUser()
                                }
                                if (user != null) authState = AuthState.LoggedIn(user)
                            }
                        }
                    }
                    FlexAuth.addAuthStateListener(listener)
                    onDispose { FlexAuth.removeAuthStateListener(listener) }
                }

                val loggedIn = authState is AuthState.LoggedIn
                val handleAuthSuccess: (FlexUser) -> Unit = { user ->
                    authState = AuthState.LoggedIn(user)
                }
                val handleProfileUpdated: (FlexUser) -> Unit = { updatedUser ->
                    val current = authState as? AuthState.LoggedIn
                    if (current != null) {
                        authState = AuthState.LoggedIn(updatedUser)
                    }
                }

                // Updates come through Google Play (or the website's
                // Download page in a browser) — the app never downloads
                // or installs APKs itself (patch 22, Play Store setup).
                when {
                    authState == AuthState.Checking -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(color = NewFlexCyan) }
                    }
                    else -> key(authState) {
                        MainNav(
                            viewModel = viewModel,
                            startDestination = "home",
                            loggedIn = loggedIn,
                            authState = authState,
                            onAuthSuccess = handleAuthSuccess,
                            onProfileUpdated = handleProfileUpdated,
                            onLogout = {
                                FlexAuth.signOut()
                                // Patch 32 — stop any song audio on logout.
                                SongAudioPlayer.stop()
                                authState = AuthState.Guest
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainNav(
    viewModel: NewFlexViewModel,
    startDestination: String,
    loggedIn: Boolean,
    authState: AuthState,
    onAuthSuccess: (FlexUser) -> Unit,
    onProfileUpdated: (FlexUser) -> Unit,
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

    // Interstitial before opening a detail (every 5th open, patch 32).
    // If no ad is ready yet, the action happens immediately. Videos
    // open in YouTube's own player inside the app (Custom Tab) after
    // the pre-video ad; songs play audio-only. There is no in-app
    // player and no separate player screen.
    val openDetail: (ReleaseItem) -> Unit = { item ->
        AdsManager.showInterstitial(activity) {
            navController.navigate("detail/${item.kind.name}/${item.id}")
        }
    }
    // Any other link (website pages, social profiles) opens in Chrome
    // Custom Tabs, falling back to the in-app WebView. YouTube videos
    // never reach here — they open in a Custom Tab via
    // openVideoOnYouTube (patch 32) and never fall back to a WebView.
    val openVideoInApp: (String) -> Unit = { videoUrl ->
        val opened = openInCustomTab(activity, videoUrl)
        if (!opened) {
            navController.navigate("web/${Uri.encode(videoUrl)}")
        }
    }
    val openPerson: (Int) -> Unit = { personId ->
        navController.navigate("person/$personId")
    }

    Scaffold(
        containerColor = NewFlexNavy,
        topBar = {
            // No ads in the header or footer (patch 18, per
            // Muhammad): the two banner ads on every page live
            // inside the page body instead, scrolling with the
            // content — see BannerAd in each screen. The top bar
            // here is only the logo, search, bell and account.
            Column {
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
            }
        },
        bottomBar = {
            Column {
                if (showBottomBar) {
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
        Box(modifier = Modifier.padding(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize()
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
                        onBack = { navController.popBackStack() },
                        onLogout = onLogout,
                        onProfileUpdated = onProfileUpdated,
                        onOpenLink = openVideoInApp,
                        onAccountDeleted = {
                            // The account is gone on the server — clear the
                            // local session and drop back to guest mode.
                            onLogout()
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
                    loggedIn = state != null,
                    meId = state?.user?.id,
                    onBack = { navController.popBackStack() },
                    onOpenLink = openVideoInApp,
                    onLoginClick = { navController.navigate("auth") }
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
                    onSeeAllTrailers = { navController.navigate("trailers") },
                    onMoviesTab = { navController.navigate("movies") },
                    onTvTab = { navController.navigate("tv") },
                    onMusicTab = { navController.navigate("music") },
                    onPersonClick = openPerson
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
                        if (artist.id.startsWith("yt-artist-")) {
                            // No real channel id for this artist (fallback
                            // entry) — search their music instead.
                            viewModel.search(artist.name)
                            navController.navigate("search") {
                                popUpTo("home") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        } else {
                            // Top Channels: tap a channel to open its page
                            // in the app, with all its videos and songs.
                            navController.navigate("channel/${artist.id}")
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
                    viewModel = viewModel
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
                    onPersonClick = openPerson,
                    onImageClick = { imageUrl ->
                        navController.navigate("image/${Uri.encode(imageUrl)}")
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
                "channel/{channelId}",
                arguments = listOf(
                    navArgument("channelId") { type = NavType.StringType }
                )
            ) { entry ->
                val channelId = entry.arguments?.getString("channelId") ?: ""
                ChannelScreen(
                    channelId = channelId,
                    onBack = { navController.popBackStack() }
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
        // Patch 32 — the audio-only song player: a 1dp hidden
        // WebView that lives next to the nav graph, so a song
        // keeps playing while the user moves between screens.
        // No visible player UI anywhere.
        AudioPlayerHost()
    }
}

