package com.newflex.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.newflex.app.data.YouTubeApi
import com.newflex.app.data.YouTubeVideoDetail
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plain holder (not state): assigned inside the WebView factory, read by BackHandler. */
private class PlayerFullscreenHandle {
    var hide: (() -> Unit)? = null
}

/**
 * Inline YouTube player — every YouTube video in the app (trailers,
 * full movies AND songs) plays HERE, in place, inside New Flex: the
 * tapped card/thumbnail itself becomes the player. No separate player
 * screen, no navigation away, no YouTube app, no external browser.
 * Tapping a video starts it automatically (autoplay) — no extra tap
 * on play. Videos still stream from YouTube (no downloading or
 * re-hosting).
 *
 * Playback is the plain YouTube embed (patch 14): a single
 * <iframe src="https://www.youtube.com/embed/<videoId>..."> in a
 * WebView, exactly the standard embed code YouTube itself hands out
 * (title, allow list, referrerpolicy, allowfullscreen). There is NO
 * IFrame Player API here — no iframe_api script, no YT.Player, no
 * JavaScript bridge back to the app, no enablejsapi. Patches 12 and
 * 13 both still gated the visible player on that JS handshake
 * (ready/error/timeout callbacks): when the handshake silently never
 * happened on the phone, the app covered the player with its own
 * "Couldn't load this video." — on EVERY video — even though the
 * embed itself is what plays the video. That gate is gone: the
 * iframe IS the player, and nothing in the app hides it for being
 * quiet. The YouTube Data API v3 is ONLY for video metadata (title,
 * views, etc.) — it does NOT play video streams, so playback never
 * depends on it.
 *
 * Layout follows YouTube's own watch page: the video plays on top
 * (embedded IFrame player, rel=0, modestbranding=1, playsinline=1,
 * iv_load_policy=3), and the video's title, channel and views/date
 * show directly below it. Safety: rel=0 means related videos can only
 * come from the SAME channel — never another channel — and the
 * navigation guard blocks any tap that would open a YouTube page
 * (logo, title, "Watch on YouTube"). No outside video ever appears.
 * Nothing else: no comments, no related-videos list, no "Playing
 * inside New Flex" / "Video streams from YouTube" text, no link out
 * to YouTube. The uploader/channel name may still appear in the
 * player's own overlay while paused; that is YouTube's UI and cannot
 * be removed.
 *
 * Playback needs no API key and is never gated on a metadata call:
 * the IFrame player loads straight from [videoKey]. The title/channel/
 * views below come from a best-effort videos.list call (1 unit); when
 * it fails, the player still plays and the app's own [appTitle] shows.
 * Full-screen works (WebChromeClient custom view); back first exits
 * full-screen. Leaving the screen destroys the WebView, so playback
 * stops when the user navigates away. While the page loads, a spinner
 * shows until the page itself finishes loading. The ONLY error the
 * app shows is a genuine main-frame load failure (the page itself
 * could not load at all) — a video that fails inside the embed shows
 * YouTube's own message inside the player, and Retry reloads the
 * embed.
 */
