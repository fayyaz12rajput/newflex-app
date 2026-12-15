package com.newflex.app.ui

import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import kotlinx.coroutines.delay

/**
 * AdMob banner shown in the page body of every screen (never in the
 * header or footer). The ad unit ID comes from AdMob (Apps > New Flex
 * > Ad units > New Flex Banner). While the account is still being
 * verified, AdMob may serve test/limited ads.
 *
 * A failed load used to leave the banner empty for the whole session —
 * it now logs the failure (Logcat tag "BannerAd") and retries with
 * backoff, so the banner appears once AdMob starts filling.
 *
 * Patch 32 — auto-refresh: while the banner is on screen, a fresh ad
 * loads in its place every 1 minute (60s, AdMob minimum), for as long as the app
 * is open. The refresh loop is tied to this composable, so it stops
 * when the screen leaves the composition. 120s is above AdMob's 60s
 * minimum refresh guidance.
 */
const val ADMOB_BANNER_AD_UNIT_ID = "ca-app-pub-7211548122441212/9844755219"

/** Fresh ad in every banner slot every 2 minutes (patch 32). */
private const val BANNER_REFRESH_MS = 60_000L

@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    var adView by remember { mutableStateOf<AdView?>(null) }

    LaunchedEffect(adView) {
        val view = adView ?: return@LaunchedEffect
        while (true) {
            delay(BANNER_REFRESH_MS)
            view.loadAd(AdRequest.Builder().build())
        }
    }

    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = ADMOB_BANNER_AD_UNIT_ID
                adListener = object : AdListener() {
                    var retries = 0

                    override fun onAdLoaded() {
                        retries = 0
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w(
                            "BannerAd",
                            "Banner failed to load: code=${error.code} " +
                                "message=${error.message}"
                        )
                        if (retries < 4) {
                            retries++
                            postDelayed(
                                { loadAd(AdRequest.Builder().build()) },
                                30_000L * retries
                            )
                        }
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        },
        update = { view -> adView = view }
    )
}
