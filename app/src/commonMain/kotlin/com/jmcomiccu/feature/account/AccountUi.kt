package com.jmcomiccu.feature.account

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.comic.UserAccount
import com.jmcomiccu.core.AppContainer

/** Application container of the current context. */
@Composable
internal fun appContainer(): AppContainer = com.jmcomiccu.core.AppGraph.container

/** Signed-in account; null when signed out. */
@Composable
fun appAccount(): UserAccount? = appContainer().account.account.collectAsStateWithLifecycle().value
