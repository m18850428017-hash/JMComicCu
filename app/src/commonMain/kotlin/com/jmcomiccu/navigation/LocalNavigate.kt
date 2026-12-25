package com.jmcomiccu.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/** Opens a page on top of the navigation stack. */
val LocalNavigate = staticCompositionLocalOf<(AppRoute) -> Unit> { {} }
