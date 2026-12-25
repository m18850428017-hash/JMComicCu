package com.jmcomiccu.data

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import com.jmcomiccu.feature.settings.AppearanceExtras
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Shareable text form of the appearance settings. */
object AppearanceCode {
    // The digit is the format version. A changed payload gets ZUI2- and old builds
    // simply stop recognizing it.
    private const val Prefix = "ZUI1-"

    // Codes travel through chat apps: no '+', '/' or '=' that get mangled when linkified.
    @OptIn(ExperimentalEncodingApi::class)
    private val UrlSafe = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

    // Matches inside a longer text so a whole pasted message works.
    private val Pattern = Regex("""ZUI1-[A-Za-z0-9_-]+""")
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    private data class Payload(
        val themeMode: com.jmcomiccu.feature.settings.ThemeMode,
        val uiStyle: com.zeroui.kit.theme.UiStyle,
        val monet: Boolean,
        val monetKeyColor: Int,
        val monetPaletteStyle: com.zeroui.kit.theme.PaletteStyle,
        val pureBlack: Boolean,
        val reduceMotion: com.zeroui.kit.theme.MotionMode,
        val glassMode: com.zeroui.kit.theme.GlassMode,
        val glassIntensity: Int,
        val predictiveBack: com.zeroui.kit.navigation.PredictiveBackMode,
        val iconStyle: com.zeroui.kit.components.SettingIconStyle,
        val extras: AppearanceExtras,
        val colorSpec: com.zeroui.kit.theme.ColorSpecMode = com.zeroui.kit.theme.ColorSpecMode.Auto,
    )

    /** Encodes the shareable part of [settings]. */
    @OptIn(ExperimentalEncodingApi::class)
    fun export(settings: AppSettings): String {
        val payload = Payload(
            themeMode = settings.themeMode,
            uiStyle = settings.uiStyle,
            monet = settings.monet,
            monetKeyColor = settings.monetKeyColor,
            monetPaletteStyle = settings.monetPaletteStyle,
            pureBlack = settings.pureBlack,
            reduceMotion = settings.reduceMotion,
            glassMode = settings.glassMode,
            glassIntensity = settings.glassIntensity,
            predictiveBack = settings.predictiveBack,
            iconStyle = settings.iconStyle,
            extras = settings.extras,
            colorSpec = settings.colorSpec,
        )
        val bytes = json.encodeToString(Payload.serializer(), payload).encodeToByteArray()
        return Prefix + UrlSafe.encode(bytes)
    }

    /** True when [text] contains a code. */
    fun looksLike(text: String): Boolean = Pattern.containsMatchIn(text)

    /** Applies the first code in [text] onto [current]; null when there is no valid code. */
    @OptIn(ExperimentalEncodingApi::class)
    fun apply(current: AppSettings, text: String): AppSettings? {
        val match = Pattern.find(text)?.value ?: return null
        val payload = runCatching {
            val bytes = UrlSafe.decode(match.removePrefix(Prefix))
            json.decodeFromString(Payload.serializer(), bytes.decodeToString())
        }.getOrNull() ?: return null
        return current.copy(
            themeMode = payload.themeMode,
            uiStyle = payload.uiStyle,
            monet = payload.monet,
            monetKeyColor = payload.monetKeyColor,
            monetPaletteStyle = payload.monetPaletteStyle,
            colorSpec = payload.colorSpec,
            pureBlack = payload.pureBlack,
            reduceMotion = payload.reduceMotion,
            glassMode = payload.glassMode,
            glassIntensity = payload.glassIntensity,
            predictiveBack = payload.predictiveBack,
            iconStyle = payload.iconStyle,
            // These four belong to the device, not the look: the background image is
            // not part of the code, and the sender's refresh rate may not exist here.
            extras = payload.extras.copy(
                bgBlur = current.extras.bgBlur,
                bgCards = current.extras.bgCards,
                bgScope = current.extras.bgScope,
                refreshRate = current.extras.refreshRate,
            ),
        )
    }
}
