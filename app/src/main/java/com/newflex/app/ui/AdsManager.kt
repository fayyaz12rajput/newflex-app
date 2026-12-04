package com.newflex.app.ui

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

const val ADMOB_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-7211548122441212/3594207485"
const val ADMOB_REWARDED_AD_UNIT_ID = "ca-app-pub-7211548122441212/3478482409"
const val ADMOB_NATIVE_AD_UNIT_ID = "ca-app-pub-7211548122441212/6222571952"

/**
 * Full-screen ads for New Flex.
 * - Interstitial: shown only on every 10th detail open (counter, kept in
 *   SharedPreferences so it survives restarts), never on every tap.
 * - Rewarded: shown only on every 8th trailer/video-option click.
 *   The trailer/video opens after the ad is dismissed (or immediately
 *   if no ad is ready yet / when it is not an ad turn).
 * Both reload themselves after showing, so the next one is ready.
 * Banner + native ads are unchanged (non-intrusive).
 */
object AdsManager {
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null

    private const val PREFS = "newflex_ads"
    private const val KEY_DETAIL_COUNT = "detail_open_count"
    private const val KEY_TRAILER_COUNT = "trailer_click_count"
    private const val INTERSTITIAL_EVERY = 10
    private const val REWARDED_EVERY = 8

    /** Counts one event and returns the new total (persisted). */
    private fun nextCount(context: Context, key: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getInt(key, 0) + 1
        prefs.edit().putInt(key, next).apply()
        return next
    }

    fun loadInterstitial(context: Context) {
        InterstitialAd.load(
            context,
            ADMOB_INTERSTITIAL_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                }
            }
        )
    }

    fun showInterstitial(activity: Activity, onDone: () -> Unit) {
        // Only every 10th detail open shows an ad — the rest open straight away.
        if (nextCount(activity, KEY_DETAIL_COUNT) % INTERSTITIAL_EVERY != 0) {
            onDone()
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            onDone()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                loadInterstitial(activity)
                onDone()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                interstitialAd = null
                loadInterstitial(activity)
                onDone()
            }
        }
        ad.show(activity)
    }

    fun loadRewarded(context: Context) {
        RewardedAd.load(
            context,
            ADMOB_REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                }
            }
        )
    }

    fun showRewarded(activity: Activity, onDone: () -> Unit) {
        // Only every 8th trailer/video click shows an ad — the rest play straight away.
        if (nextCount(activity, KEY_TRAILER_COUNT) % REWARDED_EVERY != 0) {
            onDone()
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            onDone()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                loadRewarded(activity)
                onDone()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewardedAd = null
                loadRewarded(activity)
                onDone()
            }
        }
        // The reward itself is access to the trailer, which opens on dismiss.
        ad.show(activity) { }
    }
}
