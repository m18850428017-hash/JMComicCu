package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import com.zeroui.kit.components.SettingIconStyle
import com.zeroui.kit.navigation.PredictiveBackMode
import com.zeroui.kit.theme.ColorSpecMode
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.ThemeSettings
import com.zeroui.kit.theme.UiStyle
import com.jmcomiccu.comic.ContentLanguage
import com.jmcomiccu.data.shelf.ShelfSort
import com.jmcomiccu.feature.settings.AppearanceExtras
import com.jmcomiccu.feature.settings.KeyColorFromBackground
import com.jmcomiccu.feature.settings.ThemeMode
import kotlinx.serialization.Serializable
import com.zeroui.kit.theme.PaletteStyle

/** Persisted user settings. */
@Immutable
@Serializable
data class AppSettings(
    val agreementVersion: Int = 0,
    /** True from the first agreement acceptance until the appearance setup is finished. */
    val setupPending: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.System,
    val uiStyle: UiStyle = UiStyle.Miuix,
    val monet: Boolean = false,
    val monetKeyColor: Int = 0,
    val monetPaletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val colorSpec: ColorSpecMode = ColorSpecMode.Auto,
    val pureBlack: Boolean = false,
    val reduceMotion: MotionMode = MotionMode.System,
    val glassMode: GlassMode = GlassMode.Liquid,
    val glassIntensity: Int = 100,
    val predictiveBack: PredictiveBackMode = PredictiveBackMode.Custom,
    val iconStyle: SettingIconStyle = SettingIconStyle.Filled,
    val homeBackground: String = "",
    val homeBackgroundDim: Int = 40,
    val extras: AppearanceExtras = AppearanceExtras(),
    val language: Int = 0,
    val crashLog: Boolean = true,
    val autoCheckUpdate: Boolean = false,
    val lastUpdateCheck: Long = 0L,
    val navOrder: String = "",
    val navHidden: String = "",
    val homeOrder: String = "",
    val homeHidden: String = "",
    val contentLanguage: ContentLanguage = ContentLanguage.Simplified,
    val autoCheckIn: Boolean = false,
    val searchHistory: List<String> = emptyList(),
    val reader: ReaderPrefs = ReaderPrefs(),
    val download: DownloadPrefs = DownloadPrefs(),
    val shelfSort: ShelfSort = ShelfSort.Updates,
    /** Version the user chose to skip in update prompts. */
    val skippedUpdate: String = "",
)

/** Returns a copy with default appearance values and every other field unchanged. */
fun AppSettings.withDefaultAppearance(): AppSettings {
    val defaults = AppSettings()
    return copy(
        themeMode = defaults.themeMode,
        uiStyle = defaults.uiStyle,
        monet = defaults.monet,
        monetKeyColor = defaults.monetKeyColor,
        monetPaletteStyle = defaults.monetPaletteStyle,
        colorSpec = defaults.colorSpec,
        pureBlack = defaults.pureBlack,
        reduceMotion = defaults.reduceMotion,
        glassMode = defaults.glassMode,
        glassIntensity = defaults.glassIntensity,
        predictiveBack = defaults.predictiveBack,
        iconStyle = defaults.iconStyle,
        homeBackground = defaults.homeBackground,
        homeBackgroundDim = defaults.homeBackgroundDim,
        extras = defaults.extras,
    )
}

/** Maps the settings to the theme input. */
fun AppSettings.toThemeSettings(backgroundSeed: Int): ThemeSettings = ThemeSettings(
    style = uiStyle,
    darkMode = when (themeMode) {
        ThemeMode.System -> DarkMode.System
        ThemeMode.Light -> DarkMode.Light
        ThemeMode.Dark -> DarkMode.Dark
    },
    dynamicColor = monet,
    seedColor = if (monetKeyColor == KeyColorFromBackground) backgroundSeed else monetKeyColor,
    palette = monetPaletteStyle,
    colorSpec = colorSpec,
    pureBlack = pureBlack,
    motion = reduceMotion,
    uiScale = extras.uiScale,
    glassMode = glassMode,
    glassIntensity = glassIntensity,
    listDensity = extras.listDensity,
    topBar = extras.topBar,
    topBarBlur = extras.topBarBlur,
    smoothCorners = extras.smoothCorners,
    elasticScroll = extras.elasticScroll,
    haptics = extras.haptics,
    dialogPosition = extras.dialogPosition,
    iconStyle = iconStyle,
    predictiveBack = predictiveBack,
)

/** Version of the user agreement that has to be accepted before use. */
const val CurrentAgreementVersion = 1

/** True once the current user agreement has been accepted. */
val AppSettings.agreementAccepted: Boolean get() = agreementVersion >= CurrentAgreementVersion
