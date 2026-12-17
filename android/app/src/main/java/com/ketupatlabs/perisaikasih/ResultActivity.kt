package com.ketupatlabs.perisaikasih

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityResultBinding
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

class ResultActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityResultBinding
    private lateinit var prefs: PrefsManager

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var currentResult: ScamAnalysisResult? = null
    private var currentImageUriString: String? = null
    private var pendingSpeakText: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySafeInsets()
        prefs = PrefsManager(this)
        tts = TextToSpeech(this, this)

        binding.btnReplayTts.setOnClickListener {
            currentResult?.spokenWarning?.let { speakWarning(it) }
        }

        binding.ivRedactedScreenshot.setOnClickListener {
            showZoomedScreenshotDialog()
        }

        binding.btnAlertFamily.setOnClickListener {
            sendWhatsAppFamilyAlert()
        }

        binding.btnClose.setOnClickListener {
            finish()
        }

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun applySafeInsets() {
        val baseBannerTop = binding.bannerVerdict.paddingTop
        val baseScrollBottom = binding.scrollResult.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollResult) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.bannerVerdict.setPadding(
                binding.bannerVerdict.paddingLeft,
                baseBannerTop + bars.top,
                binding.bannerVerdict.paddingRight,
                binding.bannerVerdict.paddingBottom
            )
            binding.scrollResult.setPadding(
                binding.scrollResult.paddingLeft,
                binding.scrollResult.paddingTop,
                binding.scrollResult.paddingRight,
                baseScrollBottom + bars.bottom
            )
            insets
        }
    }

    private fun handleIntent(intent: Intent?) {
        val json = intent?.getStringExtra(EXTRA_RESULT_JSON)
        if (json.isNullOrBlank()) {
            finish()
            return
        }

        val result = try {
            ScamAnalysisResult.fromJson(json)
        } catch (_: Exception) {
            Toast.makeText(this, "Invalid analysis response", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentResult = result
        currentImageUriString = intent.getStringExtra(EXTRA_IMAGE_URI)
        val redactedCount = intent.getIntExtra(EXTRA_REDACTED_COUNT, 0)
        val audioIncluded = intent.getBooleanExtra(EXTRA_AUDIO_INCLUDED, false)

        bindResult(result, redactedCount, audioIncluded)

        if (!currentImageUriString.isNullOrBlank()) {
            binding.cardScreenshot.visibility = View.VISIBLE
            binding.ivRedactedScreenshot.setImageURI(Uri.parse(currentImageUriString))
        } else {
            binding.cardScreenshot.visibility = View.GONE
        }

        if (result.spokenWarning.isNotBlank()) {
            if (isTtsReady) {
                speakWarning(result.spokenWarning)
            } else {
                pendingSpeakText = result.spokenWarning
            }
        }
    }

    private fun bindResult(
        result: ScamAnalysisResult,
        redactedCount: Int,
        audioIncluded: Boolean
    ) {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val confidencePct = (result.confidenceScore * 100.0).roundToInt().coerceIn(0, 100)

        when (result.riskLevel) {
            "RED" -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_red_bg))
                binding.cardAdvice.setCardBackgroundColor(ContextCompat.getColor(this, R.color.pk_red_light))
                binding.cardAdvice.strokeColor = ContextCompat.getColor(this, R.color.pk_red_border)
                binding.tvRiskTitle.text = if (isEn) {
                    "DANGER — SCAM DETECTED"
                } else {
                    "BAHAYA — PENIPUAN"
                }
            }
            "GREEN" -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_emerald_primary))
                binding.cardAdvice.setCardBackgroundColor(ContextCompat.getColor(this, R.color.pk_emerald_light))
                binding.cardAdvice.strokeColor = ContextCompat.getColor(this, R.color.pk_emerald_border)
                binding.tvRiskTitle.text = if (isEn) {
                    "LOOKS SAFE"
                } else {
                    "SELAMAT"
                }
            }
            else -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_amber_bg))
                binding.cardAdvice.setCardBackgroundColor(ContextCompat.getColor(this, R.color.pk_amber_light))
                binding.cardAdvice.strokeColor = ContextCompat.getColor(this, R.color.pk_amber_border)
                binding.tvRiskTitle.text = if (isEn) {
                    "BE CAREFUL"
                } else {
                    "BERHATI-HATI"
                }
            }
        }

        binding.tvScamCategory.text = result.scamCategory
        binding.tvConfidence.text = if (isEn) {
            "Confidence: $confidencePct%"
        } else {
            "Keyakinan: $confidencePct%"
        }

        // Privacy & Forensics Summary Chips
        val showPiiChip = redactedCount > 0
        val showAudioChip = audioIncluded
        if (showPiiChip || showAudioChip) {
            binding.llBadgeRow.visibility = View.VISIBLE
            if (showPiiChip) {
                binding.tvBadgePii.visibility = View.VISIBLE
                binding.tvBadgePii.text = if (isEn) {
                    "$redactedCount PII Redacted"
                } else {
                    "$redactedCount Maklumat Dipadam"
                }
            } else {
                binding.tvBadgePii.visibility = View.GONE
            }

            if (showAudioChip) {
                binding.tvBadgeAudio.visibility = View.VISIBLE
                binding.tvBadgeAudio.text = if (isEn) {
                    "Audio Analyzed"
                } else {
                    "Audio Disemak"
                }
            } else {
                binding.tvBadgeAudio.visibility = View.GONE
            }
        } else {
            binding.llBadgeRow.visibility = View.GONE
        }

        binding.tvWarningHeader.text = if (isEn) "PerisaiKasih Advice" else "Nasihat PerisaiKasih"
        binding.tvSpokenWarning.text = result.spokenWarning.ifBlank {
            if (isEn) "No voice warning provided." else "Tiada nasihat suara."
        }
        binding.btnReplayTts.text = if (isEn) "Replay Voice" else "Dengar Semula"
        binding.tvRedFlagsHeader.text = if (isEn) "Warning Signs Found" else "Tanda Amaran Dikesan"
        binding.tvScreenshotLabel.text = if (isEn) {
            "Redacted Screenshot (PII Removed)"
        } else {
            "Gambar Disaring (Maklumat Peribadi Dipadam)"
        }
        binding.tvTapToZoomHint.text = if (isEn) {
            "Tap image to enlarge"
        } else {
            "Ketik gambar untuk besarkan"
        }

        val configuredDigits = prefs.configuredFamilyDigits()
        val contactLabel = prefs.familyContactName.ifBlank {
            configuredDigits.takeIf { it.isNotEmpty() }?.let { "+$it" }
        }
        binding.btnAlertFamily.text = when {
            contactLabel != null && isEn -> "Alert $contactLabel (WhatsApp)"
            contactLabel != null -> "Beritahu $contactLabel (WhatsApp)"
            isEn -> "Share to Family (WhatsApp)"
            else -> "Kongsi ke Keluarga (WhatsApp)"
        }
        binding.btnClose.text = if (isEn) "Close / Back" else "Tutup / Kembali"

        // Special alerts: Deepfake & Cross-App Escalation
        val showDeepfake = result.deepfakeDetected
        val showCrossApp = result.crossAppEscalation
        if (showDeepfake || showCrossApp) {
            binding.cardSpecialAlerts.visibility = View.VISIBLE
            if (showDeepfake) {
                binding.tvDeepfakeAlert.visibility = View.VISIBLE
                val note = result.deepfakeNotes.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                binding.tvDeepfakeAlert.text = if (isEn) {
                    "Deepfake / AI Media Detected$note"
                } else {
                    "Deepfake / Media AI Dikesan$note"
                }
            } else {
                binding.tvDeepfakeAlert.visibility = View.GONE
            }

            if (showCrossApp) {
                binding.tvCrossAppAlert.visibility = View.VISIBLE
                binding.tvCrossAppAlert.text = if (isEn) {
                    "Cross-App Escalation: Scammer is trying to move you to another app."
                } else {
                    "Taktik Pindah Aplikasi: Penipu cuba memindahkan anda ke aplikasi lain."
                }
            } else {
                binding.tvCrossAppAlert.visibility = View.GONE
            }
        } else {
            binding.cardSpecialAlerts.visibility = View.GONE
        }

        // Red flags list
        binding.llRedFlagsContainer.removeAllViews()
        if (result.redFlags.isEmpty()) {
            binding.cardRedFlags.visibility = View.GONE
        } else {
            binding.cardRedFlags.visibility = View.VISIBLE
            for (flag in result.redFlags) {
                val tv = TextView(this).apply {
                    text = "• $flag"
                    textSize = 20f
                    setTextColor(ContextCompat.getColor(this@ResultActivity, R.color.pk_text_primary))
                    setLineSpacing(4f, 1.2f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = (10 * resources.displayMetrics.density).toInt()
                    }
                }
                binding.llRedFlagsContainer.addView(tv)
            }
        }
    }

    private fun showZoomedScreenshotDialog() {
        val uriString = currentImageUriString ?: return
        val dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.argb(230, 0, 0, 0)))
        }
        val imageView = ImageView(this).apply {
            setImageURI(Uri.parse(uriString))
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(24, 24, 24, 24)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.setContentView(
            imageView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        dialog.show()
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return

        val desiredLocale = if (prefs.language == PrefsManager.LANG_EN) {
            Locale.US
        } else {
            Locale("ms", "MY")
        }

        val availability = engine.setLanguage(desiredLocale)
        if (availability == TextToSpeech.LANG_MISSING_DATA ||
            availability == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            engine.setLanguage(Locale.ENGLISH)
        }
        engine.setSpeechRate(0.95f)
        isTtsReady = true

        pendingSpeakText?.let { text ->
            pendingSpeakText = null
            speakWarning(text)
        }
    }

    private fun speakWarning(text: String) {
        if (!isTtsReady || text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "perisai_warning_tts")
    }

    private fun resolveShareableImageUri(): Uri? {
        val raw = currentImageUriString ?: return null
        val parsed = Uri.parse(raw)
        val file = when (parsed.scheme) {
            "file" -> parsed.path?.let { File(it) }
            else -> null
        } ?: return null

        if (!file.exists()) return null
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    }

    private fun sendWhatsAppFamilyAlert() {
        val configuredDigits = prefs.configuredFamilyDigits()
        val alertText = currentResult?.familyAlertMessage?.ifBlank { null }
            ?: currentResult?.spokenWarning
            ?: "PerisaiKasih Alert: Potential scam detected."
        val shareImageUri = resolveShareableImageUri()

        if (shareImageUri != null) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, shareImageUri)
                putExtra(Intent.EXTRA_TEXT, alertText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (configuredDigits.isNotEmpty()) {
                    putExtra("jid", "$configuredDigits@s.whatsapp.net")
                }
            }
            if (tryLaunchWhatsAppSend(sendIntent)) {
                return
            }
        }

        // Fallback when no screenshot is present (e.g. offline preview) or WhatsApp image intent fails
        if (configuredDigits.isNotEmpty()) {
            val encoded = URLEncoder.encode(alertText, "UTF-8")
            val waUri = Uri.parse("https://wa.me/$configuredDigits?text=$encoded")
            if (tryStartActivity(Intent(Intent.ACTION_VIEW, waUri))) return
        }

        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, alertText)
        }
        if (tryLaunchWhatsAppSend(textIntent)) return

        val msg = if (prefs.language == PrefsManager.LANG_EN) {
            "Unable to open WhatsApp."
        } else {
            "Tidak dapat membuka WhatsApp."
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun tryLaunchWhatsAppSend(baseIntent: Intent): Boolean {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val targeted = Intent(baseIntent).setPackage(pkg)
            if (tryStartActivity(targeted)) return true
        }
        val chooserTitle = if (prefs.language == PrefsManager.LANG_EN) {
            "Share Scam Alert"
        } else {
            "Kongsi Amaran Penipuan"
        }
        return tryStartActivity(Intent.createChooser(baseIntent, chooserTitle))
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        const val EXTRA_RESULT_JSON = "extra_result_json"
        const val EXTRA_IMAGE_URI = "extra_image_uri"
        const val EXTRA_REDACTED_COUNT = "extra_redacted_count"
        const val EXTRA_AUDIO_INCLUDED = "extra_audio_included"
    }
}
