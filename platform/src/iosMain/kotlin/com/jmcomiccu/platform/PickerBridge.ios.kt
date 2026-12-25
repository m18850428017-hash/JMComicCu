package com.jmcomiccu.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.*
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHPhotoLibrary
import platform.UIKit.*
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    val result = ByteArray(size)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return result
}

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = size.toULong()) }
}

private object PickerHolder {
    var delegate: Any? = null
}

actual suspend fun pickImageBytes(): ByteArray? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        val controller = UIImagePickerController()
        controller.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary
        controller.mediaTypes = listOf("public.image")
        val delegate = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(
                picker: UIImagePickerController,
                didFinishPickingMediaWithInfo: Map<Any?, *>,
            ) {
                val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                val data = image?.let { UIImageJPEGRepresentation(it, 0.92) ?: UIImagePNGRepresentation(it) }
                val bytes = data?.toByteArray()
                picker.dismissViewControllerAnimated(true, null)
                PickerHolder.delegate = null
                if (continuation.isActive) continuation.resume(bytes)
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, null)
                PickerHolder.delegate = null
                if (continuation.isActive) continuation.resume(null)
            }
        }
        PickerHolder.delegate = delegate
        controller.delegate = delegate
        continuation.invokeOnCancellation {
            Dispatch.main { controller.dismissViewControllerAnimated(true, null) }
        }
        val root = activeViewController()
        if (root == null) {
            PickerHolder.delegate = null
            if (continuation.isActive) continuation.resume(null)
        } else {
            root.presentViewController(controller, animated = true, completion = null)
        }
    }
}

actual suspend fun pickDocumentBytes(): ByteArray? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        val controller = UIDocumentPickerViewController(
            documentTypes = listOf("public.json", "public.text", "public.data"),
            inMode = UIDocumentPickerMode.UIDocumentPickerModeImport,
        )
        val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(
                controller: UIDocumentPickerViewController,
                didPickDocumentsAtURLs: List<*>,
            ) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
                val bytes = url?.let { NSData.dataWithContentsOfURL(it)?.toByteArray() }
                controller.dismissViewControllerAnimated(true, null)
                PickerHolder.delegate = null
                if (continuation.isActive) continuation.resume(bytes)
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                controller.dismissViewControllerAnimated(true, null)
                PickerHolder.delegate = null
                if (continuation.isActive) continuation.resume(null)
            }
        }
        PickerHolder.delegate = delegate
        controller.delegate = delegate
        val root = activeViewController()
        if (root == null) {
            PickerHolder.delegate = null
            if (continuation.isActive) continuation.resume(null)
        } else {
            root.presentViewController(controller, animated = true, completion = null)
        }
    }
}

actual suspend fun saveImageToPhotos(bytes: ByteArray): Boolean = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        val image = bytes.toNSData().let { UIImage(data = it) }
        if (image == null) {
            if (continuation.isActive) continuation.resume(false)
            return@suspendCancellableCoroutine
        }
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) {
                if (continuation.isActive) continuation.resume(false)
                return@requestAuthorizationForAccessLevel
            }
            PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                changeBlock = {
                    PHAssetChangeRequest.creationRequestForAssetFromImage(image)
                },
                completionHandler = { success, _ ->
                    if (continuation.isActive) continuation.resume(success)
                },
            )
        }
    }
}

actual fun loadBundledResource(name: String, extension: String): ByteArray? {
    val path = NSBundle.mainBundle.pathForResource(name, ofType = extension) ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    return data.toByteArray()
}
