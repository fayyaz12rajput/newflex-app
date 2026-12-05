package com.newflex.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plain holder (not state): assigned inside the WebView factory, read by BackHandler. */
private class PlayerFullscreenHandle {
    var hide: (() -> Unit)? = null
}

/**
 * Patch 31 — JS bridge for the player WebView. Plain DOM inspection
 * only (reading the <video> element's size/state and disabling its
 * text tracks) — NOT the YouTube JS API: no YT.Player, no
 * iframe_api, no enablejsapi. The injected script calls onVideoSize
 * when the video reports its real dimensions (auto aspect-ratio
 * box) and onVideoStuck when a playing video's clock freezes for
 * 10s (one automatic reload). Bridge calls arrive on a background
 * thread, so everything is posted to the main thread first.
 */
private class PlayerJsBridge(
    private val mainHandler: Handler,
    private val onVideoSize: (Int, Int) -> Unit,
    private val onVideoStuck: () -> Unit
) {
    @JavascriptInterface
    fun onVideoSize(width: Int, height: Int) {
        mainHandler.post { onVideoSize(width, height) }
    }

    @JavascriptInterface
    fun onVideoStuck() {
        mainHandler.post { onVideoStuck() }
    }
}

/**
 * Inline YouTube player — every YouTube video in the app (trailers,
 * full movies AND songs) plays HERE, in place, inside New Flex: the
 * tapped card/thumbnail itself becomes the player. No separate player
 * screen, no navigation away, no YouTube app, no external browser.
 * Videos still stream from YouTube (no downloading or re-hosting).
 *
 * Patch 29 — the player is YouTube's OWN player now. The nested
 * <iframe> embed inside a tiny local host page was tried for five
 * patches and never played on the phone (patches 18, 21, 24, 26,
 * 27): the box stayed black — not even YouTube's player chrome —
 * while sound came from behind, and the same video always played
 * fine via "Watch on YouTube" (real Chrome). The iframe approach
 * is abandoned, not patched again. This player now loads the
 * YouTube WATCH page itself
 * (https://www.youtube.com/watch?v=<videoId>) directly as the
 * WebView's main frame, inside the detail screen's 16:9 player
 * box — so the screen shows YouTube's own web player, the same
 * player that runs on YouTube in a browser, with its own play
 * button, controls, title and fullscreen. A first-party YouTube
 * page needs none of the embedder workarounds the iframe needed:
 * no Referer/origin identification (that was Error 153, patch 18),
 * no third-party-cookie dependency for the player itself (patch
 * 27's cookie setting is still kept — YouTube's consent and
 * session cookies use it), no nested subframe whose load could
 * silently hang (patch 26). The watch page is a real top-level
 * page, so it loads and renders the way it does in Chrome.
 * The video key still comes from the TMDB API (/videos results,
 * site == "YouTube"). The YouTube Data API v3 is ONLY for video
 * metadata (title, views, etc.) below the player — it does NOT
 * play video streams, so playback never depends on it.
 * No JS API / YT.Player / iframe_api / enablejsapi anywhere —
 * the player is just the YouTube page, loaded with loadUrl.
 *
 * Behaviour: the watch page autoplays on load (the site's own
 * behaviour, allowed here by mediaPlaybackRequiresUserGesture =
 * false — the tap that opened the player is the user gesture).
 * The WebView is a YouTube browser inside the player box: taps
 * on related videos / the channel / the logo navigate within
 * youtube.com, and the system back button first goes back in
 * the WebView's history, then leaves the screen. Non-YouTube
 * main-frame navigation is blocked (sign-in, external links,
 * app deep-links) so the player never leaves YouTube. The
 * rewarded ad still shows first where throttled (every 8th
 * trailer click): the player WebView is only created AFTER the
 * ad dismisses (playingKey is set in the ad's onDone callback),
 * so no ad audio can ever play over this player, and the video
 * only starts once the player itself is on screen. Full-screen
 * works (WebChromeClient custom view); back first exits
 * full-screen. Leaving the screen destroys the WebView, so
 * playback stops when the user navigates away.
 * Diagnostics (patch 26, adapted): the watch page IS the main
 * frame now, so its load state is directly visible — the spinner
 * shows until onPageFinished, a main-frame load error fails
 * visibly, and a 60s watchdog (with one automatic reload first —
 * patch 30b) turns a hung page into the same visible error
 * ("Couldn't load this video." + Retry) instead of a silent
 * black box. Subframe errors are NOT counted: the watch page has many subframes (ads, suggestions) and one failing
 * subframe must never blank a playing video. "Watch on YouTube"
 * below the player still opens the same video in real Chrome
 * as a fallback.
 *
 * Patch 30 — the watch page plays (first picture on the phone!),
 * but three presentation problems remained, all fixed here in
 * this file only, with plain CSS/JS injection into the loaded
 * watch page (no iframe, no YT.Player / JS API, no new keys):
 * (1) Banners/text over the video — the watch page shows promo
 * banners ("Try YouTube Premium" / "Try it free" / "Open in the
 * YouTube app") and, while the video autoplays muted, the
 * "Tap to unmute" overlay; the injected script hides every
 * banner whose text matches those promos, and the unmute fix
 * below removes the unmute overlay itself. (2) Autoplay starts
 * MUTED — mediaPlaybackRequiresUserGesture = false was already
 * set (patch 29) and autoplay=1 is in the URL, yet YouTube's
 * own mobile player still starts an autoplaying video muted
 * when the page load has no fresh user gesture (the tap that
 * opened the player is stale by the time the page loads, and
 * the rewarded-ad dismiss sits between the tap and the load).
 * The injected script therefore unmutes the video itself after
 * load — it clicks the player's own unmute control when present
 * and sets the <video> element muted=false, volume=1, playing —
 * so the video now starts WITH sound, no tap needed. It only
 * ever starts a video that never began (currentTime < 1s); a
 * video the user paused stays paused. (3) Full YouTube page
 * chrome on top — the watch page's header (with the YouTube
 * logo), related videos, comments and below-player sections are
 * all hidden by the injected CSS, so the 16:9 box shows ONLY
 * the video player (with its own controls: play button,
 * progress bar, fullscreen). The injection runs on
 * onPageFinished and again on every in-page navigation, and a
 * MutationObserver re-applies it as YouTube builds the page
 * (the page loads its sections progressively), throttled so it
 * never fights the player.
 *
 * Patch 30b — screenshot evidence (Hunger Games trailer, 3:08 PM):
 * the page was WIDER than the 16:9 box (title cropped to "he
 * Hunger Games: Sunris...", mute button half-cut on the left
 * edge, a dark bar on the left) and the "Couldn't load this
 * video." error sat OVER a page that had visibly rendered
 * (header + title). Causes found: (a) the watch page lays out
 * wider than the box and the WebView shows a shifted slice of
 * it — fixed by forcing a device-width viewport meta, hiding
 * horizontal overflow + capping widths in the injected CSS,
 * and scrolling back to x=0 whenever the page shifts; (b) the
 * error was the 20s watchdog firing on a slow connection (the
 * status bar showed 12.4 K/S) while the heavy page was still
 * loading — and a late finish never cleared the error. Fixed:
 * 60s watchdog, ONE automatic reload on timeout or main-frame
 * error, and a late onPageFinished clears the error. A manual
 * Retry resets the automatic retry too. (c) The mute button is
 * now hidden entirely (both the big unmute overlay and the
 * control-bar speaker) — sound is on by default via the JS
 * unmute, no tap to unmute, no mute button to tap.
 *
 * Patch 31 — black video is BACK (screenshots 3:48 / 3:51 / 3:55 PM,
 * Videos-section player, several videos): the page loads, the
 * player starts, audio plays, but the picture is BLACK — and the
 * watch-page title is still cropped on the left with a dark bar on
 * the left edge, while the 3:51 shot still shows the YouTube header
 * and the TAP TO UNMUTE bar. What the evidence proves, file by
 * file: (a) NO layer/clip remains on ANY player path — a repo-wide
 * search finds setLayerType only in patch 24's comment and zero
 * graphicsLayer hits, and the manifest has
 * android:hardwareAccelerated=true on the application AND
 * MainActivity; (b) the injected CSS never touches the <video>
 * element, .html5-video-container or #player (only chrome, banners
 * and mute controls are hidden); (c) the loading overlay is only a
 * small spinner that goes away on pageFinished — there is no black
 * overlay to get stuck; (d) all six player instances (Detail
 * banner + Videos, Home/Browse cards, Music, Channel, Search) use
 * this one composable, so the Videos-section player is NOT a
 * different player — the header/unmute in the 3:51 shot is a
 * TIMING gap: on a slow connection the video starts playing long
 * before onPageFinished fires, and the script was only injected
 * there. The remaining real cause is the page LAYOUT: with
 * useWideViewPort + loadWithOverviewMode the page lays out wider
 * than this box (the dark bar + cropped title in every screenshot
 * prove the visible window is a shifted slice of the page), and
 * on this phone (TECNO SPARK 20, Mali GPU) the video's hardware
 * surface is positioned from the page layout — a mis-laid-out page
 * leaves the surface outside the visible box, so the box stays
 * black while the audio plays. Fix, all in this file: the wide
 * viewport is OFF (the layout viewport IS the WebView width, so
 * the page can only ever be exactly as wide as the box); the
 * cleanup script is injected EARLY via onProgressChanged (from
 * 60%) as well as onPageFinished, so the header/unmute/captions
 * are hidden before the video starts; the script now reports the
 * video's real size (videoWidth/videoHeight) through the NfPlayer
 * bridge and the box resizes itself to the video's own aspect
 * ratio (16:9 landscape, 9:16 vertical, fullscreen stays
 * fullscreen); it disables every text track (captions OFF) and
 * hides the CC button; it unmutes harder (also the mobile unmute
 * control, only while muted); and it watches the video's clock —
 * a playing video whose currentTime freezes for 10s triggers ONE
 * automatic reload, so a stalled video never sits black. The
 * script also logs the video's state ([NF] ...) to Logcat every
 * 5s (onConsoleMessage, tag NfPlayer) so the next diagnosis can
 * tell decoding apart from compositing at a glance.
 *
 * Layout follows YouTube's own watch page: the video plays on top
 * (YouTube's own player), and the video's title, channel and
 * views/date show directly below it, from the metadata call.
 * Playback needs no API key and is never gated on a metadata
 * call: the watch page loads straight from [videoKey]. The
 * title/channel/views below come from a best-effort videos.list
 * call (1 unit); when it fails, the player still plays and the
 * app's own [appTitle] shows.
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
    // True once the watch page itself has finished loading. The
    // spinner is only about the page — it never gates the video,
    // and it is never kept up waiting for a player callback,
    // because there is no player callback any more.
    var pageFinished by remember { mutableStateOf(false) }
    // True only if the watch page itself failed to load (main
    // frame). A failure inside one of the page's subframes is
    // YouTube's own problem, shown by YouTube inside the page —
    // it must not blank the player or show the app's error.
    var pageFailed by remember { mutableStateOf(false) }
    // Patch 30b — true once the page got its ONE automatic reload
    // (watchdog timeout or main-frame error). Reset per video, and
    // by a manual Retry, so every fresh attempt gets one reload.
    var autoRetried by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }
    // True when the WebView has history to go back to (the user
    // tapped a related video / the channel inside the player).
    // Back then goes back inside the player first, and only
    // leaves the screen when there is no history left.
    var canGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    // Patch 31 — auto aspect ratio: the video's own ratio, reported
    // by the <video> element once its metadata loads (16:9
    // landscape, 9:16 vertical, anything in between). Default 16:9
    // until the first report; reset per video.
    var videoAspect by remember { mutableStateOf(16f / 9f) }
    val fullscreenHandle = remember { PlayerFullscreenHandle() }

    // Metadata for the info row below the player — best effort only,
    // never gates playback.
    LaunchedEffect(videoKey) {
        pageFinished = false
        pageFailed = false
        autoRetried = false
        canGoBack = false
        videoAspect = 16f / 9f
        detail = null
        if (videoKey.isBlank()) return@LaunchedEffect
        detail = withContext(Dispatchers.IO) { YouTubeApi.getVideoDetail(videoKey) }
    }

    // Watchdog: if the watch page has neither finished nor failed
    // within 60s of being (re)loaded, reload it ONCE automatically
    // instead of showing the error — on a slow connection (the
    // screenshot showed 12.4 K/S) the heavy watch page simply
    // needs more than the old 20s, and a first load can stall.
    // Only if the reload also times out does the visible error
    // ("Couldn't load this video." + Retry) appear. The effect
    // restarts whenever any of its keys change, so a late load
    // cancels the pending timeout; and a late onPageFinished
    // clears pageFailed, so a stale error never sits over a
    // page that did render (exactly what the screenshot showed).
    LaunchedEffect(pageFinished, pageFailed, reloadNonce) {
        if (!pageFinished && !pageFailed) {
            delay(60_000)
            if (!pageFinished && !pageFailed) {
                if (!autoRetried) {
                    autoRetried = true
                    reloadNonce++
                } else {
                    pageFailed = true
                }
            }
        }
    }

    BackHandler(enabled = isFullscreen) {
        fullscreenHandle.hide?.invoke()
    }
    // Back inside the player first (related video / channel tap),
    // then out of the screen. Full-screen back takes precedence
    // (the handler above), so this one is disabled while
    // full-screen.
    BackHandler(enabled = !isFullscreen && canGoBack) {
        webViewRef?.goBack()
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
        // The player: the video's OWN aspect ratio (patch 31) —
        // 16:9 for a landscape video, 9:16 for a vertical one, so
        // the video is never cropped and never letterboxed by a
        // fixed box. The watch page autoplays, like the YouTube
        // site itself does when a video page opens.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(videoAspect)
                .background(Color.Black)
        ) {
            key(videoKey, reloadNonce) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            // Patch 27 — accept cookies, INCLUDING
                            // third-party cookies, BEFORE any content
                            // loads. The watch page is first-party
                            // youtube.com, so its own player cookies
                            // are allowed either way — but YouTube's
                            // consent interstitial and session flows
                            // still use cookies, and Chrome (where
                            // the same video always played) allows
                            // them. First-party cookies default to
                            // true; set explicitly anyway. Per-WebView
                            // policy, so it is set here in the factory
                            // for every player instance, before load.
                            CookieManager.getInstance().setAcceptCookie(true)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                CookieManager.getInstance()
                                    .setAcceptThirdPartyCookies(this, true)
                            }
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
                            // Patch 31 — OFF, see the file header:
                            // a wide viewport lets the page lay out
                            // wider than this box (dark bar + cropped
                            // title in every screenshot), and on this
                            // phone the video surface is positioned
                            // from the page layout — a mis-laid-out
                            // page leaves the surface outside the
                            // visible box, so the box stays black
                            // while the audio plays. With the wide
                            // viewport off, the layout viewport IS
                            // the WebView width, so the page can only
                            // ever be exactly as wide as the box.
                            // The injected device-width meta +
                            // overflow-x hidden + scroll-to-x=0 stay
                            // as well.
                            settings.useWideViewPort = false
                            settings.loadWithOverviewMode = false
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowContentAccess = true
                            // No setLayerType here (patch 24): the
                            // WebView stays on the window's normal
                            // hardware-accelerated rendering path — see
                            // the note above.
                            // Lets the watch page autoplay on load (the
                            // tap that opened the player is the user
                            // gesture, so it plays with sound).
                            // Patch 30 — this setting was already here
                            // (patch 29) and it is necessary but NOT
                            // enough: YouTube's own mobile player still
                            // starts an autoplaying video MUTED when the
                            // page load carries no fresh user gesture
                            // (the rewarded-ad dismiss sits between the
                            // tap and the load). The sound fix is the
                            // JS unmute in PLAYER_ONLY_CLEANUP_JS, run
                            // from onPageFinished above — this setting
                            // stays so the unmuted play() is allowed.
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    pageFinished = true
                                    // Patch 30b — a late finish clears a
                                    // watchdog error: if the page took
                                    // > 60s on a slow connection, the
                                    // error may already be showing over
                                    // a page that has now rendered (the
                                    // screenshot). The page is here now,
                                    // so the error goes away.
                                    pageFailed = false
                                    canGoBack = view?.canGoBack() == true
                                    // Patch 30 — the watch page is loaded;
                                    // now strip its chrome, hide its promo
                                    // banners and unmute the video (see
                                    // PLAYER_ONLY_CLEANUP_JS). The script
                                    // installs itself once and keeps
                                    // re-applying as YouTube builds the page.
                                    view?.evaluateJavascript(PLAYER_ONLY_CLEANUP_JS, null)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    canGoBack = view?.canGoBack() == true
                                    // Patch 30 — a related video / channel tap
                                    // navigates inside the player without a
                                    // full page load, so onPageFinished does
                                    // not fire again; re-apply the cleanup
                                    // (the script is a no-op reinstall and
                                    // just cleans + unmutes the new video).
                                    view?.evaluateJavascript(PLAYER_ONLY_CLEANUP_JS, null)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    // Only the watch page itself failing
                                    // counts: an error inside one of its
                                    // subframes (an ad, a suggestion) is
                                    // YouTube's own problem and must not
                                    // blank a playing video. And a late
                                    // error after the page finished must
                                    // not kill a video that is already
                                    // playing.
                                    if (request?.isForMainFrame == true && !pageFinished) {
                                        // Patch 30b — one automatic reload
                                        // on a main-frame error (a stalled
                                        // first load on a slow connection),
                                        // instead of failing straight away.
                                        // Only the second failure shows
                                        // the error UI.
                                        if (!autoRetried) {
                                            autoRetried = true
                                            reloadNonce++
                                        } else {
                                            pageFailed = true
                                        }
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    // Subframes (the player's own
                                    // machinery, ads, consent hops)
                                    // always load in place — never block
                                    // those, or the video source itself
                                    // is cut off before it reaches the
                                    // player. Only the main frame is
                                    // guarded: the WebView IS a YouTube
                                    // browser now, so any youtube.com
                                    // page (watch page, channel,
                                    // results, home) may load — that is
                                    // YouTube's own player behaving like
                                    // YouTube. Everything else on the
                                    // main frame is blocked: Google
                                    // sign-in, external links, app
                                    // deep-links (intent://, youtube://)
                                    // — the player never leaves YouTube.
                                    if (request?.isForMainFrame == false) return false
                                    val url = request?.url?.toString() ?: return true
                                    return !(url.startsWith("https://www.youtube.com/") ||
                                        url.startsWith("https://m.youtube.com/") ||
                                        url.startsWith("https://www.youtube-nocookie.com/") ||
                                        url.startsWith("https://consent.youtube.com/") ||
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

                                // Patch 31 — inject EARLY: on a slow
                                // connection the video starts playing
                                // (audio, TAP TO UNMUTE bar, header
                                // visible) long before onPageFinished
                                // fires, so the cleanup must already
                                // be installed by the time the player
                                // appears. The script is idempotent
                                // (a reinstall is a no-op), so
                                // injecting again at 100% and at
                                // onPageFinished is harmless.
                                private var progressInjected = false

                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    if (!progressInjected && newProgress >= 60) {
                                        progressInjected = true
                                        view?.evaluateJavascript(PLAYER_ONLY_CLEANUP_JS, null)
                                    }
                                }

                                // Patch 31 — the injected script logs
                                // the video's state ([NF] ...) to
                                // Logcat for diagnosis.
                                override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                                    val text = message?.message() ?: return false
                                    if (text.contains("[NF]")) Log.d("NfPlayer", text)
                                    return false
                                }
                            }
                            fullscreenHandle.hide = {
                                (webChromeClient as? WebChromeClient)?.onHideCustomView()
                            }
                            // Patch 31 — JS bridge (see PlayerJsBridge):
                            // reports the video's real size for the
                            // auto aspect-ratio box, and a stuck video
                            // for one automatic reload. Installed
                            // before the page loads, so the script can
                            // call it from its very first run.
                            addJavascriptInterface(
                                PlayerJsBridge(
                                    Handler(Looper.getMainLooper()),
                                    onVideoSize = { w, h ->
                                        if (w > 0 && h > 0) {
                                            val ratio = w.toFloat() / h.toFloat()
                                            if (ratio.isFinite()) {
                                                videoAspect = ratio.coerceIn(0.5f, 2.4f)
                                            }
                                        }
                                    },
                                    onVideoStuck = {
                                        if (!autoRetried) {
                                            autoRetried = true
                                            reloadNonce++
                                        }
                                    }
                                ),
                                "NfPlayer"
                            )
                            // Patch 29 — YouTube's OWN player: the
                            // watch page loads directly as this
                            // WebView's main frame. The nested iframe
                            // (patch 18) is gone: it needed a fake
                            // host-page origin to satisfy YouTube's
                            // embedder check (Error 153), its player
                            // JS needed third-party cookies (patch 27),
                            // and on this phone it still never rendered
                            // a picture. The watch page is a real
                            // top-level YouTube page, so none of that
                            // applies — it renders exactly like it
                            // does in Chrome, inside this box.
                            loadUrl(youtubeWatchUrl(videoKey))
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
            // Loading until the watch page itself finishes — the page
            // IS the player now, so pageFinished means the player
            // chrome is on screen. (Patch 26's iframe sentinels are
            // gone with the iframe: there is no subframe to confirm
            // any more.)
            if (!pageFinished && !pageFailed) {
                CircularProgressIndicator(
                    color = NewFlexCyan,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (pageFailed) {
                // The watch page itself could not load at all (no
                // network / page error) or hung past the 20s
                // watchdog. Retry reloads the watch page.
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
                            autoRetried = false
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

private fun safeVideoKey(videoKey: String): String =
    videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")

/**
 * Patch 30 — CSS/JS injected into the loaded YouTube watch page
 * (plain DOM/CSS manipulation of the page, NOT the YouTube IFrame
 * JS API: no YT.Player, no iframe_api, no enablejsapi anywhere).
 * Runs from onPageFinished and on every in-page navigation, and
 * keeps re-applying itself via a MutationObserver + interval while
 * the page builds (YouTube loads its sections progressively, and a
 * related-video tap navigates without a full page load).
 *
 * What it does, in three parts — one per complaint:
 * (1) Hides the page chrome: the <style> hides the watch page's
 * header (with the YouTube logo), the app-install / "Open in the
 * YouTube app" banner area, related videos, comments and every
 * below-player section, plus the player's own endscreen /
 * pause-overlay suggestions — so the 16:9 box shows ONLY the
 * video player with its own controls. Nothing inside #player /
 * #movie_player is touched. The text scan also hides any promo
 * banner by its words ("Try YouTube Premium", "Try it free",
 * "Open in the YouTube app", "Get the YouTube app", "Tap to
 * unmute", "Try the full video") no matter which element
 * YouTube wraps it in — it hides the outermost wrapper whose
 * text is exactly that promo text, never a larger section.
 * (2) Unmutes the video: mediaPlaybackRequiresUserGesture =
 * false (patch 29) only permits sound; YouTube's own mobile
 * player still starts an autoplaying video MUTED when the page
 * load carries no fresh user gesture. So the script clicks the
 * player's own unmute control when it is shown and sets the
 * <video> element muted=false, volume=1 — the video now starts
 * WITH sound, no tap. A video that never began (paused at
 * < 1s) is started once per video; a video the user paused
 * later is never force-resumed.
 * Patch 31 — additions to the same script: (a) captions OFF —
 * every text track is disabled on every run and the CC button is
 * hidden by CSS (.ytp-subtitles-button / .ytp-caption-button);
 * (b) sound ON, harder — the unmute click also tries any control
 * labelled Unmute (the mobile bar is not .ytp-unmute), and only
 * while the video is actually muted; (c) auto aspect ratio — the
 * script reports videoWidth/videoHeight through the NfPlayer JS
 * bridge whenever they change, and the Compose box resizes to
 * that ratio; (d) stuck detection — a playing video whose
 * currentTime freezes for 10s reports onVideoStuck for one
 * automatic reload; (e) diagnostics — the video's state is logged
 * ([NF] ...) every 5s for Logcat. The script is also injected
 * EARLY now (onProgressChanged from 60%), not only at
 * onPageFinished, because on a slow connection the video starts
 * before the page finishes.
 *
 * (3) Guards: the unmute runs at most every 400ms and the
 * banner text scan every 2s, so the observer never fights the
 * player; the style element is installed once per page.
 */
