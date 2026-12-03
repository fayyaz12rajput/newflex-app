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
 * - Interstitial: shown when the user opens a movie/show detail.
 * - Rewarded: shown before opening a trailer; the trailer opens after the ad
 *   is dismissed (or immediately if no ad is ready yet).
 * Both reload themselves after showing, so the next one is ready.
 */
object AdsManager {
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null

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
