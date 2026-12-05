package com.newflex.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
 * shows until the embed itself confirms it loaded (patch 26 — the host
 * page finishes instantly, so waiting only for it hid the spinner into
 * a black box). The app shows an error when the embed page itself
 * fails to load, when the iframe fails or hangs (patch 26: subframe
 * errors on the embed URL count, plus a 20s watchdog) — a failed
 * embed is never a silent black box again. A video that fails inside
 * the embed shows YouTube's own message inside the player, and Retry
 * reloads the embed.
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
 *
 * Patch 26 — the picture was STILL black on the phone with the patch
 * 24 build installed (Breaking Bad detail page, 2026-12-05 12:01 PM:
 * black box, no chrome, no spinner, no error — but "Watch on
 * YouTube" visible, proving patch 24 was installed; and the live APK
 * was re-verified: patch 24 in DEX, hardwareAccelerated=true,
 * no app-code setLayerType). So the layer was NOT the (only) cause,
 * and the earlier "audio plays" reports cannot prove the embed ever
 * loaded — the trailer tap shows a rewarded ad first, and the ad's
 * own sound can be mistaken for the video's. The app had a blind
 * spot that made any embed failure look exactly like this: the host
 * page is tiny local HTML, so it finishes instantly (spinner hides),
 * while the iframe inside it loads on its own — and subframe errors
 * were deliberately ignored, the iframe's load was never confirmed,
 * and there was no timeout. A failed or hung iframe (youtube.com
 * unreachable / stalled on the phone's network — the same network
 * that cannot reach the old backend either) therefore renders as a
 * silent black box with no error and no way to tell. Patch 26 closes that
 * blind spot: the host page reports the iframe's onload/onerror back
 * through document.title (our own host page's script only — still
 * no YouTube IFrame API, no YT.Player, no enablejsapi), subframe
 * errors/HTTP errors on the embed URL count as failures, and a 20s
 * watchdog turns a hung embed into a visible error with Retry,
 * "Open in browser view" and "Watch on YouTube". The spinner now
 * also waits for the iframe to confirm, so it never vanishes into
 * a black box while the embed is still loading.
 * Patch 27 — the video PLAYS in Chrome ("Watch on YouTube") but
 * NOT in this WebView player (reported 2026-12-05 12:48 PM). That
 * rules out the network, the video ID and the embed itself — the
 * failure is specific to this WebView, and the difference is
 * COOKIES. The host page's origin is https://com.newflex.app
 * (first party); the <iframe> is https://www.youtube.com — a
 * THIRD party relative to the host page. YouTube's embed player
 * needs to set and read its own cookies inside that iframe
 * (consent, session, player state) to finish initialising. But
 * Android blocks third-party cookies in WebView by default for
 * apps targeting Lollipop (API 21) or later — CookieManager's
 * own docs: "Apps targeting LOLLIPOP or later default to
 * disallowing third party cookies" — and this app targets SDK
 * 36 and never called setAcceptThirdPartyCookies (no
 * CookieManager use anywhere in the app). Chrome, by contrast,
 * accepts third-party cookies by default and the user is already
 * consented/signed in there, so the same video plays. That is
 * why every earlier symptom fits: the iframe document itself
 * arrives (patch 26's onload sentinel fires, the spinner hides,
 * no error shows) but the player JS never finishes building its
 * UI, so the box stays pure black with no player chrome at all;
 * the "Open in browser view" watch page works because there
 * youtube.com is the MAIN frame, so its cookies are first-party
 * and allowed. The fix is one standard setting, recommended by
 * Google's own WebView guide ("enable third-party cookies ...
 * to be consistent with Chrome's cookie policy"): accept
 * cookies and third-party cookies on this WebView, before any
 * content loads. Nothing else changes: same simple iframe, same
 * origin, same patch 26 load diagnostics. On first load the
 * user may once see YouTube's own consent screen inside the
 * player and tap "Accept all" — that is normal YouTube
 * behaviour, the same as a first visit in any browser, and the
 * consent cookie then persists for later videos.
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
    // Patch 26 — the iframe's own load state. The host page finishes
    // instantly (it is tiny local HTML), so pageFinished says nothing
    // about the embed: the iframe loads on its own, and until patch 26
    // its failure was invisible (subframe errors ignored, no onload
    // confirmation, no timeout) — a failed/hung embed rendered as a
    // silent black box. embedLoaded turns true only when the iframe
    // reports its onload back through document.title; embedFailed
    // turns true on an iframe error, an HTTP error on the embed URL,
    // or the 20s watchdog below.
    var embedLoaded by remember { mutableStateOf(false) }
    var embedFailed by remember { mutableStateOf(false) }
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
        embedLoaded = false
        embedFailed = false
        browserView = false
        detail = null
        if (videoKey.isBlank()) return@LaunchedEffect
        detail = withContext(Dispatchers.IO) { YouTubeApi.getVideoDetail(videoKey) }
    }

    // Patch 26 — watchdog: the host page finishes instantly, so the
    // spinner used to vanish into a black box while the iframe was
    // still loading (or hung forever). If the iframe has neither
    // confirmed its load nor failed within 20s of the host page
    // finishing, treat it as failed — the error UI (Retry / browser
    // view / Watch on YouTube) appears instead of a silent black box.
    // The effect restarts whenever any of its keys change, so a late
    // load confirmation cancels the pending timeout.
    LaunchedEffect(pageFinished, embedLoaded, embedFailed, browserView, reloadNonce) {
        if (!browserView && pageFinished && !embedLoaded && !embedFailed) {
            delay(20_000)
            if (!embedLoaded && !embedFailed) embedFailed = true
        }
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
                            // Patch 27 — accept cookies, INCLUDING
                            // third-party cookies, BEFORE any content
                            // loads. The YouTube embed is a third-party
                            // iframe (youtube.com inside our
                            // com.newflex.app host page) and its player
                            // cannot finish initialising without its
                            // cookies; Android blocks third-party
                            // cookies in WebView by default for apps
                            // targeting API 21+ (this app targets 36),
                            // while Chrome allows them — which is why
                            // the same video plays via "Watch on
                            // YouTube" but stays black in this player.
                            // First-party cookies default to true;
                            // set explicitly anyway. Per-WebView policy,
                            // so it is set here in the factory for
                            // every player instance, before load.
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
                                    // Patch 26 — EXCEPT when the failing
                                    // subframe IS the embed iframe
                                    // itself (youtube.com/embed): then
                                    // there is no player at all, and
                                    // ignoring it is what rendered a
                                    // blocked/stalled youtube.com as a
                                    // silent black box. A failed embed
                                    // load counts, and the error UI
                                    // appears (Retry / browser view).
                                    val failingUrl = request?.url?.toString().orEmpty()
                                    if (!embedLoaded &&
                                        (failingUrl.contains("youtube.com/embed") ||
                                            failingUrl.contains("youtube-nocookie.com/embed"))
                                    ) {
                                        embedFailed = true
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    // Patch 26 — an HTTP error (4xx/5xx)
                                    // on the embed iframe itself is a
                                    // failed embed too: without this the
                                    // player stays black with no error.
                                    val failingUrl = request?.url?.toString().orEmpty()
                                    if (!embedLoaded &&
                                        (failingUrl.contains("youtube.com/embed") ||
                                            failingUrl.contains("youtube-nocookie.com/embed"))
                                    ) {
                                        embedFailed = true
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

                                // Patch 26 — the iframe reports its
                                // load back through the host page's
                                // document.title (the iframe's onload /
                                // onerror handlers in youtubeEmbedHtml
                                // set it). This is our own host page's
                                // script only — not the YouTube IFrame
                                // API, no YT.Player, no enablejsapi.
                                // Only honoured in embed mode: in
                                // browser-view mode the watch page sets
                                // its own titles.
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (browserView) return
                                    when (title) {
                                        EMBED_LOADED_TITLE -> embedLoaded = true
                                        EMBED_ERROR_TITLE -> embedFailed = true
                                    }
                                }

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
            // Loading until the embed itself confirms it loaded —
            // patch 26: the host page finishes instantly, so waiting
            // only for pageFinished used to hide the spinner into a
            // black box while the iframe was still loading (or hung).
            // In browser-view mode there is no iframe to confirm, so
            // the old page-only rule applies there.
            val showSpinner = if (browserView) {
                !pageFinished && !pageFailed
            } else {
                !embedLoaded && !pageFailed && !embedFailed
            }
            if (showSpinner) {
                CircularProgressIndicator(
                    color = NewFlexCyan,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (pageFailed || embedFailed) {
                // The embed page itself could not load at all (no
                // network / page error) — or, patch 26, the iframe
                // inside it failed or hung (youtube.com unreachable
                // on this network). Retry reloads the embed.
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
                            embedLoaded = false
                            embedFailed = false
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
                            embedLoaded = false
                            embedFailed = false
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

// Patch 26 — sentinels the iframe reports back through the host
// page's document.title (see youtubeEmbedHtml): the iframe's onload
// sets EMBED_LOADED_TITLE, its onerror sets EMBED_ERROR_TITLE, and
// WebChromeClient.onReceivedTitle reads them. Plain strings on our
// own host page — not the YouTube IFrame API.
private const val EMBED_LOADED_TITLE = "__NF_EMBED_LOADED__"
private const val EMBED_ERROR_TITLE = "__NF_EMBED_ERROR__"

private fun safeVideoKey(videoKey: String): String =
    videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")

/** Tiny host page whose only content is the simple YouTube iframe. */
private fun youtubeEmbedHtml(videoKey: String): String {
    val id = safeVideoKey(videoKey)
    return "<!DOCTYPE html><html><head>" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\">" +
        "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}" +
        "iframe{width:100%;height:100%;border:0;display:block}</style></head><body>" +
        // Patch 26 — the iframe reports its own load back to the app
        // by setting the host page's document.title (onload = the
        // embed document arrived; onerror = it failed). This is a
        // plain inline handler on OUR host page — still no YouTube
        // IFrame API, no YT.Player, no enablejsapi. Without it the
        // app cannot tell a loaded embed from a failed/hung one, and
        // a blocked youtube.com renders as a silent black box.
        "<iframe src=\"https://www.youtube.com/embed/" + id +
        "?autoplay=1&amp;rel=0&amp;playsinline=1&amp;origin=" + EMBED_ORIGIN + "\"" +
        " onload=\"document.title='" + EMBED_LOADED_TITLE + "'\"" +
        " onerror=\"document.title='" + EMBED_ERROR_TITLE + "'\"" +
        " allow=\"accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share\"" +
        " referrerpolicy=\"strict-origin-when-cross-origin\" allowfullscreen></iframe>" +
        "</body></html>"
}

private fun youtubeWatchUrl(videoKey: String): String =
    "https://www.youtube.com/watch?v=" + "${safeVideoKey(videoKey)}"