private const val PLAYER_ONLY_CLEANUP_JS = """
(function() {
  if (window.__nfCleanupInstalled) { if (window.__nfClean) window.__nfClean(); return; }
  window.__nfCleanupInstalled = true;
  var css = 'html,body{background:#000 !important;margin:0 !important;padding:0 !important;width:100% !important;max-width:100% !important;overflow-x:hidden !important;}' +
    'ytd-masthead,#masthead-container,#header,ytm-mobile-topbar,ytm-header,ytd-topbar,' +
    '#masthead,.ytm-app-install-banner,#app-install-banner,' +
    '#guide,ytd-mini-guide-renderer,#guide-content,ytd-guide-renderer,' +
    '#below,#secondary,#comments,ytd-comments,' +
    'ytd-watch-next-secondary-results-renderer,#related,' +
    'ytd-watch-metadata,#info,#meta{display:none !important;}' +
    'ytd-watch-flexy,#primary,#primary-inner{width:100% !important;max-width:100% !important;}' +
    '.ytp-endscreen-content,.ytp-pause-overlay,.ytp-ce-element,' +
    '.ytp-ce-covering-overlay,.ytp-ce-video{display:none !important;}' +
    '.ytp-unmute,.ytp-mute-button{display:none !important;}' +
    '.ytp-subtitles-button,.ytp-caption-button{display:none !important;}' +
    '#player,#player-container,ytd-player{margin:0 !important;width:100% !important;}';
  var st = document.createElement('style');
  st.id = 'nf-player-only';
  st.textContent = css;
  (document.head || document.documentElement).appendChild(st);
  try {
    var vp = document.querySelector('meta[name="viewport"]');
    if (vp) { vp.setAttribute('content', 'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no'); }
    else {
      var m = document.createElement('meta');
      m.setAttribute('name', 'viewport');
      m.setAttribute('content', 'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no');
      (document.head || document.documentElement).appendChild(m);
    }
  } catch (e3) {}
  var lastRun = 0;
  var lastBannerRun = 0;
  var lastLogAt = 0;
  window.__nfClean = function() {
    var now = Date.now();
    if (now - lastRun < 400) return;
    lastRun = now;
    try { if (window.scrollX !== 0) window.scrollTo(0, 0); } catch (e5) {}
    try {
      var v = document.querySelector('video');
      if (v) {
        if (v.currentSrc !== window.__nfVideoSrc) {
          window.__nfVideoSrc = v.currentSrc;
          window.__nfStarted = false;
          window.__nfVideoSize = '';
          window.__nfStuckReported = false;
          window.__nfStuckAt = 0;
          window.__nfLastTime = -1;
        }
        // Patch 31 — captions OFF: disable every text track, every
        // run (YouTube re-adds tracks when the video changes), so
        // no subtitles ever show.
        try {
          if (v.textTracks) {
            for (var ti = 0; ti < v.textTracks.length; ti++) {
              try { v.textTracks[ti].mode = 'disabled'; } catch (e6) {}
            }
          }
        } catch (e7) {}
        // Patch 31 — sound ON: only touch the controls while the
        // video is actually muted. The mobile page's unmute bar is
        // not '.ytp-unmute', so also try any control labelled
        // Unmute; then force the element itself unmuted.
        if (v.muted) {
          try {
            var un = document.querySelector('.ytp-unmute');
            if (un) { un.click(); }
            else {
              var btns = document.querySelectorAll('button[aria-label]');
              for (var bi = 0; bi < btns.length; bi++) {
                var lb = btns[bi].getAttribute('aria-label') || '';
                if (/unmute/i.test(lb)) { btns[bi].click(); break; }
              }
            }
          } catch (e8) {}
          v.muted = false;
          v.volume = 1;
        }
        // Patch 31 — auto aspect ratio: report the real video size
        // to the app (NfPlayer bridge) whenever it changes.
        if (v.videoWidth > 0 && v.videoHeight > 0) {
          var sz = v.videoWidth + 'x' + v.videoHeight;
          if (sz !== window.__nfVideoSize) {
            window.__nfVideoSize = sz;
            try { window.NfPlayer.onVideoSize(v.videoWidth, v.videoHeight); } catch (e9) {}
          }
        }
        // Patch 31 — stuck video: playing, but the clock frozen for
        // 10s (decodes nothing / stream stalled) — one reload.
        if (!v.paused && v.readyState >= 2) {
          if (v.currentTime === window.__nfLastTime) {
            if (!window.__nfStuckAt) window.__nfStuckAt = now;
            else if (now - window.__nfStuckAt > 10000 && !window.__nfStuckReported) {
              window.__nfStuckReported = true;
              try { window.NfPlayer.onVideoStuck(); } catch (e10) {}
            }
          } else {
            window.__nfLastTime = v.currentTime;
            window.__nfStuckAt = 0;
          }
        }
        // Patch 31 — diagnostics: video state to Logcat every 5s.
        if (now - lastLogAt > 5000) {
          lastLogAt = now;
          try { console.log('[NF] video ' + v.videoWidth + 'x' + v.videoHeight + ' t=' + v.currentTime.toFixed(1) + ' paused=' + v.paused + ' muted=' + v.muted + ' rs=' + v.readyState); } catch (e11) {}
        }
        if (v.paused && v.currentTime < 1 && !window.__nfStarted) {
          window.__nfStarted = true;
          var p = v.play();
          if (p && p.catch) p.catch(function() {});
        }
      }
    } catch (e) {}
    if (now - lastBannerRun < 2000) return;
    lastBannerRun = now;
    try {
      var rx = /try (it free|youtube premium|premium free|the full video)|open in (the )?youtube app|open app|get the (youtube )?app|tap to unmute|watch in the (youtube )?app/i;
      var els = document.querySelectorAll('body *');
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (el.childElementCount === 0 && el.textContent && rx.test(el.textContent)) {
          var n = el;
          var depth = 0;
          while (depth < 6 && n.parentElement && n.parentElement !== document.body &&
                 n.parentElement.textContent && n.parentElement.textContent.trim() === el.textContent.trim()) {
            n = n.parentElement;
            depth++;
          }
          n.style.display = 'none';
        }
      }
    } catch (e2) {}
  };
  window.__nfClean();
  if (window.MutationObserver) {
    new MutationObserver(function() { window.__nfClean(); }).observe(document.documentElement, { childList: true, subtree: true });
  }
  setInterval(function() { window.__nfClean(); }, 1500);
})();
"""

/**
 * Patch 29 — the full YouTube watch page for a video, loaded
 * directly as the WebView's main frame (the in-app player) and
 * used by "Watch on YouTube" (real Chrome). autoplay=1 asks the
 * watch page to start playing on load, the way the YouTube site
 * does when a video page opens; mediaPlaybackRequiresUserGesture
 * = false lets it start with sound after the tap that opened
 * the player. No embed URL, no iframe, no JS API — just the
 * YouTube page, the same player that runs on YouTube.
 */
private fun youtubeWatchUrl(videoKey: String): String =
    "https://www.youtube.com/watch?v=" + safeVideoKey(videoKey) + "&autoplay=1"
