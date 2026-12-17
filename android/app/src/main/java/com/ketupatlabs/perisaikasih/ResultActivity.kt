package com.ketupatlabs.perisaikasih

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityResultBinding
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

class ResultActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityResultBinding
    private lateinit var prefs: PrefsManager

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var currentResult: ScamAnalysisResult? = null
    private var pendingSpeakText: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        tts = TextToSpeech(this, this)

        binding.btnReplayTts.setOnClickListener {
            currentResult?.spokenWarning?.let { speakWarning(it) }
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

    private fun handleIntent(intent: Intent?) {
        val json = intent?.getStringExtra(EXTRA_RESULT_JSON)
        if (json.isNullOrBlank()) {
            finish()
            return
        }

        val result = try {
            ScamAnalysisResult.fromJson(json)
        } catch (e: Exception) {
            Toast.makeText(this, "Invalid analysis response", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentResult = result
        bindResult(result)

        val imageUriString = intent.getStringExtra(EXTRA_IMAGE_URI)
        if (!imageUriString.isNullOrBlank()) {
            binding.cardScreenshot.visibility = View.VISIBLE
            binding.ivRedactedScreenshot.setImageURI(Uri.parse(imageUriString))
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

    private fun bindResult(result: ScamAnalysisResult) {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val confidencePct = (result.confidenceScore * 100.0).roundToInt().coerceIn(0, 100)

        when (result.riskLevel) {
            "RED" -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_red_bg))
                binding.tvRiskTitle.text = if (isEn) {
                    "🚨 DANGER — SCAM DETECTED"
                } else {
                    "🚨 BAHAYA — PENIPUAN"
                }
            }
            "GREEN" -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_green_bg))
                binding.tvRiskTitle.text = if (isEn) {
                    "✅ LOOKS SAFE"
                } else {
                    "✅ SELAMAT"
                }
            }
            else -> {
                binding.bannerVerdict.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_amber_bg))
                binding.tvRiskTitle.text = if (isEn) {
                    "⚠️ BE CAREFUL"
                } else {
                    "⚠️ BERHATI-HATI"
                }
            }
        }

        binding.tvScamCategory.text = result.scamCategory
        binding.tvConfidence.text = if (isEn) {
            "Confidence: $confidencePct%"
        } else {
            "Keyakinan: $confidencePct%"
        }

        binding.tvWarningHeader.text = if (isEn) "PerisaiKasih Advice" else "Nasihat PerisaiKasih"
        binding.tvSpokenWarning.text = result.spokenWarning.ifBlank {
            if (isEn) "No voice warning provided." else "Tiada nasihat suara."
        }
        binding.btnReplayTts.text = if (isEn) "🔊 Replay Voice" else "🔊 Dengar Semula"
        binding.tvRedFlagsHeader.text = if (isEn) "Warning Signs Found" else "Tanda Amaran Dikesan"
        binding.tvScreenshotLabel.text = if (isEn) {
            "🔒 Redacted Screenshot (PII Removed)"
        } else {
            "🔒 Gambar Disaring (Maklumat Peribadi Dipadam)"
        }
        binding.btnAlertFamily.text = if (isEn) {
            "📲 Alert Family on WhatsApp"
        } else {
            "📲 Beritahu Keluarga (WhatsApp)"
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
                    "🎭 Deepfake / AI Media Detected$note"
                } else {
                    "🎭 Deepfake / Media AI Dikesan$note"
                }
            } else {
                binding.tvDeepfakeAlert.visibility = View.GONE
            }

            if (showCrossApp) {
                binding.tvCrossAppAlert.visibility = View.VISIBLE
                binding.tvCrossAppAlert.text = if (isEn) {
                    "🔀 Cross-App Escalation: Scammer is trying to move you to another app."
                } else {
                    "🔀 Taktik Pindah Aplikasi: Penipu cuba memindahkan anda ke aplikasi lain."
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
                    textSize = 19f
                    setTextColor(ContextCompat.getColor(this@ResultActivity, R.color.pk_text_primary))
                    setLineSpacing(4f, 1.15f)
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

    private fun sendWhatsAppFamilyAlert() {
        val rawPhone = prefs.familyPhone
        val digits = rawPhone.filter { it.isDigit() }
        if (digits.isEmpty()) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Please set a Trusted Family WhatsApp Number in setup first."
            } else {
                "Sila tetapkan Nombor WhatsApp Keluarga dahulu."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }

        val alertText = currentResult?.familyAlertMessage?.ifBlank { null }
            ?: currentResult?.spokenWarning
            ?: "PerisaiKasih Alert: Potential scam detected."

        val encoded = URLEncoder.encode(alertText, "UTF-8")
        val waUri = Uri.parse("https://wa.me/$digits?text=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, waUri)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Unable to open WhatsApp or browser."
            } else {
                "Tidak dapat membuka WhatsApp atau pelayar."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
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
    }
}
