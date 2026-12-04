package com.newflex.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexNavyLight

/**
 * Social brand icons — icons ONLY, no text names, as shown on profiles.
 * The official brand SVGs could not be fetched into this build, so
 * YouTube / Facebook / Instagram are hand-drawn brand-style vectors
 * (short, simple paths in the brands' colours); TikTok uses a music
 * note and Website a globe from the Material icon set. They are
 * recognisable at profile size and render without any asset files.
 * Tapping an icon opens that link INSIDE the app (Custom Tabs with a
 * WebView fallback), never in an external browser.
 */

enum class SocialPlatform { YOUTUBE, FACEBOOK, INSTAGRAM, TIKTOK, WEBSITE }

private fun vector(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    ).apply(build).build()

private fun ImageVector.Builder.simplePath(data: String, fill: Color): ImageVector.Builder =
    path(fill = SolidColor(fill)) {
        addPathNodes(PathParser().parsePathString(data).toNodes())
    }

/** Red rounded play button (YouTube) with a white play triangle. */
val YouTubeIcon: ImageVector = vector("YouTube") {
    simplePath(
        "M7.5 5 H16.5 A2.5 2.5 0 0 1 19 7.5 V16.5 A2.5 2.5 0 0 1 16.5 19 " +
            "H7.5 A2.5 2.5 0 0 1 5 16.5 V7.5 A2.5 2.5 0 0 1 7.5 5 Z",
        Color(0xFFFF0000)
    )
    simplePath("M10 9.5 L15.5 12 L10 14.5 Z", Color.White)
}

/** Blue circle with a white "f" (Facebook). */
val FacebookIcon: ImageVector = vector("Facebook") {
    simplePath(
        "M12 2 A10 10 0 1 1 12 22 A10 10 0 1 1 12 2 Z",
        Color(0xFF1877F2)
    )
    simplePath(
        "M13.5 21 V14 H15.8 L16.2 11 H13.5 V9.3 C13.5 8.4 13.8 7.8 14.9 7.8 " +
            "H16.3 V5.1 C16 5.1 15.2 5 14.3 5 C12.4 5 11.1 6.2 11.1 8.9 " +
            "V11 H8.5 V14 H11.1 V21 Z",
        Color.White
    )
}

/** Pink camera outline with lens and dot (Instagram). */
val InstagramIcon: ImageVector = vector("Instagram") {
    path(
        stroke = SolidColor(Color(0xFFE1306C)),
        strokeLineWidth = 1.8f
    ) {
        addPathNodes(
            PathParser().parsePathString(
                "M7 5.5 H17 A1.5 1.5 0 0 1 18.5 7 V17 A1.5 1.5 0 0 1 17 18.5 " +
                    "H7 A1.5 1.5 0 0 1 5.5 17 V7 A1.5 1.5 0 0 1 7 5.5 Z"
            ).toNodes()
        )
    }
    path(
        stroke = SolidColor(Color(0xFFE1306C)),
        strokeLineWidth = 1.8f
    ) {
        addPathNodes(
            PathParser().parsePathString(
                "M12 9 A3 3 0 1 1 12 15 A3 3 0 1 1 12 9 Z"
            ).toNodes()
        )
    }
    simplePath(
        "M16.6 7.4 A0.9 0.9 0 1 1 16.6 9.2 A0.9 0.9 0 1 16.6 7.4 Z",
        Color(0xFFE1306C)
    )
}

/** One 44dp circular icon button for a social link (icon only, no text). */
@Composable
fun SocialIconButton(platform: SocialPlatform, onClick: () -> Unit) {
    val (icon, tint, label) = when (platform) {
        SocialPlatform.YOUTUBE -> Triple(YouTubeIcon, Color.Unspecified, "YouTube")
        SocialPlatform.FACEBOOK -> Triple(FacebookIcon, Color.Unspecified, "Facebook")
        SocialPlatform.INSTAGRAM -> Triple(InstagramIcon, Color.Unspecified, "Instagram")
        SocialPlatform.TIKTOK -> Triple(Icons.Filled.MusicNote, Color.White, "TikTok")
        SocialPlatform.WEBSITE -> Triple(Icons.Filled.Language, NewFlexCyan, "Website")
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(NewFlexNavyLight)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

/** A row of icon-only social buttons for the links that are set. */
@Composable
fun SocialLinksRow(
    links: List<Pair<SocialPlatform, String>>,
    onOpenLink: (String) -> Unit
) {
    val visible = links.filter { it.second.isNotBlank() }
    if (visible.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        visible.forEach { (platform, rawUrl) ->
            SocialIconButton(platform) {
                val url = rawUrl.trim()
                if (url.isBlank()) return@SocialIconButton
                val full = if (url.startsWith("http://") || url.startsWith("https://")) url
                else "https://$url"
                onOpenLink(full)
            }
        }
    }
}
