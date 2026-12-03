package com.newflex.app.ui

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.graphics.toArgb
import com.newflex.app.ui.theme.NewFlexNavy

/**
 * Opens a link in Chrome Custom Tabs — real Chrome running inside New Flex.
 * YouTube videos play without any YouTube login, just like opening them in
 * Chrome, and the back button returns to the app.
 * Returns false when no Custom Tabs browser is available, so the caller can
 * fall back to the in-app WebView player instead.
 */
fun openInCustomTab(context: Context, url: String): Boolean {
    return try {
        val packageName = CustomTabsClient.getPackageName(context, null) ?: return false
        val intent = CustomTabsIntent.Builder()
            .setToolbarColor(NewFlexNavy.toArgb())
            .setShowTitle(true)
            .build()
        intent.intent.setPackage(packageName)
        intent.launchUrl(context, Uri.parse(url))
        true
    } catch (_: Exception) {
        false
    }
}
