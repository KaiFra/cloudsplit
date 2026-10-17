package de.flkaiser.cloudsplit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Circle with an emoji or the first letter of [name], tinted with the member's color. */
@Composable
fun Avatar(name: String, colorHex: String?, modifier: Modifier = Modifier, emoji: String? = null, size: Dp = 40.dp) {
    val background = when {
        emoji != null -> MaterialTheme.colorScheme.secondaryContainer
        else -> parseColor(colorHex) ?: MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (background.luminance() > 0.5f) Color.Black else Color.White
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji ?: name.trim().take(1).uppercase(),
            style = if (emoji != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            color = if (emoji != null) MaterialTheme.colorScheme.onSecondaryContainer else content,
        )
    }
}

fun parseColor(hex: String?): Color? {
    val value = hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or value)
}
