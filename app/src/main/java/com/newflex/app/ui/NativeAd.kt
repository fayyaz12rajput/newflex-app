package com.newflex.app.ui

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.newflex.app.R

/**
 * A native ad shown inside the home and music lists. It loads once and stays
 * hidden until the ad is ready, so an empty slot never shows.
 *
 * A failed load is logged (Logcat tag "NativeAd") and retried a few times
 * with a delay — previously one failure left the slot empty until the
 * user navigated away and back.
 */
@Composable
fun NativeAdBox(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var nativeAd by remember { mutableStateOf<NativeAd?>(null) }
    var loadAttempt by remember { mutableStateOf(0) }
    val retryHandler = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(loadAttempt) {
        val loader = AdLoader.Builder(context, ADMOB_NATIVE_AD_UNIT_ID)
            .forNativeAd { ad -> nativeAd = ad }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    nativeAd = null
                    Log.w(
                        "NativeAd",
                        "Native ad failed to load: code=${error.code} " +
                            "message=${error.message}"
                    )
                    if (loadAttempt < 3) {
                        retryHandler.postDelayed({ loadAttempt++ }, 30_000L)
                    }
                }
            })
            .build()
        loader.loadAd(AdRequest.Builder().build())
        onDispose {
            nativeAd?.destroy()
            retryHandler.removeCallbacksAndMessages(null)
        }
    }

    val ad = nativeAd ?: return
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            LayoutInflater.from(ctx).inflate(R.layout.ad_native, null) as NativeAdView
        },
        update = { view -> populateNativeAdView(ad, view) }
    )
}

private fun populateNativeAdView(nativeAd: NativeAd, adView: NativeAdView) {
    val headline = adView.findViewById<TextView>(R.id.ad_headline)
    headline.text = nativeAd.headline
    adView.headlineView = headline

    val body = adView.findViewById<TextView>(R.id.ad_body)
    if (nativeAd.body == null) {
        body.visibility = View.INVISIBLE
    } else {
        body.visibility = View.VISIBLE
        body.text = nativeAd.body
    }
    adView.bodyView = body

    val cta = adView.findViewById<Button>(R.id.ad_call_to_action)
    if (nativeAd.callToAction == null) {
        cta.visibility = View.INVISIBLE
    } else {
        cta.visibility = View.VISIBLE
        cta.text = nativeAd.callToAction
    }
    adView.callToActionView = cta

    val icon = adView.findViewById<ImageView>(R.id.ad_app_icon)
    if (nativeAd.icon == null) {
        icon.visibility = View.GONE
    } else {
        icon.setImageDrawable(nativeAd.icon?.drawable)
        icon.visibility = View.VISIBLE
    }
    adView.iconView = icon

    val media = adView.findViewById<MediaView>(R.id.ad_media)
    if (nativeAd.mediaContent == null) {
        media.visibility = View.GONE
    } else {
        media.visibility = View.VISIBLE
        media.setMediaContent(nativeAd.mediaContent)
    }
    adView.mediaView = media

    val advertiser = adView.findViewById<TextView>(R.id.ad_advertiser)
    if (nativeAd.advertiser == null) {
        advertiser.visibility = View.GONE
    } else {
        advertiser.text = nativeAd.advertiser
        advertiser.visibility = View.VISIBLE
    }
    adView.advertiserView = advertiser

    adView.setNativeAd(nativeAd)
}
