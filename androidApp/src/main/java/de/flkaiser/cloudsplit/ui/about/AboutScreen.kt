package de.flkaiser.cloudsplit.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.BuildConfig
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

private object AboutLinks {
    const val REPOSITORY = "https://github.com/KaiFra/cloudsplit"
    const val RELEASES = "$REPOSITORY/releases"
    const val LICENSE = "$REPOSITORY/blob/main/LICENSE"
    const val MONEYBUSTER = "https://gitlab.com/eneiluj/moneybuster"
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AboutContent(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        isDebug = BuildConfig.DEBUG,
        onBack = onBack,
        onOpenLink = { uriHandler.openUri(it) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutContent(
    versionName: String,
    versionCode: Int,
    isDebug: Boolean,
    onBack: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppIcon(size = 96.dp)
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            // Selectable so it can be copied into a bug report.
            SelectionContainer {
                Text(
                    buildString {
                        append(stringResource(R.string.about_version, versionName, versionCode))
                        if (isDebug) append(" · ").append(stringResource(R.string.about_debug_build))
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.about_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )

            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                LinkItem(
                    icon = Icons.Outlined.Code,
                    title = stringResource(R.string.about_source_code),
                    subtitle = "github.com/KaiFra/cloudsplit",
                    onClick = { onOpenLink(AboutLinks.REPOSITORY) },
                )
                HorizontalDivider()
                LinkItem(
                    icon = Icons.Outlined.NewReleases,
                    title = stringResource(R.string.about_releases),
                    subtitle = stringResource(R.string.about_releases_text),
                    onClick = { onOpenLink(AboutLinks.RELEASES) },
                )
                HorizontalDivider()
                LinkItem(
                    icon = Icons.Outlined.Gavel,
                    title = stringResource(R.string.about_license),
                    subtitle = "GNU GPL v3",
                    onClick = { onOpenLink(AboutLinks.LICENSE) },
                )
                HorizontalDivider()
                LinkItem(
                    icon = Icons.Outlined.FavoriteBorder,
                    title = stringResource(R.string.about_credits),
                    subtitle = stringResource(R.string.about_credits_text),
                    onClick = { onOpenLink(AboutLinks.MONEYBUSTER) },
                )
            }
        }
    }
}

/** The adaptive launcher icon, drawn from its layers since painterResource can't load adaptive icons. */
@Composable
private fun AppIcon(size: Dp) {
    // Adaptive icon layers are 108dp, of which the mask shows the inner 72dp.
    val layerSize = size * 108f / 72f
    Box(modifier = Modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(layerSize))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(layerSize))
    }
}

@Composable
private fun LinkItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Preview
@Composable
private fun AboutPreview() {
    CloudsplitTheme(dynamicColor = false) {
        AboutContent(versionName = "0.1.0", versionCode = 1, isDebug = true, onBack = {}, onOpenLink = {})
    }
}
