package com.newflex.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.newflex.app.ui.theme.NewFlexNavy
import com.newflex.app.ui.theme.NewFlexWhite

/**
 * Opens any link inside the app — nothing leaves New Flex.
 * YouTube videos do NOT load here: they play inline, in place, in the
 * app's own embedded IFrame player (ui/YouTubePlayerScreen.kt). Any
 * other link (e.g. a social profile or a website page) loads in this
 * in-app WebView.
 * Full-screen video is supported; back first exits full-screen,
 * then goes back in page history, then leaves the screen.
 *
 * When [onApkDownload] is set (the website's Download page), tapping
 * an APK link does not leave the app either: the download is handed to
 * the app's own DownloadManager + FileProvider install flow, so the
 * install prompt opens automatically once the download finishes.
 */
private class FullscreenHandle {
    var hide: (() -> Unit)? = null
}

@Composable
fun InAppBrowserScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
    onApkDownload: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var webView by remember { mutableStateOf<WebView?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    // Plain holder (not state): assigned inside the WebView factory, read by BackHandler.
    val fullscreenHandle = remember { FullscreenHandle() }

    // WebView history back (only when not in full-screen).
    BackHandler(enabled = !isFullscreen && webView?.canGoBack() == true) {
        webView?.goBack()
    }
    // Full-screen back takes precedence.
    BackHandler(enabled = isFullscreen) {
        fullscreenHandle.hide?.invoke()
    }

    DisposableEffect(webView) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
        }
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
                text = title,
                color = NewFlexWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Lets embedded videos autoplay after the rewarded ad.
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = WebViewClient()
                    // APK links (e.g. the Download button on the website's
                    // Download page) are handed to the app's own download +
                    // install flow instead of leaving the app — the install
                    // prompt opens automatically when the download ends.
                    if (onApkDownload != null) {
                        setDownloadListener { downloadUrl, _, _, mimeType, _ ->
                            if (downloadUrl.endsWith(".apk", ignoreCase = true) ||
                                mimeType == "application/vnd.android.package-archive"
                            ) {
                                onApkDownload(downloadUrl)
                            }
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
                    loadUrl(url)
                }.also { webView = it }
            }
        )
    }
}
