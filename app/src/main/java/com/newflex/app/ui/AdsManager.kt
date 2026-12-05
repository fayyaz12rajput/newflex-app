package com.newflex.app.ui

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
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
 *
 * ALWAYS ON: ads stay enabled in every build variant — the APK/sideload
 * build, the Play Store build, and any future store build. Never disable
 * ads or strip the ad code for a variant. (The Amazon Appstore rejection
 * was about their policy on the ad libraries, not a reason to remove ads
 * from our own builds; that store decision is still pending with the user.)
 *
 * Patch 32 ad policy (per Muhammad):
 * - Pre-video ad: every video tap counts. On every 4th tap a SHORT
 *   interstitial shows before the video opens; on every 16th tap the
 *   LONGER rewarded ad shows instead. All other taps open the video
 *   straight away.
 * - Duration caps (enforced app-side, because the network sets the
 *   creative's own length): a normal ad may never block the video
 *   longer than 15 seconds (5s / 10s / 15s ads), and the rare long ad
 *   never longer than 30 seconds. If the ad is still showing when its
 *   cap is reached, the video opens anyway — onDone fires exactly
 *   once, and the ad's later dismiss is a no-op. No ad bigger than
 *   30 seconds may ever block the user.
 * - Detail-open interstitial: every 5th detail open (was every 10th).
 * - Banner + native ads are unchanged (non-intrusive); banners also
 *   auto-refresh with a fresh ad every 2 minutes (see BannerAd).
 *
 * Both full-screen ad formats reload themselves after showing, so the
 * next one is ready.
 *
 * Load failures are retried with backoff and logged (Logcat tag
 * "AdsManager"): a single failed load at startup used to mean no ads
 * for the whole session, which is why ads could silently never appear
 * while AdMob was still in "Limited ad serving" (no fill). A failed
 * load now retries, and asking to show an ad when none is ready triggers
 * a fresh load for the next attempt.
 */
object AdsManager {
    private const val TAG = "AdsManager"

    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null

    private const val PREFS = "newflex_ads"
    private const val KEY_DETAIL_COUNT = "detail_open_count"
    private const val KEY_VIDEO_TAP_COUNT = "video_tap_count"
    // Detail-open interstitial: every 5th detail open (patch 32 —
    // slightly more ads than the old every-10th).
    private const val INTERSTITIAL_EVERY = 5
    // Pre-video ads (patch 32): a short interstitial on every 4th
    // video tap; the longer rewarded ad only on every 16th tap
    // (16 is inside the allowed 10–20 range).
    private const val SHORT_AD_EVERY = 4
    private const val LONG_AD_EVERY = 16
    // Blocking caps: normal ads never hold the video longer than
    // 15s; the rare long ad never longer than 30s. Nothing bigger
    // than 30s may ever run.
    private const val SHORT_AD_CAP_MS = 15_000L
    private const val LONG_AD_CAP_MS = 30_000L

    /** Counts one event and returns the new total (persisted). */
    private fun nextCount(context: Context, key: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getInt(key, 0) + 1
        prefs.edit().putInt(key, next).apply()
        return next
    }

    // ---- Load-failure retry (backoff) -------------------------------------
    // AdMob returns no fill (error code 3) while the app is in "Limited ad
    // serving" / under review, and a load can also fail with no network at
    // startup. Without a retry the ad stays null for the whole session.
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val MAX_LOAD_RETRIES = 4
    private const val RETRY_BASE_DELAY_MS = 30_000L
    private var interstitialLoading = false
    private var rewardedLoading = false
    private var interstitialRetries = 0
    private var rewardedRetries = 0

    private fun scheduleInterstitialRetry(context: Context) {
        if (interstitialRetries >= MAX_LOAD_RETRIES) {
            Log.w(TAG, "Interstitial: giving up after $MAX_LOAD_RETRIES retries")
            return
        }
        interstitialRetries++
        val delay = RETRY_BASE_DELAY_MS * interstitialRetries
        Log.w(TAG, "Interstitial: retry $interstitialRetries in ${delay / 1000}s")
        mainHandler.postDelayed({ loadInterstitial(context) }, delay)
    }

    private fun scheduleRewardedRetry(context: Context) {
        if (rewardedRetries >= MAX_LOAD_RETRIES) {
            Log.w(TAG, "Rewarded: giving up after $MAX_LOAD_RETRIES retries")
            return
        }
        rewardedRetries++
        val delay = RETRY_BASE_DELAY_MS * rewardedRetries
        Log.w(TAG, "Rewarded: retry $rewardedRetries in ${delay / 1000}s")
        mainHandler.postDelayed({ loadRewarded(context) }, delay)
    }

    fun loadInterstitial(context: Context) {
        if (interstitialLoading) return
        interstitialLoading = true
        InterstitialAd.load(
            context,
            ADMOB_INTERSTITIAL_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialLoading = false
                    interstitialRetries = 0
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialLoading = false
                    interstitialAd = null
                    Log.w(
                        TAG,
                        "Interstitial failed to load: code=${error.code} " +
                            "message=${error.message}"
                    )
                    scheduleInterstitialRetry(context.applicationContext)
                }
            }
        )
    }

    fun showInterstitial(activity: Activity, onDone: () -> Unit) {
        // Only every 5th detail open shows an ad — the rest open straight away.
        if (nextCount(activity, KEY_DETAIL_COUNT) % INTERSTITIAL_EVERY != 0) {
            onDone()
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            // No ad ready (load failed or not filled yet) — start a fresh
            // load so the next detail open has a chance, and continue.
            loadInterstitial(activity)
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
        if (rewardedLoading) return
        rewardedLoading = true
        RewardedAd.load(
            context,
            ADMOB_REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedLoading = false
                    rewardedRetries = 0
                    rewardedAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedLoading = false
                    rewardedAd = null
                    Log.w(
                        TAG,
                        "Rewarded failed to load: code=${error.code} " +
                            "message=${error.message}"
                    )
                    scheduleRewardedRetry(context.applicationContext)
                }
            }
        )
    }

    /**
     * Pre-video ad (patch 32): called on every video tap. Counts the
     * tap and decides which ad, if any, runs before the video opens:
     * every 16th tap the longer rewarded ad (up to 30s), every 4th
     * tap a short interstitial (up to 15s), every other tap no ad.
     * onDone fires exactly once — either when the ad is dismissed /
     * fails, or when its cap is reached (the video then opens over
     * the still-showing ad). If no ad is ready, the video opens
     * straight away and a fresh load starts for the next tap.
     */
    fun showPreVideoAd(activity: Activity?, onDone: () -> Unit) {
        if (activity == null) {
            onDone()
            return
        }
        val count = nextCount(activity, KEY_VIDEO_TAP_COUNT)
        when {
            count % LONG_AD_EVERY == 0 ->
                showCappedFullScreenAd(activity, useRewarded = true, capMs = LONG_AD_CAP_MS, onDone = onDone)
            count % SHORT_AD_EVERY == 0 ->
                showCappedFullScreenAd(activity, useRewarded = false, capMs = SHORT_AD_CAP_MS, onDone = onDone)
            else -> onDone()
        }
    }

    /**
     * Shows one full-screen ad with a hard blocking cap. The ad's own
     * creative length is set by the network; the cap is about how long
     * it may hold the user back — at the cap the video opens anyway.
     */
    private fun showCappedFullScreenAd(
        activity: Activity,
        useRewarded: Boolean,
        capMs: Long,
        onDone: () -> Unit
    ) {
        val rewarded = if (useRewarded) rewardedAd else null
        val interstitial = if (!useRewarded) interstitialAd else null
        if ((useRewarded && rewarded == null) || (!useRewarded && interstitial == null)) {
            // No ad ready — start a fresh load for the next tap and
            // open the video straight away.
            if (useRewarded) loadRewarded(activity) else loadInterstitial(activity)
            onDone()
            return
        }
        var done = false
        val capRunnable = Runnable {
            if (!done) {
                done = true
                Log.d(TAG, "Ad cap reached (${capMs / 1000}s) — opening video anyway")
                onDone()
            }
        }
        mainHandler.postDelayed(capRunnable, capMs)
        val finish: () -> Unit = {
            if (!done) {
                done = true
                mainHandler.removeCallbacks(capRunnable)
                onDone()
            }
        }
        val callback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                if (useRewarded) {
                    rewardedAd = null
                    loadRewarded(activity)
                } else {
                    interstitialAd = null
                    loadInterstitial(activity)
                }
                finish()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                if (useRewarded) {
                    rewardedAd = null
                    loadRewarded(activity)
                } else {
                    interstitialAd = null
                    loadInterstitial(activity)
                }
                finish()
            }
        }
        if (useRewarded) {
            rewarded!!.fullScreenContentCallback = callback
            // The reward itself is access to the video, which opens on
            // dismiss (or at the 30s cap, whichever comes first).
            rewarded.show(activity) { }
        } else {
            interstitial!!.fullScreenContentCallback = callback
            interstitial.show(activity)
        }
    }
}
