package com.newflex.app.ui

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Patch 32 — songs play AUDIO ONLY, with no player UI anywhere.
 *
 * There is no visible player: one tiny (1dp) hidden WebView lives at
 * the app root (AudioPlayerHost, placed in MainActivity next to the
 * nav graph, so it survives moving between screens) and loads the
 * song's YouTube watch page with autoplay. The video picture is
 * never shown — only its audio comes out, which is the part that
 * always worked reliably. Tap a song and its audio starts; tap it
 * again (or another song) and it stops / switches.
 *
 * The playing state is shared (SongAudioPlayer.currentKey) so every
 * screen shows the same song as playing. Opening a video stops the
 * audio first (see openVideoOnYouTube) so the song and the video
 * never play over each other.
 */
object SongAudioPlayer {
    private val _currentKey = MutableStateFlow<String?>(null)
    val currentKey: StateFlow<String?> = _currentKey.asStateFlow()

    fun play(key: String) {
        _currentKey.value = key
    }

    fun stop() {
        _currentKey.value = null
    }

    fun toggle(key: String) {
        _currentKey.value = if (_currentKey.value == key) null else key
    }
}

@Composable
fun AudioPlayerHost() {
    var webView by remember { mutableStateOf<WebView?>(null) }
    val key by SongAudioPlayer.currentKey.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }

    // Load the requested song's audio (or stop it) whenever the
    // requested song — or the WebView itself — changes.
    LaunchedEffect(key, webView) {
        val view = webView ?: return@LaunchedEffect
        // Patch 32d: capture the delegated property into a local val
        // first — the compiler cannot smart-cast a delegated
        // property, so `key` stays nullable after isNullOrBlank().
        val k = key
        if (k.isNullOrBlank()) {
            view.stopLoading()
            view.loadUrl("about:blank")
            view.onPause()
        } else {
            view.onResume()
            view.loadUrl(youtubeWatchUrl(k))
        }
    }

    AndroidView(
        modifier = Modifier.size(1.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // Audio must start on tap, with no extra gesture.
                settings.mediaPlaybackRequiresUserGesture = false
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance()
                    .setAcceptThirdPartyCookies(this, true)
                webViewClient = WebViewClient()
            }.also { webView = it }
        }
    )
}
