package io.kazusa.jmcomic.core.crypto

import okio.ByteString.Companion.encodeUtf8

object JmxHash {
    fun md5Hex(value: String): String {
        return value.encodeUtf8().md5().hex()
    }
}
