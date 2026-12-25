package com.jmcomiccu.data.together

import com.jmcomiccu.data.TextStore
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import io.kazusa.jmcomic.core.crypto.JmxHash

private const val MaxClipLength = 1_000

/** Invite codes on the clipboard. [seenStore] keeps the hash of the last clip that was looked at. */
class InviteClipboard(context: AppContext, private val seenStore: TextStore) {
    /** Invite code of a clip that has not been looked at yet. */
    fun next(): String? {
        val text = AppEnvironment.clipboardText() ?: return null
        val limited = text.take(MaxClipLength)
        val fingerprint = JmxHash.md5Hex(limited)
        if (fingerprint == seenStore.read()) return null
        seenStore.write(fingerprint)
        return RoomSecret.findInvite(limited)?.code
    }

    /** Copies [message] without offering it as an invite on this device. */
    fun copy(message: String) {
        AppEnvironment.copyToClipboard(message)
        seenStore.write(JmxHash.md5Hex(message.take(MaxClipLength)))
    }
}