@Composable
fun InlineYouTubePlayer(
    videoKey: String,
    appTitle: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var detail by remember { mutableStateOf<YouTubeVideoDetail?>(null) }
    // True once the embed page itself has finished loading. The
    // spinner is only about the page — it never gates the video, and
    // it is never kept up waiting for a player callback, because
    // there is no player callback any more.
    var pageFinished by remember { mutableStateOf(false) }
    // True only if the embed page itself failed to load (main frame).
    // A failure inside the iframe is YouTube's own error, shown by
    // YouTube inside the player — the app does not cover it.
    var pageFailed by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val fullscreenHandle = remember { PlayerFullscreenHandle() }

    // Metadata for the info row below the player — best effort only,
    // never gates playback.
    LaunchedEffect(videoKey) {
        pageFinished = false
        pageFailed = false
        detail = null
        if (videoKey.isBlank()) return@LaunchedEffect
        detail = withContext(Dispatchers.IO) { YouTubeApi.getVideoDetail(videoKey) }
    }

    BackHandler(enabled = isFullscreen) {
        fullscreenHandle.hide?.invoke()
    }

    if (videoKey.isBlank()) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center
        ) {
            EmptyState("This video could not be played.")
        }
        return
    }

    Column(modifier = modifier) {
        // The player: 16:9, black. The IFrame embed autoplays.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            key(videoKey, reloadNonce) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Lets the embed autoplay on tap (the tap is
                            // the user gesture, so it plays with sound).
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    pageFinished = true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    // Only the embed page itself failing
                                    // counts: an error inside the iframe
                                    // (a subframe) is YouTube's own
                                    // error, shown by YouTube inside the
                                    // player — it must not blank the
                                    // player or show the app's error.
                                    // And a late error after the page
                                    // finished must not kill a video
                                    // that is already playing.
                                    if (request?.isForMainFrame == true && !pageFinished) {
                                        pageFailed = true
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    // The player's own iframe machinery
                                    // (embed, consent and account hops)
                                    // loads in subframes — never block
                                    // those, or the video source itself
                                    // is cut off before it reaches the
                                    // player. Only the main frame is
                                    // guarded: it may only ever be the
                                    // embed itself, so a tap on the
                                    // YouTube logo / "Watch on YouTube"
                                    // can never open a YouTube page here.
                                    if (request?.isForMainFrame == false) return false
                                    val url = request?.url?.toString() ?: return true
                                    // YouTube's consent interstitial loads
                                    // on the main frame in some regions —
                                    // blocking it stalls the embed.
                                    // The base URL itself
                                    // (loadDataWithBaseURL base) must also
                                    // be allowed — it is not an embed URL,
                                    // so a strict allowlist could block the
                                    // initial load before any video loads.
                                    return !(url.startsWith("https://www.youtube.com/embed/") ||
                                        url.startsWith("https://www.youtube-nocookie.com/embed/") ||
                                        url.startsWith("https://consent.youtube.com/") ||
                                        url == "https://www.youtube.com" ||
                                        url == "https://www.youtube.com/" ||
                                        url == "https://www.youtube-nocookie.com" ||
                                        url == "https://www.youtube-nocookie.com/" ||
                                        url == "about:blank" ||
                                        url.startsWith("data:"))
                                }
                            }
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
                        }
                    },
                    // Destroy the WebView when it leaves composition (a
                    // new video, or leaving the screen) — this is what
                    // stops playback, and it must NOT run while the
                    // WebView is still showing (the old DisposableEffect
                    // destroyed it right after creation and left the
                    // player blank).
                    onRelease = {
                        it.stopLoading()
                        it.destroy()
                        if (webViewRef == it) webViewRef = null
                    }
                )
            }
            // Loading until the embed page itself finishes — the page
            // HTML finishes in a blink, so this spinner is brief and
            // never waits on any player callback.
            if (!pageFinished && !pageFailed) {
                CircularProgressIndicator(
                    color = NewFlexCyan,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (pageFailed) {
                // The embed page itself could not load at all (no
                // network / page error). Retry reloads the embed.
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Couldn't load this video.",
                        color = NewFlexWhite,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            pageFailed = false
                            pageFinished = false
                            reloadNonce++
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                    ) {
                        Text(text = "Retry", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // Info below the player — the video's own title, channel and
        // views/date, YouTube watch-page style. Nothing else. The
        // player's own controls handle play/pause/seek/fullscreen.
        val title = detail?.title?.ifBlank { null } ?: appTitle
        val channel = detail?.channelTitle ?: ""
        val views = detail?.viewCountText ?: ""
        val date = detail?.publishedAt?.let { relativeDate(it) } ?: ""
        if (title.isNotBlank() || channel.isNotBlank()) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        color = NewFlexWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (channel.isNotBlank() || views.isNotBlank() || date.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (channel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(NewFlexViolet),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = channel.firstOrNull()?.uppercase() ?: "?",
                                    color = NewFlexWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = channel,
                                color = NewFlexWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val stats = listOf(views, date).filter { it.isNotBlank() }
                        if (stats.isNotEmpty()) {
                            Text(
                                text = "  •  " + stats.joinToString("  •  "),
                                color = NewFlexMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "2026-11-30" -> "1d ago" / "3w ago" / "2mo ago" (raw date when unparseable). */
private fun relativeDate(isoDate: String): String {
    return try {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val date = format.parse(isoDate.take(10)) ?: return isoDate
        val days = (System.currentTimeMillis() - date.time) / 86_400_000L
        when {
            days <= 0 -> "Today"
            days == 1L -> "1d ago"
            days < 7 -> "${days}d ago"
            days < 30 -> "${days / 7}w ago"
            days < 365 -> "${days / 30}mo ago"
            else -> "${days / 365}y ago"
        }
    } catch (_: Exception) {
        isoDate
    }
}

/**
 * Plays inline after the throttled interstitial (music) — or straight
 * away when no ad is due or there is no activity (ads stay on, same
 * throttle as before: every 10th play).
 */
fun playInlineWithInterstitial(activity: Activity?, onPlay: () -> Unit) {
    if (activity == null) {
        onPlay()
        return
    }
    AdsManager.showInterstitial(activity) { onPlay() }
}

/**
 * Plays inline after the throttled rewarded ad (trailers/videos) — or
 * straight away when no ad is due or there is no activity (ads stay on,
 * same throttle as before: every 8th play).
 */
fun playInlineWithRewarded(activity: Activity?, onPlay: () -> Unit) {
    if (activity == null) {
        onPlay()
        return
    }
    AdsManager.showRewarded(activity) { onPlay() }
}

/**
 * Plain YouTube embed page (patch 14) — exactly the standard embed
 * code YouTube hands out for a video, with this video's id in it:
 * one <iframe> carrying the embed URL, the standard allow list,
 * referrerpolicy and allowfullscreen. No JavaScript at all: no
 * iframe_api script, no YT.Player, no bridge, no enablejsapi. The
 * iframe IS the player — it plays on its own, with its own controls
 * (play/pause/seek/fullscreen). The app never hides it for being
 * quiet, and never shows its own error over it.
 * Safety: rel=0 (related videos only from the same channel, never
 * another channel), modestbranding=1, playsinline=1, iv_load_policy=3
 * (no annotations).
 * The Data API is NOT used here — it only returns metadata, never a
 * video stream.
 * Note: the "?si=..." token in a copied Share > Embed snippet is a
 * per-video share token for that one video — it is NOT copied here,
 * because it does not belong to any other video.
 */
private fun youtubeEmbedHtml(videoKey: String): String {
    val safeKey = videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")
    return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
        "<style>html,body{margin:0;padding:0;background:#000;height:100%;}" +
        "iframe{width:100%;height:100%;border:0;}</style></head><body>" +
        "<iframe src=\"https://www.youtube.com/embed/$safeKey?autoplay=1&rel=0&modestbranding=1&playsinline=1&iv_load_policy=3\" title=\"YouTube video player\" frameborder=\"0\" allow=\"accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share\" referrerpolicy=\"strict-origin-when-cross-origin\" allowfullscreen></iframe>" +
        "</body></html>"
}
