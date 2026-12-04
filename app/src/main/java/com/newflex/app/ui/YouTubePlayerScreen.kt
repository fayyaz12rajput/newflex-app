package com.newflex.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plain holder (not state): assigned inside the WebView factory, read by BackHandler. */
private class PlayerFullscreenHandle {
    var hide: (() -> Unit)? = null
}

/**
 * Reports the IFrame player's state back to the app (the bridge call
 * arrives on a background thread; the caller posts to the main thread).
 * States: -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued.
 */
private class PlayerStateBridge(
    private val onState: (Int) -> Unit,
    private val onReady: () -> Unit,
    private val onError: (Int) -> Unit,
    private val onApiTimeout: () -> Unit
) {
    @JavascriptInterface
    fun onPlayerStateChange(state: Int) {
        onState(state)
    }

    /** IFrame player created and ready (onReady fired). */
    @JavascriptInterface
    fun onPlayerReady() {
        onReady()
    }

    /** IFrame onError: 2 bad parameter, 5 HTML5 player error, 100 not
     * found, 101/150 embedding not allowed by the owner. */
    @JavascriptInterface
    fun onPlayerError(code: Int) {
        onError(code)
    }

    /** The iframe_api script never arrived, even after one re-request. */
    @JavascriptInterface
    fun onApiTimeout() {
        onApiTimeout()
    }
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
 * Playback uses the YouTube IFrame Player API embedded in a WebView
 * (a container in the layout, inline, in place, same size as the
 * video card; the player is created with the videoId and started with
 * playVideo() on ready). The YouTube Data API v3 is ONLY for video
 * metadata (title, views, etc.) — it does NOT play video streams,
 * so playback never depends on it.
 *
 * Layout follows YouTube's own watch page: the video plays on top
 * (embedded IFrame player, rel=0, modestbranding=1, playsinline=1,
 * iv_load_policy=3), and the video's title, channel and views/date
 * show directly below it. Safety: rel=0 means related videos can only
 * come from the SAME channel — never another channel — and the video
 * is stopped the moment it ends, so the related-videos end screen
 * never appears at all; the navigation guard also blocks any tap that
 * would open a YouTube page (logo, title, "Watch on YouTube"). No
 * outside video ever appears. Nothing else: no comments, no
 * related-videos list, no "Playing inside New Flex" / "Video streams
 * from YouTube" text, no link out to YouTube. The uploader/channel
 * name may still appear in the player's own overlay while paused;
 * that is YouTube's UI and cannot be removed.
 *
 * Playback needs no API key and is never gated on a metadata call:
 * the IFrame player loads straight from [videoKey]. The title/channel/
 * views below come from a best-effort videos.list call (1 unit); when
 * it fails, the player still plays and the app's own [appTitle] shows.
 * Full-screen works (WebChromeClient custom view); back first exits
 * full-screen. Leaving the screen destroys the WebView, so playback
 * stops when the user navigates away. While the player loads, a
 * spinner shows until the player itself reports ready; if the video
 * never loads, an error state with Retry appears instead of a
 * black box.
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
    // True once the IFrame player itself reports ready. The spinner
    // stays up until then: the page HTML finishes almost instantly,
    // long before any YouTube script arrives, so page load says
    // nothing about the player. Any bridge call at all counts as
    // contact with the player.
    var playerReady by remember { mutableStateOf(false) }
    var bridgeContacted by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    // Player error code from the IFrame API (100 gone, 101/150 embedding
    // not allowed) — null when the failure came from elsewhere.
    var playerErrorCode by remember { mutableStateOf<Int?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }
    // App-side handle on the player: the app drives play / pause / stop
    // through the IFrame API instance created for this videoId, and the
    // player's state (playing or not) comes back over the JS bridge.
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    val fullscreenHandle = remember { PlayerFullscreenHandle() }

    // If the Data API says this video cannot be embedded, do not
    // show a dead player: fail with the same 150 code the IFrame
    // player reports for "embedding not allowed". Unknown (no API
    // key) still plays.
    LaunchedEffect(detail) {
        if (detail?.embeddable == false && !playerReady && !isPlaying) {
            playerErrorCode = 150
            loadFailed = true
        }
    }

    // Metadata for the info row below the player — best effort only,
    // never gates playback.
    LaunchedEffect(videoKey) {
        playerReady = false
        bridgeContacted = false
        loadFailed = false
        playerErrorCode = null
        isPlaying = false
        detail = null
        if (videoKey.isBlank()) return@LaunchedEffect
        detail = withContext(Dispatchers.IO) { YouTubeApi.getVideoDetail(videoKey) }
    }

    // Backstop: if the player never talks back at all (its scripts
    // stalled and the in-page watchdog never fired either), stop
    // showing a black box and offer Retry instead of waiting
    // forever. Any bridge contact cancels this — a player that is
    // buffering keeps loading.
    LaunchedEffect(videoKey, reloadNonce) {
        delay(45_000)
        if (!bridgeContacted && !loadFailed) {
            loadFailed = true
        }
    }

    // Play / pause this video by its videoId (the IFrame API instance
    // created for it). The player's own controls do the same; this is
    // the app's own button below the player.
    fun togglePlayback() {
        val wv = webViewRef ?: return
        wv.evaluateJavascript(
            "if (window.player && window.player.getPlayerState) {" +
                " if (window.player.getPlayerState() === 1) { window.player.pauseVideo(); }" +
                " else { window.player.playVideo(); } }",
            null
        )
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
                            // IFrame API <-> app bridge: the player reports
                            // its state (playing/paused/ended/...) here.
                            addJavascriptInterface(
                                PlayerStateBridge(
                                    onState = { state ->
                                        post {
                                            bridgeContacted = true
                                            isPlaying = (state == 1)
                                        }
                                    },
                                    onReady = {
                                        post {
                                            bridgeContacted = true
                                            playerReady = true
                                        }
                                    },
                                    onError = { code ->
                                        post {
                                            bridgeContacted = true
                                            playerErrorCode = code
                                            loadFailed = true
                                        }
                                    },
                                    onApiTimeout = {
                                        post {
                                            bridgeContacted = true
                                            loadFailed = true
                                        }
                                    }
                                ),
                                "NewFlexPlayer"
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Lets the embed autoplay on tap (the tap is
                            // the user gesture, so it plays with sound).
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = object : WebViewClient() {
                                // No onPageFinished signal: the inline
                                // HTML finishes almost instantly, long
                                // before the YouTube scripts arrive, so
                                // it says nothing about the player.
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    // Only fail here if the player never
                                    // started: a late main-frame error must
                                    // not kill a video that is already
                                    // playing (e.g. a consent page reload).
                                    if (request?.isForMainFrame == true && !bridgeContacted && !playerReady) {
                                        loadFailed = true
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
                                    // Patch 13: the base URL itself
                                    // (loadDataWithBaseURL base) must also
                                    // be allowed — it is not an embed URL,
                                    // so the old allowlist could block the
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
                    // player blank). Stop is explicit: stopVideo() first.
                    onRelease = {
                        try {
                            it.evaluateJavascript(
                                "if (window.player) { window.player.stopVideo(); }",
                                null
                            )
                        } catch (_: Exception) {
                            // The WebView is going away anyway; destroy()
                            // below stops playback.
                        }
                        it.stopLoading()
                        it.destroy()
                        if (webViewRef == it) webViewRef = null
                    }
                )
            }
            // Loading until the IFrame player itself reports ready —
            // not just until the page HTML loads (that happens in a
            // blink, before any YouTube script arrives).
            if (!playerReady && !loadFailed) {
                CircularProgressIndicator(
                    color = NewFlexCyan,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (loadFailed) {
                // Permanent failures (video gone, embedding not allowed)
                // cannot be fixed by retrying the same video.
                val errorMessage = when (playerErrorCode) {
                    100 -> "This video is no longer available."
                    101, 150 -> "This video can't be played inside the app — its owner doesn't allow embedding."
                    else -> "Couldn't load this video."
                }
                val retryable = playerErrorCode == null || (playerErrorCode != 100 && playerErrorCode != 101 && playerErrorCode != 150)
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = errorMessage,
                        color = NewFlexWhite,
                        fontSize = 14.sp
                    )
                    if (retryable) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                loadFailed = false
                                playerReady = false
                                bridgeContacted = false
                                playerErrorCode = null
                                reloadNonce++
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
                        ) {
                            Text(text = "Retry", color = NewFlexWhite, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        // Info below the player — the video's own title, channel and
        // views/date, YouTube watch-page style, plus the app's own
        // play/pause button (drives the IFrame player by videoId).
        // Nothing else.
        val title = detail?.title?.ifBlank { null } ?: appTitle
        val channel = detail?.channelTitle ?: ""
        val views = detail?.viewCountText ?: ""
        val date = detail?.publishedAt?.let { relativeDate(it) } ?: ""
        if (title.isNotBlank() || channel.isNotBlank()) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                if (title.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            color = NewFlexWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { togglePlayback() }) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = NewFlexWhite
                            )
                        }
                    }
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
 * IFrame Player API page: (1) a real <iframe> with the embed URL is
 * the player, inline, in place, same size as the video card — so the
 * video plays even if the JS API handshake silently fails (patch 13);
 * (2) the IFrame API is loaded, with its callback defined first, and
 * a YT.Player attaches to that iframe with the videoId; (3) on
 * ready the player is explicitly given its video (loadVideoById — the
 * videoId in the constructor alone is not trusted) and starts itself
 * (playVideo — the tap was the user gesture, so it plays with sound),
 * and its own controls handle play/pause/seek/fullscreen while it is
 * showing. Stopping is the WebView being destroyed when the player
 * leaves composition.
 * Safety: rel=0 (related videos only from the same channel, never
 * another channel), modestbranding=1, playsinline=1, iv_load_policy=3
 * (no annotations); and the moment the video ends (state 0) it is
 * stopped, so the related-videos end screen never appears — no outside
 * video is ever shown or suggested.
 * The Data API is NOT used here — it only returns metadata, never a
 * video stream.
 */
private fun youtubeEmbedHtml(videoKey: String): String {
    val safeKey = videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")
    return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
        "<style>html,body{margin:0;padding:0;background:#000;height:100%;}" +
        "#player{width:100%;height:100%;border:0;}</style></head><body>" +
        // Patch 13: the player is a REAL iframe carrying the embed URL,
        // not an empty div that only the JS API can fill. If the JS API
        // handshake silently fails, the iframe still plays the video on
        // its own; if it loads, YT.Player attaches to this iframe.
        "<iframe id=\"player\" src=\"https://www.youtube.com/embed/$safeKey?autoplay=1&rel=0&modestbranding=1&playsinline=1&iv_load_policy=3&enablejsapi=1\" frameborder=\"0\" allow=\"autoplay; encrypted-media; picture-in-picture\" allowfullscreen></iframe>" +
        "<script>" +
        "var player;" +
        "var videoLoaded = false;" +
        // The video is loaded by an explicit command when the player
        // is ready (loadVideoById), not only trusted to the videoId
        // in the constructor: a player can be created while its
        // initial video never sticks, and then it sits black with no
        // video at all. A cued player is started the same way, and an
        // unstarted player gets its video re-issued once.
        // Patch 13: the player is built by createPlayer(), and the
        // IFrame API callback is defined BEFORE the iframe_api script
        // is loaded (script tag at the end of the page), so a fast API
        // load can never fire before the callback exists. If the API
        // arrived but the player was never created (missed callback),
        // createPlayerIfReady() builds it on demand.
        "function createPlayer() {" +
        "  if (player) return;" +
        "  if (!window.YT || !window.YT.Player) return;" +
        "  player = new YT.Player('player', {" +
        "    videoId: '$safeKey'," +
        "    playerVars: { autoplay: 1, rel: 0, modestbranding: 1, playsinline: 1, iv_load_policy: 3 }," +
        "    events: { onReady: function(event) {" +
        "        if (window.NewFlexPlayer) { window.NewFlexPlayer.onPlayerReady(); }" +
        "        event.target.loadVideoById('$safeKey');" +
        "        event.target.playVideo();" +
        "      }," +
        "      onStateChange: function(event) {" +
        "        if (window.NewFlexPlayer) { window.NewFlexPlayer.onPlayerStateChange(event.data); }" +
        "        if (event.data === 0) { event.target.stopVideo(); }" +
        "        if (event.data === 1 || event.data === 3) { videoLoaded = true; }" +
        "        if (event.data === 5) { event.target.playVideo(); }" +
        "        if (event.data === -1 && !videoLoaded) { videoLoaded = true; event.target.loadVideoById('$safeKey'); event.target.playVideo(); }" +
        "      }," +
        "      onError: function(event) {" +
        "        if (window.NewFlexPlayer) { window.NewFlexPlayer.onPlayerError(event.data); }" +
        "      } }" +
        "  });" +
        "}" +
        "function createPlayerIfReady() { createPlayer(); }" +
        "function onYouTubeIframeAPIReady() { createPlayer(); }" +
        // If the IFrame API script itself never arrives, re-request
        // it once, then tell the app so it can show Retry instead of
        // a black box that never recovers.
        "setTimeout(function() {" +
        "  if (!window.YT || !window.YT.Player) {" +
        "    var s = document.createElement('script');" +
        "    s.src = 'https://www.youtube.com/iframe_api';" +
        "    document.head.appendChild(s);" +
        "    setTimeout(function() {" +
        "      if (!window.YT || !window.YT.Player) {" +
        "        if (window.NewFlexPlayer) { window.NewFlexPlayer.onApiTimeout(); }" +
        "      } else {" +
        // Patch 13: the API arrived on the re-request but the player
        // still was not created — build it now instead of failing.
        "        createPlayerIfReady();" +
        "      }" +
        "    }, 12000);" +
        "  } else {" +
        // Patch 13: the API is here but no player exists (the callback
        // was missed) — create the player now. The old watchdog did
        // nothing in this case, which is exactly how every video
        // silently failed with a generic error.
        "    createPlayerIfReady();" +
        "  }" +
        "}, 12000);" +
        "</script>" +
        // The IFrame API script loads AFTER the callback above is
        // defined, so it can never fire before onYouTubeIframeAPIReady
        // exists.
        "<script src=\"https://www.youtube.com/iframe_api\"></script>" +
        "</body></html>"
}
