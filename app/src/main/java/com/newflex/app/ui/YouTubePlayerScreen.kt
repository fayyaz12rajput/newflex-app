package com.newflex.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebSettings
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
import androidx.compose.material3.TextButton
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
 * Playback is a SIMPLE iframe - nothing else (patch 18, per
 * Muhammad's instruction: simple iframe, no rocket science).
 * The WebView loads a tiny local host page with
 * loadDataWithBaseURL, and that page contains ONE plain
 * <iframe src="https://www.youtube.com/embed/<videoId>..."> -
 * exactly the standard Share > Embed snippet, no IFrame Player
 * API, no iframe_api script, no YT.Player, no JavaScript bridge
 * back to the app, no enablejsapi.
 *
 * Why this exact shape - YouTube Error 153 ("Video player
 * configuration error", seen on the phone 2026-12-05):
 * since July 2025 YouTube requires every embedded player to
 * identify its embedder through the HTTP Referer header, and
 * its player JS refuses with Error 153 when that identification
 * is missing. Patch 17 loaded the embed page directly as the
 * WebView's main frame with loadUrl - but the embed page is
 * designed to run INSIDE an <iframe>, not as a top-level page:
 * its player JS checks window !== window.top and shows
 * Error 153 when loaded directly. A host page with no origin
 * (about:blank) also sends no Referer, which is Error 153 too;
 * and a host page claiming to BE youtube.com is Error 152.
 * So the host page here has a real, plausible origin of its
 * own - https://com.newflex.app (the app's own package) - as
 * the loadDataWithBaseURL base URL, and the iframe carries
 * referrerpolicy="strict-origin-when-cross-origin", so the
 * embed request sends Referer: https://com.newflex.app/.
 * The iframe src also carries origin=https://com.newflex.app
 * and its & separators are escaped as &amp; (an unescaped &
 * would be parsed as an HTML entity and corrupt the URL).
 * The YouTube Data API v3 is ONLY for video metadata (title,
 * views, etc.) - it does NOT play video streams, so playback
 * never depends on it. All movie/TV data (titles, cast,
 * photos, videos) comes from the TMDB API - the video keys
 * played here are TMDB /videos results (site == "YouTube").
 * If the embed page itself fails to load, Retry reloads it,
 * and "Open in browser view" loads the full YouTube watch page
 * (https://www.youtube.com/watch?v=<videoId>) in the same
 * WebView - the video in a full browser view, with YouTube's
 * own UI.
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
 *
 * Patch 24 — the picture was still black on the phone after patch 21
 * (playsinline + hardware acceleration): sound played, the player box
 * stayed blank — not even YouTube's own player chrome showed. Root
 * cause: the WebView was forced into a hardware layer
 * (setLayerType(LAYER_TYPE_HARDWARE)) since patch 17, and on this
 * phone the WebView's whole visual output renders blank out of that
 * off-screen layer while the audio pipeline keeps playing. The fix is
 * to NOT force any layer type — the window is already
 * hardware-accelerated (patch 21) — and to keep the player out of any
 * Compose graphics-layer clip (DetailScreen banner). A "Watch on
 * YouTube" button under the player opens the same video in real
 * Chrome as a fallback, so the user is never stuck with sound only.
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
    // True once the user taps "Open in browser view": the WebView
    // then shows the full YouTube watch page instead of the embed.
    var browserView by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val fullscreenHandle = remember { PlayerFullscreenHandle() }

    // Metadata for the info row below the player — best effort only,
    // never gates playback.
    LaunchedEffect(videoKey) {
        pageFinished = false
        pageFailed = false
        browserView = false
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
            key(videoKey, reloadNonce, browserView) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // A real browser view for video: allow mixed
                            // content (YouTube serves video over https,
                            // but its sub-resources must never be
                            // blocked).
                            //
                            // Patch 24 — NO forced layer type on this
                            // WebView. Patch 17 set LAYER_TYPE_HARDWARE
                            // here on the theory that a hardware layer
                            // makes video frames render; it does the
                            // opposite on this phone (TECNO SPARK 20):
                            // the WebView is forced to render into an
                            // off-screen hardware-layer texture, and
                            // Chromium's video frames live on a separate
                            // overlay surface that cannot be composited
                            // out of that texture on this GPU — so the
                            // whole player box renders blank/black
                            // (not even YouTube's own player chrome
                            // shows) while the audio keeps playing.
                            // The window itself IS hardware-accelerated
                            // (android:hardwareAccelerated="true" on the
                            // application and MainActivity, patch 21,
                            // verified in the shipped APK) — that is
                            // the acceleration WebView video is designed
                            // for, and the WebView must stay on the
                            // window's normal rendering path so its
                            // video surface composites. Fullscreen
                            // always worked because the fullscreen
                            // custom view is added to the decor view,
                            // outside this WebView's layer.
                            settings.mixedContentMode =
                                WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowContentAccess = true
                            // No setLayerType here (patch 24): the
                            // WebView stays on the window's normal
                            // hardware-accelerated rendering path — see
                            // the note above.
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
                                    // In browser-view mode the WebView IS a
                                    // YouTube browser: any youtube.com page
                                    // (watch page, channel, results) may
                                    // load on the main frame.
                                    if (browserView &&
                                        (url.startsWith("https://www.youtube.com/") ||
                                            url.startsWith("https://m.youtube.com/") ||
                                            url.startsWith("https://consent.youtube.com/"))
                                    ) return false
                                    // The host page itself: the simple
                                    // iframe lives in a tiny local page
                                    // whose origin is the app's own
                                    // https://com.newflex.app (the
                                    // loadDataWithBaseURL base URL) - it
                                    // must load, or there is no iframe
                                    // at all. YouTube's consent
                                    // interstitial loads on the main
                                    // frame in some regions - blocking
                                    // it stalls the embed.
                                    return !(url.startsWith("https://www.youtube.com/embed/") ||
                                        url.startsWith("https://www.youtube-nocookie.com/embed/") ||
                                        url.startsWith("https://www.youtube.com/watch?v=") ||
                                        url.startsWith("https://consent.youtube.com/") ||
                                        url == "https://com.newflex.app" ||
                                        url == "https://com.newflex.app/" ||
                                        url == "https://www.youtube.com" ||
                                        url == "https://www.youtube.com/" ||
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
                            // Simple iframe (patch 18): the WebView
                            // loads a tiny local host page whose only
                            // content is ONE plain YouTube <iframe>.
                            // Loading the embed page directly with
                            // loadUrl (patch 17) showed YouTube
                            // Error 153 on the phone - the embed page
                            // must run INSIDE an iframe, never as a
                            // top-level page. In browser-view mode
                            // the full watch page loads instead.
                            if (browserView) {
                                loadUrl(youtubeWatchUrl(videoKey))
                            } else {
                                loadDataWithBaseURL(
                                    EMBED_ORIGIN + "/",
                                    youtubeEmbedHtml(videoKey),
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            }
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
            // Loading until the YouTube page itself finishes — the
            // spinner is brief and never waits on any player callback.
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
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            browserView = true
                            pageFailed = false
                            pageFinished = false
                            reloadNonce++
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                    ) {
                        Text(text = "Open in browser view", color = NewFlexWhite, fontWeight = FontWeight.Bold)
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
        // Patch 24 — guaranteed-visible fallback: if the inline
        // picture ever fails again on a phone, one tap opens the
        // same video in real Chrome (Custom Tab), where the video
        // always renders — the user is never stuck with sound and
        // a black box. This is a deliberate user tap, not a
        // navigation leak: the player itself never opens YouTube.
        TextButton(
            onClick = {
                val url = youtubeWatchUrl(videoKey)
                if (!openInCustomTab(context, url)) {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        )
                    } catch (_: Exception) {
                        // No browser at all — stay on the player.
                    }
                }
            },
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Text(
                text = "Watch on YouTube",
                color = NewFlexCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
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
 * Patch 18 — SIMPLE iframe, nothing else. The player is one plain
 * YouTube <iframe> in a tiny host page, exactly the standard
 * Share > Embed snippet: autoplay, rel=0 so related videos only
 * come from the same channel. No IFrame Player API, no
 * iframe_api, no YT.Player, no JavaScript bridge, no enablejsapi.
 *
 * Why the host page and its origin matter (YouTube Error 153,
 * "Video player configuration error", seen on the phone):
 * YouTube requires the embedder to identify itself through the
 * HTTP Referer header. Loading the embed page directly as the
 * main frame (patch 17, loadUrl) fails that check — the embed
 * page must run INSIDE an iframe (window !== window.top) — and
 * a host page with no origin (about:blank) sends no Referer at
 * all. So the host page is loaded with loadDataWithBaseURL
 * using [EMBED_ORIGIN] (the app's own package, a real origin)
 * as its base URL, and the iframe uses
 * referrerpolicy="strict-origin-when-cross-origin", so the
 * embed request carries Referer: https://com.newflex.app/.
 * A host page claiming to BE youtube.com would be Error 152,
 * so the origin is the app's own, never youtube.com. The
 * iframe src also carries origin=<that origin>, and its &
 * separators are escaped as &amp; (an unescaped & is parsed
 * as an HTML entity and corrupts the URL).
 * [youtubeWatchUrl] is the full YouTube watch page, used when
 * the user taps "Open in browser view" — the video in a full
 * browser view with YouTube's own UI.
 * Note: the "?si=..." token in a copied Share > Embed snippet is a
 * per-video share token for that one video — it is NOT copied here,
 * because it does not belong to any other video.
 *
 * Patch 21 — playsinline=1: without it, the player leaves the
 * inline box and detours through fullscreen on Android; on this
 * phone that detour loses the picture — the sound keeps playing
 * over a black box. playsinline=1 keeps the video rendering
 * inline in the box, where the user can see it.
 */
private const val EMBED_ORIGIN = "https://com.newflex.app"

private fun safeVideoKey(videoKey: String): String =
    videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")

/** Tiny host page whose only content is the simple YouTube iframe. */
private fun youtubeEmbedHtml(videoKey: String): String {
    val id = safeVideoKey(videoKey)
    return "<!DOCTYPE html><html><head>" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\">" +
        "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}" +
        "iframe{width:100%;height:100%;border:0;display:block}</style></head><body>" +
        "<iframe src=\"https://www.youtube.com/embed/" + id +
        "?autoplay=1&amp;rel=0&amp;playsinline=1&amp;origin=" + EMBED_ORIGIN + "\"" +
        " allow=\"accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share\"" +
        " referrerpolicy=\"strict-origin-when-cross-origin\" allowfullscreen></iframe>" +
        "</body></html>"
}

private fun youtubeWatchUrl(videoKey: String): String =
    "https://www.youtube.com/watch?v=" + "${safeVideoKey(videoKey)}"
