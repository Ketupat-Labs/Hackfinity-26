package com.ketupatlabs.perisaikasih

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object PiiRedactor {

    private val NRIC_REGEX = Regex("""\d{6}-?\d{2}-?\d{4}""")
    private val BANK_CARD_REGEX = Regex("""\b\d{10,16}\b""")

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun redact(source: Bitmap): Bitmap {
        val mutableBitmap = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val visionText = recognizeText(mutableBitmap) ?: return mutableBitmap
        val boxesToRedact = collectSensitiveBoxes(visionText)
        if (boxesToRedact.isEmpty()) return mutableBitmap

        val canvas = Canvas(mutableBitmap)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        for (rect in boxesToRedact) {
            canvas.drawRect(rect, paint)
        }
        return mutableBitmap
    }

    private fun collectSensitiveBoxes(visionText: Text): List<Rect> {
        val boxes = mutableListOf<Rect>()
        for (block in visionText.textBlocks) {
            var blockMatchedByChild = false
            for (line in block.lines) {
                var lineMatchedByElement = false
                for (element in line.elements) {
                    if (containsSensitivePii(element.text)) {
                        element.boundingBox?.let {
                            boxes.add(it)
                            lineMatchedByElement = true
                            blockMatchedByChild = true
                        }
                    }
                }
                if (!lineMatchedByElement && containsSensitivePii(line.text)) {
                    line.boundingBox?.let {
                        boxes.add(it)
                        blockMatchedByChild = true
                    }
                }
            }
            if (!blockMatchedByChild && containsSensitivePii(block.text)) {
                block.boundingBox?.let { boxes.add(it) }
            }
        }
        return boxes
    }

    private fun containsSensitivePii(text: String): Boolean {
        return NRIC_REGEX.containsMatchIn(text) || BANK_CARD_REGEX.containsMatchIn(text)
    }

    private suspend fun recognizeText(bitmap: Bitmap): Text? =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
}
