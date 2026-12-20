package com.newflex.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.google.android.gms.ads.MobileAds
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.google.firebase.messaging.FirebaseMessaging
import com.newflex.app.data.NewFlexMessagingService
import com.newflex.app.data.ReleaseNotifications
import com.newflex.app.ui.AdsManager
import com.newflex.app.ui.BrowseScreen
import com.newflex.app.ui.BrowseTab
import com.newflex.app.ui.ConsentManager
import com.newflex.app.ui.DetailScreen
import com.newflex.app.ui.HomeScreen
import com.newflex.app.ui.ImageViewerScreen
import com.newflex.app.ui.InAppBrowserScreen
import com.newflex.app.ui.NotificationsScreen
import com.newflex.app.ui.PersonScreen
import com.newflex.app.ui.SearchScreen
import com.newflex.app.ui.TrailersScreen
import com.newflex.app.ui.openInCustomTab
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexTheme
import com.newflex.app.ui.theme.NewFlexWhite

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val BOTTOM_TABS = listOf(
    BottomTab("home", "Home", Icons.Filled.Home),
    BottomTab("movies", "Movies", Icons.Filled.Movie),
    BottomTab("tv", "TV", Icons.Filled.Tv),
    BottomTab("search", "Search", Icons.Filled.Search)
)

/** Routes that show the top bar (logo + search + account). */
private val TOP_BAR_ROUTES = BOTTOM_TABS.map { it.route } + "trailers"


class MainActivity : ComponentActivity() {
    private val viewModel: NewFlexViewModel by viewModels()

    // Android 13+ notification permission (patch 35): asked once on
    // first launch; if denied, pushes simply stay off and the app
    // works as before. Result needs no handling.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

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
        // FCM push notifications (patch 35 / v1.6): create the channel,
        // subscribe to the "new_releases" topic Fayyaz sends to from
        // Firebase Console, and ask the Android 13+ permission once.
        ReleaseNotifications.createChannel(this)
        FirebaseMessaging.getInstance()
            .subscribeToTopic(NewFlexMessagingService.TOPIC_NEW_RELEASES)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // YouTube disk cache (music lists + quota guard live here).
        com.newflex.app.data.YouTubeApi.init(this)
        setContent {
            NewFlexTheme {
                // Patch 34: no login system — app opens straight to Home as guest.
                MainNav(viewModel = viewModel, startDestination = "home")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainNav(viewModel: NewFlexViewModel, startDestination: String) {
    val activity = LocalContext.current as ComponentActivity
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"
    val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }
    val showTopBar = TOP_BAR_ROUTES.any { it == currentRoute }
    val todayCount by viewModel.todayCount.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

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
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.search(it) },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { state ->
                            if (state.isFocused && currentRoute != "search") {
                                navController.navigate("search") {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        placeholder = { Text(text = "Search movies and shows...", color = NewFlexMuted) },
                        leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = "Search", tint = NewFlexMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = NewFlexWhite, unfocusedTextColor = NewFlexWhite, focusedBorderColor = NewFlexCyan, unfocusedBorderColor = NewFlexMuted, cursorColor = NewFlexCyan, focusedContainerColor = NewFlexNavy, unfocusedContainerColor = NewFlexNavy)
                    )
                },
                    actions = {
                        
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
                        }                    }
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
        }    }
}

