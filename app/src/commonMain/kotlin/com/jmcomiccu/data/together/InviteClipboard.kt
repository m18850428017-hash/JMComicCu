package com.jmcomiccu.data.together

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.jmcomiccu.data.TextStore

private const val MaxClipLength = 1_000

/** Invite codes on the clipboard. [seenStore] keeps the time of the last clip that was looked at. */
class InviteClipboard(context: Context, private val seenStore: TextStore) {
    private val manager = context.getSystemService(ClipboardManager::class.java)

    /** Invite code of a clip that has not been looked at yet; needs window focus. */
    fun next(): String? {
        val clip = manager.primaryClipDescription ?: return null
        val time = clip.timestamp.toString()
        if (!clip.hasMimeType("text/*") || time == seenStore.read()) return null
        seenStore.write(time)
        val text = manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text ?: return null
        return RoomSecret.findInvite(text.take(MaxClipLength).toString())?.code
    }

    /** Copies [message] without offering it as an invite on this device. */
    fun copy(message: String) {
        manager.setPrimaryClip(ClipData.newPlainText(null, message))
        manager.primaryClipDescription?.let { seenStore.write(it.timestamp.toString()) }
    }
}
