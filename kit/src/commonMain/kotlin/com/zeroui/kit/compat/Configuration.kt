package com.zeroui.kit.compat

/** Minimal window configuration compatibility used by the shared pages. */
class Configuration(
    val screenWidthDp: Int,
    val screenHeightDp: Int,
) {
    val orientation: Int
        get() = if (screenWidthDp > screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT

    companion object {
        const val ORIENTATION_PORTRAIT: Int = 1
        const val ORIENTATION_LANDSCAPE: Int = 2
    }
}
