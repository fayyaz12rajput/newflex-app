package com.newflex.app.data

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.newflex.app.BuildConfig
import com.newflex.app.MainActivity
import com.newflex.app.R

/**
 * Firebase Cloud Messaging push notifications (Patch 35 / v1.6).
 *
 * Fayyaz sends pushes from Firebase Console → Messaging, targeted at
 * topic "new_releases" (subscribed in MainActivity) or a device token.
 * Guest-only app: no token is uploaded anywhere; the token is only
 * logged in debug builds so Fayyaz can copy it for a test send.
 *
 * Notification messages received while the app is in the background are
 * shown by the system automatically using the default channel/icon
 * meta-data in AndroidManifest. onMessageReceived covers foreground
 * delivery and data messages.
 */
class NewFlexMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, "FCM token: $token")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title
            ?: message.data["title"]
            ?: "New Flex"
        val body = message.notification?.body
            ?: message.data["body"]
            ?: return

        ReleaseNotifications.createChannel(this)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, ReleaseNotifications.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (ReleaseNotifications.hasPermission(this)) {
            NotificationManagerCompat.from(this)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        }
    }

    companion object {
        private const val TAG = "NewFlexFCM"
        const val TOPIC_NEW_RELEASES = "new_releases"
    }
}
