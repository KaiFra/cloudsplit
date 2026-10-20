package de.flkaiser.cloudsplit.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.nextcloud.AvatarSource

/** Where the members shown below come from; set by screens of a project to load profile pictures. */
val LocalAvatarSource = compositionLocalOf<AvatarSource?> { null }

/**
 * Circle with the profile picture of the member's Nextcloud user ([userId]) if they uploaded one, else an
 * emoji or the first letter of [name], tinted with the member's color.
 *
 * @param source the project's server; defaults to [LocalAvatarSource].
 */
@Composable
fun Avatar(
    name: String,
    colorHex: String?,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    userId: String? = null,
    source: AvatarSource? = LocalAvatarSource.current,
    size: Dp = 40.dp,
) {
    val picture = if (emoji == null && userId != null && source != null) rememberProfilePicture(source, userId) else null
    val background = when {
        emoji != null -> MaterialTheme.colorScheme.secondaryContainer
        else -> parseColor(colorHex) ?: MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (background.luminance() > 0.5f) Color.Black else Color.White
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                text = emoji ?: name.trim().take(1).uppercase(),
                style = if (emoji != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = if (emoji != null) MaterialTheme.colorScheme.onSecondaryContainer else content,
            )
        }
    }
}

@Composable
private fun rememberProfilePicture(source: AvatarSource, userId: String): ImageBitmap? {
    // Previews have no app container.
    if (LocalInspectionMode.current) return null
    val loader = appContainer().avatarLoader
    val picture by produceState(loader.peek(source, userId), source, userId) {
        value = loader.load(source, userId)
    }
    return picture
}

fun parseColor(hex: String?): Color? {
    val value = hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or value)
}
