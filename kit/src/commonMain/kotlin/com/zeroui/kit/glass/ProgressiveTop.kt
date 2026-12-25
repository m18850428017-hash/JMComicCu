package com.zeroui.kit.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Progressively blurs the top edge while scrolling; iOS keeps the plain edge for now. */
@Composable
internal fun Modifier.progressiveTop(): Modifier = this
