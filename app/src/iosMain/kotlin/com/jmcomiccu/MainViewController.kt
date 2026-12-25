package com.jmcomiccu

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** iOS entry point called from Swift: returns the Compose-backed root view controller. */
fun MainViewController(): UIViewController {
    initializeApp()
    return ComposeUIViewController { AppContent() }
}
