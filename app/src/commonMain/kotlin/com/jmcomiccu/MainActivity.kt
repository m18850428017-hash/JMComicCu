package com.jmcomiccu

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroui.kit.components.HighRefreshRateEffect
import com.zeroui.kit.components.LocalRefreshRatePreference
import com.zeroui.kit.glass.OverlayHost
import com.zeroui.kit.theme.ZeroTheme
import com.jmcomiccu.data.HomeBackground
import com.jmcomiccu.data.agreementAccepted
import com.jmcomiccu.data.LocaleHelper
import com.jmcomiccu.data.toThemeSettings
import com.jmcomiccu.feature.main.LaunchRequests
import com.jmcomiccu.feature.settings.AppController
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.LocalAppearanceExtras
import com.jmcomiccu.feature.settings.LocalMonetEnabled
import com.jmcomiccu.feature.settings.languageOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Single activity host. */
class MainActivity : ComponentActivity() {
    // The locale has to be in place before the activity loads any resource, and this
    // is the earliest hook there is. Compose is not running yet, hence languageOf.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase, languageOf(newBase)))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        LaunchRequests.handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) LaunchRequests.handle(intent)
        val repository = (application as ComicApp).container.settings
        setContent {
            val settingsState = repository.settings.collectAsStateWithLifecycle()
            val settings = settingsState.value
            val backgroundSeed = remember { mutableIntStateOf(0) }
            // Decodes the image, so it stays off the main thread; the theme starts on seed 0
            // and switches once the value arrives.
            LaunchedEffect(settings.homeBackground) {
                backgroundSeed.intValue = withContext(Dispatchers.IO) {
                    HomeBackground.cachedSeed(this@MainActivity, settings.homeBackground)
                }
            }
            HighRefreshRateEffect(settings.extras.refreshRate)
            val controller = remember(repository) {
                AppController(
                    settingsState = settingsState,
                    backgroundSeedState = backgroundSeed,
                    update = repository::update,
                    reset = repository::resetAppearance,
                )
            }
            ZeroTheme(settings.toThemeSettings(backgroundSeed.intValue)) {
                CompositionLocalProvider(
                    LocalAppController provides controller,
                    LocalAppearanceExtras provides settings.extras,
                    LocalMonetEnabled provides settings.monet,
                    LocalRefreshRatePreference provides settings.extras.refreshRate,
                ) {
                    OverlayHost {
                        AppRoot(
                            agreementAccepted = settings.agreementAccepted,
                            setupPending = settings.setupPending,
                            pageTransition = settings.extras.pageTransition,
                        )
                    }
                }
            }
        }
    }
}
