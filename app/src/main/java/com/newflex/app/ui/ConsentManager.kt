package com.newflex.app.ui

import android.app.Activity
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Google User Messaging Platform (UMP) consent for AdMob — required for
 * ads in the EEA/UK and good practice everywhere. The consent form is
 * shown on first launch only when it is required; afterwards the user can
 * change their choices any time from My Account > Privacy settings.
 * If the consent info update fails (e.g. no network) ads simply continue
 * non-personalised — nothing crashes and nothing blocks the app.
 */
object ConsentManager {

    /** Requests consent on first launch; shows the form only when required. */
    fun requestConsent(activity: Activity) {
        val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ -> }
            },
            { _ -> /* Consent update failed — ads continue as non-personalised. */ }
        )
    }

    /** Re-opens the privacy options form (My Account > Privacy settings). */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { _ -> }
    }
}
