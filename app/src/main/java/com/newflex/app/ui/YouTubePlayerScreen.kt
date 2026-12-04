package com.newflex.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.newflex.app.data.YouTubeApi
import com.newflex.app.data.YouTubeVideoDetail
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plain holder (not state): assigned inside the WebView factory, read by BackHandler. */
private class PlayerFullscreenHandle {
    var hide: (() -> Unit)? = null
}

/**
 * The app's own video player: every YouTube video — trailers, full
 * movies AND songs — plays HERE, inside New Flex, via an embedded
 * YouTube IFrame player (rel=0, modestbranding=1, playsinline=1: no
 * related videos from other channels). Nothing opens Chrome Custom Tabs
 * to youtube.com, the YouTube app, or any external browser. Videos still
 * stream from YouTube (no downloading or re-hosting); playback itself
 * needs no API key.
 *
 * The app shows its OWN label above the player: the movie/song name as
 * listed in the app + "Trailer" / "Full Movie" / "Song" (passed in as
 * [appLabel]/[appKind]; when the opener did not set one, the fetched
 * video title is used). That label is plain text ABOVE the player —
 * nothing is overlaid on, or covers, the player's own UI, and the
 * player's title bar is never hidden (YouTube ToS). The uploader/channel
 * name may still appear in the player's own overlay while paused; that
 * is YouTube's UI and cannot be removed — the app's own label is what
 * users read.
 *
 * The header under the player shows the channel, duration and views from
 * the YouTube Data API (videos.list, 1 unit). When the key is not
 * configured the player still works — only the header stays empty.
 * Full-screen works (WebChromeClient custom view); back first exits
 * full-screen, then leaves the screen.
 */
@Composable
fun YouTubePlayerScreen(
    videoKey: String,
    appLabel: String = "",
    appKind: String = "",
    onBack: () -> Unit,
    onLeave: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var detail by remember { mutableStateOf<YouTubeVideoDetail?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    val fullscreenHandle = remember { PlayerFullscreenHandle() }

    // Trailer/song metadata for the header (1-unit videos.list call).
    LaunchedEffect(videoKey) {
        if (videoKey.isBlank()) return@LaunchedEffect
        detailLoading = true
        detail = withContext(Dispatchers.IO) { YouTubeApi.getVideoDetail(videoKey) }
        detailLoading = false
    }

    BackHandler(enabled = isFullscreen) {
        fullscreenHandle.hide?.invoke()
    }

    DisposableEffect(webView) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
        }
    }

    // Leaving the player clears the app label so a later video opened
    // without one never shows a stale label.
    DisposableEffect(Unit) {
        onDispose { onLeave() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NewFlexNavy)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = appLabel.ifBlank { detail?.title ?: "Now Playing" },
                color = NewFlexWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (detailLoading) {
                CircularProgressIndicator(
                    color = NewFlexCyan,
                    modifier = Modifier
                        .size(20.dp)
                        .padding(end = 12.dp)
                )
            }
        }
        if (videoKey.isBlank()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                EmptyState("This video could not be played.")
            }
        } else {
            // The app's own label directly above the player (never on it).
            val labelTitle = appLabel.ifBlank { detail?.title ?: "" }
            if (labelTitle.isNotBlank()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = labelTitle,
                        color = NewFlexWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                    if (appKind.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = appKind,
                            color = NewFlexCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            // 16:9 player; the IFrame embed autoplays.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(androidx.compose.ui.graphics.Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Lets the embed autoplay after the rewarded ad.
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = WebViewClient()
                            webChromeClient = object : WebChromeClient() {
                                private var customView: View? = null
                                private var customViewCallback: CustomViewCallback? = null

                                override fun onShowCustomView(
                                    view: View,
                                    callback: CustomViewCallback
                                ) {
                                    customView = view
                                    customViewCallback = callback
                                    val decor = activity?.window?.decorView as? ViewGroup
                                    decor?.addView(
                                        view,
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                    isFullscreen = true
                                }

                                override fun onHideCustomView() {
                                    val decor = activity?.window?.decorView as? ViewGroup
                                    customView?.let { decor?.removeView(it) }
                                    customViewCallback?.onCustomViewHidden()
                                    customView = null
                                    customViewCallback = null
                                    isFullscreen = false
                                }
                            }
                            fullscreenHandle.hide = {
                                (webChromeClient as? WebChromeClient)?.onHideCustomView()
                            }
                            loadDataWithBaseURL(
                                "https://www.youtube.com",
                                youtubeEmbedHtml(videoKey),
                                "text/html",
                                "utf-8",
                                null
                            )
                        }.also { webView = it }
                    }
                )
            }
            // Metadata under the player (channel, views, duration).
            // The title is NOT repeated here — the app label above the
            // player already shows it.
            val d = detail
            if (d != null) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = d.channelTitle,
                        color = NewFlexCyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (d.viewCountText.isNotBlank()) {
                            Text(
                                text = d.viewCountText,
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                        if (d.viewCountText.isNotBlank() && d.durationText.isNotBlank()) {
                            Text(
                                text = "  •  ",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                        if (d.durationText.isNotBlank()) {
                            Text(
                                text = d.durationText,
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                        if (d.publishedAt.isNotBlank()) {
                            Text(
                                text = "  •  ${d.publishedAt}",
                                color = NewFlexMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Playing inside New Flex — no YouTube login needed.",
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
            } else if (!detailLoading) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "Playing inside New Flex — no YouTube login needed.",
                        color = NewFlexMuted,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Video streams from YouTube.",
                color = NewFlexMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** Minimal IFrame embed page: autoplay, no related videos, inline playback. */
private fun youtubeEmbedHtml(videoKey: String): String {
    val safeKey = videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")
    return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
        "<style>html,body{margin:0;padding:0;background:#000;height:100%;}" +
        "iframe{width:100%;height:100%;border:0;}</style></head><body>" +
        "<iframe src=\"https://www.youtube.com/embed/$safeKey?autoplay=1&rel=0&modestbranding=1&playsinline=1\" " +
        "allow=\"autoplay; fullscreen; picture-in-picture\" allowfullscreen></iframe>" +
        "</body></html>"
}
