package com.jmcomiccu.feature.together

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalWindowInfo
import com.jmcomiccu.feature.account.appContainer

/** Calls [onInvite] when the app comes to the front with a new invite code on the clipboard; does nothing inside a room. */
@Composable
internal fun ClipboardInviteEffect(onInvite: (String) -> Unit) {
    val container = appContainer()
    val focused = LocalWindowInfo.current.isWindowFocused
    val invite by rememberUpdatedState(onInvite)
    LaunchedEffect(focused) {
        if (focused && container.together.room.value == null) container.invites.next()?.let(invite)
    }
}
