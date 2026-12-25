package com.jmcomiccu.platform

import platform.Foundation.NSApplicationSupportDirectory

actual suspend fun pickImageBytes(): ByteArray? = null

actual suspend fun pickDocumentBytes(): ByteArray? = null

actual fun saveImageToPhotos(bytes: ByteArray): Boolean = false
