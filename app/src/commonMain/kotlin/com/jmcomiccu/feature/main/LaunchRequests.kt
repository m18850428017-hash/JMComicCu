package com.jmcomiccu.feature.main

import com.jmcomiccu.feature.widget.ShelfWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Page requested by the intent that opened the activity, such as a tap on the widget. */
object LaunchRequests {
    private val mutable = MutableStateFlow<String?>(null)

    /** Requested page; null when none is waiting. */
    val open: StateFlow<String?> = mutable.asStateFlow()

    /** Reads the request of [intent], if it has one. */
    fun handle(intent: Any?) {
        // Deep links from home-screen widgets are handled by the iOS scene delegate.
    }

    /** Marks the waiting request as done. */
    fun consume() {
        mutable.value = null
    }
}
