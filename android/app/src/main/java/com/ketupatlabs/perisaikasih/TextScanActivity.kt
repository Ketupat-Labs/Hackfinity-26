package com.ketupatlabs.perisaikasih

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.ketupatlabs.perisaikasih.databinding.ActivityTextScanBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Popup window that scans text coming from another app:
 *  - "Scan message" in the text-selection menu (ACTION_PROCESS_TEXT, e.g. Gmail, Chrome)
 *  - "ScamGuard" in the Share sheet (ACTION_SEND text/plain, e.g. Google Messages)
 *  - "Scan copied text" on the dashboard (clipboard, e.g. a number from the Phone app's call log)
 *
 * Personal data is masked on-device before anything leaves the phone. The result is
 * saved to Scan History and the dashboard counters.
 */
class TextScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTextScanBinding
    private lateinit var prefs: PrefsManager
    private var scanStarted = false

    private val isEn get() = prefs.language == PrefsManager.LANG_EN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        binding = ActivityTextScanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setFinishOnTouchOutside(false)

        binding.btnScanOk.setOnClickListener { finish() }
        binding.btnScanOpenApp.text = if (isEn) "Open app" else "Buka aplikasi"
        binding.btnScanOpenApp.setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            finish()
        }

        val text = extractText(intent)
        if (text.isNullOrBlank()) {
            showEmpty()
            return
        }
        if (savedInstanceState == null || !scanStarted) {
            scanStarted = true
            runScan(text, resolveSourceApp(text))
        }
    }

    private fun extractText(intent: Intent?): String? {
        intent ?: return null
        return when (intent.action) {
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
                listOf(subject, body).filter { it.isNotBlank() }.joinToString("\n")
            }
            else -> intent.getStringExtra(EXTRA_TEXT_TO_SCAN)
        }
    }

    /**
     * Best-effort name of where the text came from. Uses the calling app when Android reveals it
     * (text-selection menu); the share sheet hides it, so otherwise we label by content type.
     */
    private fun resolveSourceApp(text: String): String {
        val pkg = callingPackage
            ?: referrer?.takeIf { it.scheme == "android-app" }?.host
        if (pkg != null && pkg !in IGNORED_CALLERS && pkg != packageName) {
            appLabel(pkg)?.let { return it }
        }
        return when {
            PHONE_ONLY.matches(text) -> if (isEn) "Phone call" else "Panggilan telefon"
            !intent.getStringExtra(Intent.EXTRA_SUBJECT).isNullOrBlank() ->
                if (isEn) "Email" else "E-mel"
            else -> intent.getStringExtra(EXTRA_SOURCE_LABEL)
                ?: if (isEn) "SMS / Chat" else "SMS / Chat"
        }
    }

    private fun appLabel(pkg: String): String? = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") packageManager.getApplicationInfo(pkg, 0)
        }
        packageManager.getApplicationLabel(info).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private fun runScan(rawText: String, sourceApp: String) {
        binding.tvScanSource.text = sourceApp
        binding.tvScanLoading.text = if (isEn) "Scanning message…" else "Menyemak mesej…"
        binding.llScanLoading.visibility = View.VISIBLE
        binding.llScanResult.visibility = View.GONE

        lifecycleScope.launch {
            val (maskedText, piiCount) = withContext(Dispatchers.Default) { maskPii(rawText) }

            // Prefer the backend AI (it only ever sees masked text); fall back to on-device rules.
            var onDevice = false
            val json = prefs.backendUrl.takeIf { it.isNotBlank() }?.let { url ->
                ApiClient.analyzeText(url, maskedText, sourceApp, prefs.language).getOrNull()
            }?.takeIf { runCatching { ScamAnalysisResult.fromJson(it) }.isSuccess }
                ?: withContext(Dispatchers.Default) {
                    onDevice = true
                    TextScamDetector.analyze(rawText, prefs.language)
                }

            val result = ScamAnalysisResult.fromJson(json)
            prefs.recordScan(
                riskLevel = result.riskLevel,
                scamCategory = result.scamCategory,
                sourceApp = sourceApp,
                maskedSnippet = maskedText,
                redFlags = result.redFlags,
                piiRedactedCount = piiCount
            )
            showResult(result, maskedText, onDevice, piiCount)
        }
    }

    private fun showResult(result: ScamAnalysisResult, maskedText: String, onDevice: Boolean, piiCount: Int) {
        val isNumber = PHONE_ONLY.matches(maskedText)
        val (titleRes, colorRes, bgRes, iconRes) = when (result.riskLevel) {
            "RED" -> Quad(
                when {
                    isNumber && isEn -> "This number is a SCAM"
                    isNumber -> "Nombor ini PENIPUAN"
                    isEn -> "This message is a SCAM"
                    else -> "Mesej ini PENIPUAN"
                },
                R.color.pk_red_bg, R.color.pk_red_light, R.drawable.ic_shield_alert
            )
            "GREEN" -> Quad(
                if (isEn) "Looks safe" else "Kelihatan selamat",
                R.color.pk_emerald_primary, R.color.pk_emerald_light, R.drawable.ic_shield_check
            )
            else -> Quad(
                if (isEn) "Be careful — possible scam" else "Berhati-hati — mungkin penipuan",
                R.color.pk_amber_bg, R.color.pk_amber_light, R.drawable.ic_warning
            )
        }
        val color = ContextCompat.getColor(this, colorRes)

        binding.llVerdictHeader.setBackgroundColor(ContextCompat.getColor(this, bgRes))
        binding.ivVerdictIcon.setImageResource(iconRes)
        binding.ivVerdictIcon.setColorFilter(color)
        binding.tvVerdictTitle.text = titleRes
        binding.tvVerdictTitle.setTextColor(color)
        binding.tvVerdictCategory.text = buildString {
            append(result.scamCategory)
            if (result.confidenceScore > 0) append(" · ${(result.confidenceScore * 100).toInt()}%")
        }

        binding.tvScanSnippet.text = "“${maskedText.trim()}”"

        binding.tvFlagsTitle.text = when (result.riskLevel) {
            "GREEN" -> if (isEn) "What we checked" else "Apa yang disemak"
            else -> if (isEn) "Why this is suspicious" else "Kenapa ini mencurigakan"
        }
        binding.llFlags.removeAllViews()
        result.redFlags.take(4).forEach { flag ->
            binding.llFlags.addView(TextView(this).apply {
                text = "•  $flag"
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@TextScanActivity, R.color.pk_text_primary))
                setPadding(0, 4, 0, 4)
            })
        }
        if (result.spokenWarning.isNotBlank()) {
            binding.llFlags.addView(TextView(this).apply {
                text = result.spokenWarning
                textSize = 15f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(color)
                setPadding(0, 12, 0, 0)
            })
        }

        binding.tvScanFooter.text = buildString {
            append(
                if (onDevice) {
                    if (isEn) "Checked on this phone (offline)." else "Disemak di telefon ini (luar talian)."
                } else {
                    if (isEn) "Checked by ScamGuard AI." else "Disemak oleh AI ScamGuard."
                }
            )
            if (piiCount > 0) {
                append(if (isEn) " $piiCount personal detail(s) hidden." else " $piiCount maklumat peribadi disembunyikan.")
            }
            append(if (isEn) " Saved to Scan History." else " Disimpan dalam Sejarah Semakan.")
        }

        binding.llScanLoading.visibility = View.GONE
        binding.llScanResult.visibility = View.VISIBLE
    }

    private fun showEmpty() {
        binding.tvScanSource.text = ""
        binding.llScanLoading.visibility = View.GONE
        binding.llScanResult.visibility = View.VISIBLE
        binding.llVerdictHeader.setBackgroundColor(ContextCompat.getColor(this, R.color.pk_navy_soft))
        binding.ivVerdictIcon.setImageResource(R.drawable.ic_shield)
        binding.ivVerdictIcon.setColorFilter(ContextCompat.getColor(this, R.color.pk_navy_primary))
        binding.tvVerdictTitle.text = if (isEn) "Nothing to scan" else "Tiada teks untuk disemak"
        binding.tvVerdictTitle.setTextColor(ContextCompat.getColor(this, R.color.pk_navy_primary))
        binding.tvVerdictCategory.text = if (isEn) {
            "Copy or select a message first, then try again."
        } else {
            "Salin atau pilih mesej dahulu, kemudian cuba lagi."
        }
        binding.tvScanSnippet.visibility = View.GONE
        binding.tvFlagsTitle.visibility = View.GONE
        binding.tvScanFooter.visibility = View.GONE
    }

    private data class Quad(val title: String, val color: Int, val bg: Int, val icon: Int)

    companion object {
        const val EXTRA_TEXT_TO_SCAN = "extra_text_to_scan"
        const val EXTRA_SOURCE_LABEL = "extra_source_label"

        private val PHONE_ONLY = Regex("""^\s*\+?[\d\s\-()]{7,18}\s*$""")
        private val IGNORED_CALLERS = setOf("android", "com.android.shell", "com.android.intentresolver")

        /**
         * Masks the user's own sensitive data (IC, bank/card numbers, OTP/TAC) line by line.
         * A bare phone number (e.g. a caller from the call log) is left as-is so it can be checked.
         */
        fun maskPii(text: String): Pair<String, Int> {
            if (PHONE_ONLY.matches(text)) return text.trim() to 0
            val otpContext = PiiMatcher.hasOtpKeyword(text)
            var count = 0
            val masked = text.lines().joinToString("\n") { line ->
                val spans = PiiMatcher.findSensitiveSpans(line, otpContext)
                if (spans.isEmpty()) return@joinToString line
                count += spans.size
                val sb = StringBuilder(line)
                spans.sortedByDescending { it.start }.forEach { span ->
                    sb.replace(span.start, span.endExclusive, "•••")
                }
                sb.toString()
            }
            return masked to count
        }

        fun scanIntent(context: Context, text: String, sourceLabel: String): Intent =
            Intent(context, TextScanActivity::class.java)
                .putExtra(EXTRA_TEXT_TO_SCAN, text)
                .putExtra(EXTRA_SOURCE_LABEL, sourceLabel)
    }
}
