package com.newflex.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.data.AppUpdateInfo
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Forced-update lock screen.
 *
 * Shown INSTEAD of the whole app when a newer version was published
 * more than 14 days ago and this build still hasn't updated: the user
 * cannot browse, log in, or open their account — everything routes
 * here. The one path out is "Download New Version", which opens the
 * website's Download page in the in-app browser; the APK download
 * then installs automatically inside the app.
 *
 * The lock does NOT delete or disable the Supabase account — it only
 * blocks use of the outdated app version. After updating, the same
 * account works again exactly as before.
 */
@Composable
fun UpdateLockScreen(
    info: AppUpdateInfo,
    onDownloadClick: () -> Unit
) {
    val releaseDate = info.publishedAtMillis?.let { millis ->
        SimpleDateFormat("d MMMM yyyy", Locale.US).format(Date(millis))
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.SystemUpdate,
            contentDescription = null,
            tint = NewFlexRed,
            modifier = Modifier.size(72.dp)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "This version has expired",
            color = NewFlexWhite,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "New Flex v${info.version} was released" +
                (if (releaseDate != null) " on $releaseDate" else "") +
                ". This old version stopped working 14 days after that " +
                "release, so please update to keep using the app.",
            color = NewFlexMuted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Your account is safe — nothing was deleted. After " +
                "updating, log in with the same account and everything " +
                "will be back.",
            color = NewFlexMuted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(32.dp))
        Button(
            onClick = onDownloadClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
        ) {
            Text(
                text = "Download New Version",
                color = NewFlexWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "The download page opens inside the app, and the new " +
                "version installs automatically once the download finishes.",
            color = NewFlexCyan,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
    }
}
