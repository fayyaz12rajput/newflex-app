package com.newflex.app.ui

import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * AdMob banner shown above the bottom navigation bar on the main tabs.
 * The ad unit ID comes from AdMob (Apps > New Flex > Ad units > New Flex Banner).
 * While the account is still being verified, AdMob may serve test/limited ads.
 *
 * A failed load used to leave the banner empty for the whole session —
 * it now logs the failure (Logcat tag "BannerAd") and retries with
 * backoff, so the banner appears once AdMob starts filling.
 */
const val ADMOB_BANNER_AD_UNIT_ID = "ca-app-pub-7211548122441212/9844755219"

@Composable
fun BannerAd(modifier: Modifier = Modifier) {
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
        }
    )
}
