package com.newflex.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import com.google.android.gms.ads.MobileAds
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.TrailerItem
import com.newflex.app.ui.AdsManager
import com.newflex.app.ui.BannerAd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.newflex.app.data.ReleaseKind
import com.newflex.app.ui.BrowseScreen
import com.newflex.app.ui.BrowseTab
import com.newflex.app.ui.DetailScreen
import com.newflex.app.ui.HomeScreen
import com.newflex.app.ui.InAppBrowserScreen
import com.newflex.app.ui.SearchScreen
import com.newflex.app.ui.TrailersScreen
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexNavyLight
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
    BottomTab("tv", "TV Shows", Icons.Filled.Tv),
    BottomTab("music", "Music", Icons.Filled.MusicNote),
    BottomTab("search", "Search", Icons.Filled.Search)
)

class MainActivity : ComponentActivity() {
    private val viewModel: NewFlexViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        AdsManager.loadInterstitial(this)
        AdsManager.loadRewarded(this)
        setContent {
            NewFlexTheme {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: "home"
                val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }
                // Interstitial before opening a detail; rewarded before a trailer.
                // If no ad is ready yet, navigation happens immediately.
                val openDetail: (ReleaseItem) -> Unit = { item ->
                    AdsManager.showInterstitial(this@MainActivity) {
                        navController.navigate("detail/${item.kind.name}/${item.id}")
                    }
                }
                val openTrailer: (TrailerItem) -> Unit = { trailer ->
                    AdsManager.showRewarded(this@MainActivity) {
                        // Trailer plays inside the app (YouTube embed),
                        // never opens the YouTube app or browser.
                        navController.navigate("player/${trailer.youtubeKey}")
                    }
                }

                Scaffold(
                    containerColor = NewFlexNavy,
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
                        startDestination = "home",
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable("home") {
                            HomeScreen(
                                viewModel = viewModel,
                                onItemClick = openDetail,
                                onTrailerClick = openTrailer,
                                onSeeAllTrailers = { navController.navigate("trailers") },
                                onMoviesTab = { navController.navigate("movies") },
                                onTvTab = { navController.navigate("tv") },
                                onMusicTab = { navController.navigate("music") }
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
                                onItemClick = openDetail
                            )
                        }
                        composable("music") {
                            BrowseScreen(
                                tab = BrowseTab.MUSIC,
                                viewModel = viewModel,
                                onItemClick = openDetail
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
                                onOpenLink = { link ->
                                    navController.navigate("web/${Uri.encode(link)}")
                                }
                            )
                        }
                        composable(
                            "player/{key}",
                            arguments = listOf(
                                navArgument("key") { type = NavType.StringType }
                            )
                        ) { entry ->
                            val key = entry.arguments?.getString("key") ?: ""
                            InAppBrowserScreen(
                                url = "https://www.youtube.com/embed/$key?autoplay=1&rel=0",
                                title = "Trailer",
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
            }
        }
    }
}
