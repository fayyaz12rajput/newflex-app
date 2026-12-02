package com.newflex.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/**
 * AdMob banner shown above the bottom navigation bar on the main tabs.
 * The ad unit ID comes from AdMob (Apps > New Flex > Ad units > New Flex Banner).
 * While the account is still being verified, AdMob may serve test/limited ads.
 */
const val ADMOB_BANNER_AD_UNIT_ID = "ca-app-pub-7211548122441212/9569780864"

@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = ADMOB_BANNER_AD_UNIT_ID
                loadAd(AdRequest.Builder().build())
            }
        }
    )
}
