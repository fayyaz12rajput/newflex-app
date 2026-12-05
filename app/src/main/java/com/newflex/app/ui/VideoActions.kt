package com.newflex.app.ui

import android.app.Activity
import android.widget.Toast

/**
 * Patch 32 — the in-app player is gone (it never rendered a picture
 * reliably on this phone, after patches 18–31). Videos now open in
 * YouTube's own player inside the app: a Chrome Custom Tab over
 * youtube.com/watch, with the back button returning to New Flex.
 * Nothing here ever opens the external YouTube app or an external
 * browser — if no Custom Tabs browser is available the video simply
 * does not open and the user is told why.
 *
 * Every video tap first runs the pre-video ad (AdsManager): a short
 * interstitial on every 4th tap (never blocking the video longer
 * than 15 seconds) and the longer rewarded ad only on every 16th
 * tap (never longer than 30 seconds). No ad may ever block the
 * video longer than its cap.
 */
fun youtubeWatchUrl(videoKey: String): String =
    "https://www.youtube.com/watch?v=" + safeVideoKey(videoKey) + "&autoplay=1"

private fun safeVideoKey(videoKey: String): String =
    videoKey.trim().replace("[^A-Za-z0-9_-]".toRegex(), "")

/**
 * Tap a video / trailer / full movie: stop any song audio that is
 * playing (two audios at once would overlap), run the pre-video ad,
 * then open the video in YouTube's own player inside the app.
 */
fun openVideoOnYouTube(activity: Activity?, videoKey: String) {
    if (activity == null) return
    SongAudioPlayer.stop()
    AdsManager.showPreVideoAd(activity) {
        val url = youtubeWatchUrl(videoKey)
        if (!openInCustomTab(activity, url)) {
            Toast.makeText(
                activity,
                "Couldn't open YouTube — please install Chrome.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
