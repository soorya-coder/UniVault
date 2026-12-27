package com.univault.app.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * 100% on-device OCR using ML Kit Text Recognition.
 * Extracts selectable text from PDF rendered bitmaps and images without uploading anything.
 */
object OnDeviceOcrHelper {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractTextFromBitmap(bitmap: Bitmap): Result<String> = runCatching {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        result.text.trim()
    }

    suspend fun extractTextFromUri(context: Context, uri: Uri): Result<String> = runCatching {
        val image = InputImage.fromFilePath(context, uri)
        val result = recognizer.process(image).await()
        result.text.trim()
    }
}
