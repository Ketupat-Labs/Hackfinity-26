package com.ketupatlabs.perisaikasih

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

data class RedactionResult(
    val bitmap: Bitmap,
    val redactedCount: Int
)

object PiiRedactor {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun redact(source: Bitmap): Bitmap = redactWithStats(source).bitmap

    suspend fun redactWithStats(source: Bitmap): RedactionResult {
        val mutableBitmap = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val visionText = recognizeText(mutableBitmap) ?: return RedactionResult(mutableBitmap, 0)
        val boxesToRedact = collectSensitiveBoxes(visionText, mutableBitmap.width, mutableBitmap.height)
        if (boxesToRedact.isEmpty()) return RedactionResult(mutableBitmap, 0)

        drawRedactionStamps(mutableBitmap, boxesToRedact)
        return RedactionResult(mutableBitmap, boxesToRedact.size)
    }

    private fun drawRedactionStamps(bitmap: Bitmap, boxes: List<Rect>) {
        val canvas = Canvas(bitmap)
        val fillPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val borderPaint = Paint().apply {
            color = Color.rgb(255, 213, 79) // High-contrast gold border
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 213, 79)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        for (rect in boxes) {
            canvas.drawRect(rect, fillPaint)
            canvas.drawRect(rect, borderPaint)

            val boxWidth = rect.width().toFloat()
            val boxHeight = rect.height().toFloat()
            if (boxWidth >= 56f && boxHeight >= 14f) {
                val label = "REDACTED"
                var textSize = (boxHeight * 0.62f).coerceIn(10f, 22f)
                labelPaint.textSize = textSize
                val measured = labelPaint.measureText(label)
                if (measured > boxWidth - 8f && measured > 0f) {
                    textSize = (textSize * ((boxWidth - 8f) / measured)).coerceAtLeast(8f)
                    labelPaint.textSize = textSize
                }
                if (labelPaint.measureText(label) <= boxWidth - 4f) {
                    val fm = labelPaint.fontMetrics
                    val baselineY = rect.exactCenterY() - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(label, rect.exactCenterX(), baselineY, labelPaint)
                }
            }
        }
    }

    private fun collectSensitiveBoxes(
        visionText: Text,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<Rect> {
        val boxes = mutableListOf<Rect>()
        val padX = 6
        val padY = 4

        for (block in visionText.textBlocks) {
            val blockHasOtpKeyword = PiiMatcher.hasOtpKeyword(block.text)
            for (line in block.lines) {
                val spans = PiiMatcher.findSensitiveSpans(line.text, blockHasOtpKeyword)
                if (spans.isEmpty()) continue

                val elementRanges = mapElementsToLineIndices(line)
                for (span in spans) {
                    val matchedRect = unionMatchedElementBoxes(line, elementRanges, span)
                        ?: line.boundingBox
                        ?: continue

                    val padded = Rect(
                        max(0, matchedRect.left - padX),
                        max(0, matchedRect.top - padY),
                        min(bitmapWidth, matchedRect.right + padX),
                        min(bitmapHeight, matchedRect.bottom + padY)
                    )
                    if (!padded.isEmpty) {
                        boxes.add(padded)
                    }
                }
            }
        }
        return boxes
    }

    private fun mapElementsToLineIndices(line: Text.Line): List<IntRange?> {
        val lineText = line.text
        val ranges = ArrayList<IntRange?>(line.elements.size)
        var cursor = 0
        for (element in line.elements) {
            val elText = element.text
            if (elText.isEmpty()) {
                ranges.add(null)
                continue
            }
            val foundAt = lineText.indexOf(elText, startIndex = cursor)
            if (foundAt >= 0) {
                val end = foundAt + elText.length
                ranges.add(foundAt until end)
                cursor = end
            } else {
                ranges.add(null)
            }
        }
        return ranges
    }

    private fun unionMatchedElementBoxes(
        line: Text.Line,
        elementRanges: List<IntRange?>,
        span: PiiMatcher.MatchSpan
    ): Rect? {
        var unionRect: Rect? = null
        for (i in line.elements.indices) {
            val range = elementRanges[i] ?: continue
            val overlaps = range.first < span.endExclusive && (range.last + 1) > span.start
            if (!overlaps) continue

            val box = line.elements[i].boundingBox ?: continue
            unionRect = if (unionRect == null) {
                Rect(box)
            } else {
                Rect(
                    min(unionRect.left, box.left),
                    min(unionRect.top, box.top),
                    max(unionRect.right, box.right),
                    max(unionRect.bottom, box.bottom)
                )
            }
        }
        return unionRect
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
