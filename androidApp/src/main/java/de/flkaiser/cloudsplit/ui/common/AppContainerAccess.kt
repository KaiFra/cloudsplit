package de.flkaiser.cloudsplit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import de.flkaiser.cloudsplit.AppContainer
import de.flkaiser.cloudsplit.CloudsplitApplication

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as CloudsplitApplication).container
