package com.jmcomiccu.data

/** Open-source dependency license summary shown on the licenses page. */
object BundledLicenses {
    fun text(): String = listOf(
        "JMComicCu (GPL-3.0)",
        "ZeroUI / Miuix (Apache-2.0)",
        "Jetpack Compose / Compose Multiplatform (Apache-2.0)",
        "Kotlin / kotlinx.coroutines / kotlinx.serialization / kotlinx-datetime (Apache-2.0)",
        "Ktor (Apache-2.0)",
        "Okio (Apache-2.0)",
        "Coil (Apache-2.0)",
        "MaterialKolor (Apache-2.0)",
        "Backdrop / Shapes (Apache-2.0)",
        "Cryptography-Kotlin (Apache-2.0)",
        "JMComicX core protocol implementation (GPL-3.0)",
        "",
        "Full license texts are available in THIRD_PARTY_NOTICES.md in the project repository.",
    ).joinToString("\\n")
}
