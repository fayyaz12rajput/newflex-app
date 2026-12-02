package com.newflex.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import com.google.android.gms.ads.MobileAds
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
import androidx.compose.ui.platform.LocalContext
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
        setContent {
            NewFlexTheme {
                val navController = rememberNavController()
                val context = LocalContext.current
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: "home"
                val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }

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
                                onItemClick = { item ->
                                    navController.navigate("detail/${item.kind.name}/${item.id}")
                                },
                                onTrailerClick = { trailer ->
                                    openUrl(context, trailer.youtubeUrl)
                                },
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
                                onItemClick = { item ->
                                    navController.navigate("detail/${item.kind.name}/${item.id}")
                                }
                            )
                        }
                        composable("tv") {
                            BrowseScreen(
                                tab = BrowseTab.TV,
                                viewModel = viewModel,
                                onItemClick = { item ->
                                    navController.navigate("detail/${item.kind.name}/${item.id}")
                                }
                            )
                        }
                        composable("music") {
                            BrowseScreen(
                                tab = BrowseTab.MUSIC,
                                viewModel = viewModel,
                                onItemClick = { item ->
                                    navController.navigate("detail/${item.kind.name}/${item.id}")
                                }
                            )
                        }
                        composable("search") {
                            SearchScreen(
                                viewModel = viewModel,
                                onItemClick = { item ->
                                    navController.navigate("detail/${item.kind.name}/${item.id}")
                                }
                            )
                        }
                        composable("trailers") {
                            TrailersScreen(
                                viewModel = viewModel,
                                onTrailerClick = { trailer ->
                                    openUrl(context, trailer.youtubeUrl)
                                }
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
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun openUrl(context: android.content.Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }
}
