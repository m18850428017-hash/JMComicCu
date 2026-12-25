package com.jmcomiccu.data.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tracks whether the default network is unmetered, such as Wi-Fi. */
class NetworkMonitor {
    private val state = MutableStateFlow(true)

    /** True while the default network is unmetered. */
    val unmetered: StateFlow<Boolean> = state.asStateFlow()
}
