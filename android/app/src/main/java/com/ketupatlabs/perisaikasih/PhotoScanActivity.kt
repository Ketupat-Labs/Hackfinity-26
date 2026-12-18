package com.ketupatlabs.perisaikasih

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.ketupatlabs.perisaikasih.databinding.ActivityPhotoScanBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * "Check photo" from the Share sheet (Photos, Gallery, Files, WhatsApp media…).
 * Checks the file for AI-generator labels on the phone, then asks the backend AI whether the photo is
 * AI-generated or manipulated, and shows the verdict card in the same popup.
 */
class PhotoScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPhotoScanBinding
    private lateinit var prefs: PrefsManager
    private val isEn get() = prefs.language == PrefsManager.LANG_EN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        binding = ActivityPhotoScanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setFinishOnTouchOutside(false)

        val uri = if (intent?.action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent?.data
        }
        if (uri == null) {
            Toast.makeText(this, if (isEn) "No photo to check." else "Tiada foto untuk disemak.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (savedInstanceState == null) scan(uri)
    }

    private var scanAnimator: AiScanAnimator? = null
    private var verdictCard: PhotoVerdictCard? = null

    override fun onDestroy() {
        scanAnimator?.stop()
        verdictCard?.release()
        super.onDestroy()
    }

    private fun scan(uri: Uri) {
        val startedAt = SystemClock.elapsedRealtime()
        val animator = AiScanAnimator(binding.root, isEn).also { scanAnimator = it }
        animator.start(null)
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            val bitmap = bytes?.let { withContext(Dispatchers.Default) { decodeScaled(it, MAX_DIMENSION) } }
            if (bytes == null || bitmap == null) {
                Toast.makeText(
                    this@PhotoScanActivity,
                    if (isEn) "Could not open this photo." else "Foto ini tidak dapat dibuka.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return@launch
            }
            binding.root.findViewById<android.widget.ImageView>(R.id.ivAiScanImage).setImageBitmap(bitmap)

            val aiLabel = withContext(Dispatchers.Default) { PhotoForensics.findAiLabel(bytes) }
            val result = analyzeBitmap(this@PhotoScanActivity, prefs, bitmap, aiLabel, sourceLabel(isEn))

            // Keep the scan screen up long enough to read, then show the finished state briefly.
            delay((AiScanAnimator.MIN_SCAN_MS - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0))
            animator.complete()
            delay(AiScanAnimator.DONE_HOLD_MS)
            animator.stop()
            verdictCard = PhotoVerdictCard(this@PhotoScanActivity, binding.root, prefs).also {
                it.show(result, bitmap) { finish() }
            }
        }
    }

    data class PhotoScanOutcome(val json: String, val imageFile: File, val redactedCount: Int)

    companion object {
        private const val MAX_DIMENSION = 1536

        fun sourceLabel(isEn: Boolean) = if (isEn) "Photo check" else "Semakan foto"

        /**
         * Shared by Share → Check photo and the shield menu option "Scan photo for AI":
         * masks numbers (IC, bank, OTP) on-device, asks the backend AI, merges any AI label found in the
         * file, and records the scan. Never throws — falls back to the on-device demo verdict.
         */
        suspend fun analyzeBitmap(
            context: Context,
            prefs: PrefsManager,
            bitmap: Bitmap,
            aiLabel: String?,
            sourceApp: String
        ): PhotoScanOutcome {
            val redaction = PiiRedactor.redactWithStats(bitmap)
            val file = withContext(Dispatchers.IO) {
                File(context.cacheDir, "redacted_capture_photo_${System.currentTimeMillis()}.jpg").also { out ->
                    FileOutputStream(out).use { redaction.bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                }
            }

            val language = prefs.language
            val backend = prefs.backendUrl.takeIf { it.isNotBlank() }
                ?.let { ApiClient.analyzePhoto(it, file, sourceApp, language) }
                ?: Result.failure(IllegalStateException("No backend URL"))
            val json = backend
                .mapCatching { ScamAnalysisResult.fromJson(it); PhotoForensics.applyAiLabel(it, aiLabel, language) }
                .getOrElse { err ->
                    PhotoForensics.offlineVerdict(language, aiLabel, err.localizedMessage ?: "offline")
                }

            val parsed = ScamAnalysisResult.fromJson(json)
            prefs.recordScan(
                riskLevel = parsed.riskLevel,
                scamCategory = parsed.scamCategory,
                sourceApp = sourceApp,
                maskedSnippet = "",
                redFlags = parsed.redFlags,
                piiRedactedCount = redaction.redactedCount
            )
            return PhotoScanOutcome(json, file, redaction.redactedCount)
        }

        private fun decodeScaled(bytes: ByteArray, maxDim: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val longest = maxOf(decoded.width, decoded.height)
            if (longest <= maxDim) return decoded
            val scale = maxDim.toFloat() / longest
            return Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== decoded) decoded.recycle() }
        }
    }
}
