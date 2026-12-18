package com.ketupatlabs.perisaikasih

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Binds the photo-check verdict card ([R.layout.view_photo_verdict_card]) found under [root],
 * reads the warning aloud and handles "Tell my family". Used by the floating-shield popup and by
 * Share → Check photo. Call [release] when the card goes away.
 */
class PhotoVerdictCard(
    private val context: Context,
    private val root: View,
    private val prefs: PrefsManager
) : TextToSpeech.OnInitListener {

    private val isEn = prefs.language == PrefsManager.LANG_EN
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var result: ScamAnalysisResult? = null
    private var imageFile: File? = null

    fun show(outcome: PhotoScanActivity.PhotoScanOutcome, thumbnail: Bitmap?, onClose: () -> Unit) {
        val r = ScamAnalysisResult.fromJson(outcome.json)
        result = r
        imageFile = outcome.imageFile

        root.findViewById<View>(R.id.aiScanCard)?.visibility = View.GONE
        root.findViewById<View>(R.id.photoVerdictCard).visibility = View.VISIBLE

        val card = root.findViewById<View>(R.id.photoVerdictCard)
        card.findViewById<TextView>(R.id.tvPopupSource)?.text = PhotoScanActivity.sourceLabel(isEn)

        val style = styleFor(r)
        val red = ContextCompat.getColor(context, style.colorRes)
        root.findViewById<View>(R.id.llVerdictBanner)
            .setBackgroundColor(ContextCompat.getColor(context, style.lightColorRes))
        root.findViewById<ImageView>(R.id.ivVerdictIcon).apply {
            setImageResource(style.iconRes)
            imageTintList = ColorStateList.valueOf(red)
        }
        root.findViewById<TextView>(R.id.tvVerdictTitle).apply {
            text = style.title
            setTextColor(red)
        }
        text(R.id.tvVerdictSubtitle, style.subtitle)

        root.findViewById<ImageView>(R.id.ivVerdictThumb).setImageBitmap(thumbnail)
        root.findViewById<TextView>(R.id.tvVerdictStamp).apply {
            text = style.stamp
            backgroundTintList = ColorStateList.valueOf(red)
        }

        val percent = (r.confidenceScore.coerceIn(0.0, 1.0) * 100).roundToInt()
        text(R.id.tvVerdictConfidenceLabel, style.confidenceLabel)
        root.findViewById<TextView>(R.id.tvVerdictConfidence).apply {
            text = "$percent%"
            setTextColor(red)
        }
        root.findViewById<ProgressBar>(R.id.pbVerdictConfidence).apply {
            progress = percent
            progressTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, style.barColorRes)
            )
        }
        text(R.id.tvVerdictCategory, r.scamCategory)

        root.findViewById<TextView>(R.id.tvVerdictNotes).apply {
            text = r.deepfakeNotes
            visibility = if (r.deepfakeNotes.isBlank()) View.GONE else View.VISIBLE
        }

        text(R.id.tvVerdictWhyTitle, if (isEn) "Why we think so" else "Kenapa kami berpendapat begitu")
        fillBullets(R.id.llVerdictReasons, r.redFlags, "•")

        text(R.id.tvVerdictAdviceTitle, if (isEn) "What you should do" else "Apa yang perlu anda buat")
        fillBullets(R.id.llVerdictAdvice, adviceFor(r), "✓")

        root.findViewById<MaterialButton>(R.id.btnVerdictListen).apply {
            text = if (isEn) "Read this to me" else "Bacakan untuk saya"
            setOnClickListener { speak(r.spokenWarning) }
        }
        root.findViewById<MaterialButton>(R.id.btnVerdictDone).apply {
            text = if (isEn) "OK, got it" else "OK, faham"
            setOnClickListener { onClose() }
        }
        root.findViewById<MaterialButton>(R.id.btnVerdictFamily).apply {
            text = if (isEn) "Tell my family" else "Beritahu keluarga"
            visibility = if (r.riskLevel == "GREEN") View.GONE else View.VISIBLE
            setOnClickListener {
                onClose()
                sendFamilyAlert()
            }
        }

        if (tts == null) tts = TextToSpeech(context.applicationContext, this)
        speak(r.spokenWarning)
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        val locale = if (isEn) Locale.US else Locale("ms", "MY")
        val availability = engine.setLanguage(locale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.ENGLISH)
        }
        engine.setSpeechRate(0.95f)
        ttsReady = true
        pendingSpeech?.let { pendingSpeech = null; speak(it) }
    }

    private fun speak(text: String) {
        if (text.isBlank()) return
        if (!ttsReady) {
            pendingSpeech = text
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scamguard_photo_verdict")
    }

    private data class VerdictStyle(
        val title: String,
        val subtitle: String,
        val stamp: String,
        val confidenceLabel: String,
        val colorRes: Int,
        val lightColorRes: Int,
        val barColorRes: Int,
        val iconRes: Int
    )

    private fun styleFor(r: ScamAnalysisResult): VerdictStyle = when (r.riskLevel) {
        "GREEN" -> VerdictStyle(
            title = if (isEn) "Looks like a real photo" else "Kelihatan seperti foto sebenar",
            subtitle = if (isEn) "No signs of AI or editing found" else "Tiada tanda AI atau suntingan ditemui",
            stamp = if (isEn) "REAL" else "ASLI",
            confidenceLabel = if (isEn) "Real-photo confidence" else "Keyakinan foto asli",
            colorRes = R.color.pk_green_bg,
            lightColorRes = R.color.pk_green_light,
            barColorRes = R.color.pk_green_border,
            iconRes = R.drawable.ic_shield_check
        )
        "AMBER" -> VerdictStyle(
            title = if (isEn) "Suspicious photo" else "Foto mencurigakan",
            subtitle = if (isEn) "Shows signs of AI or editing" else "Ada tanda AI atau suntingan",
            stamp = "AI?",
            confidenceLabel = if (isEn) "AI likelihood" else "Kebarangkalian AI",
            colorRes = R.color.pk_amber_bg,
            lightColorRes = R.color.pk_amber_light,
            barColorRes = R.color.pk_amber_border,
            iconRes = R.drawable.ic_warning
        )
        else -> if (r.deepfakeDetected) VerdictStyle(
            title = if (isEn) "This photo is AI-generated" else "Foto ini dijana AI",
            subtitle = if (isEn) "The person in it is not real" else "Orang dalam foto ini tidak wujud",
            stamp = "AI",
            confidenceLabel = if (isEn) "AI likelihood" else "Kebarangkalian AI",
            colorRes = R.color.pk_red_bg,
            lightColorRes = R.color.pk_red_light,
            barColorRes = R.color.pk_red_border,
            iconRes = R.drawable.ic_shield_alert
        ) else VerdictStyle(
            title = if (isEn) "This photo is fake / edited" else "Foto ini palsu / disunting",
            subtitle = if (isEn) "This photo has been tampered with" else "Foto ini telah diubah suai",
            stamp = if (isEn) "FAKE" else "PALSU",
            confidenceLabel = if (isEn) "Fake likelihood" else "Kebarangkalian palsu",
            colorRes = R.color.pk_red_bg,
            lightColorRes = R.color.pk_red_light,
            barColorRes = R.color.pk_red_border,
            iconRes = R.drawable.ic_shield_alert
        )
    }

    private fun adviceFor(r: ScamAnalysisResult): List<String> = if (r.riskLevel == "GREEN") {
        if (isEn) listOf(
            "A real photo can still be stolen from someone else's profile",
            "Never send money to someone you have only met online"
        ) else listOf(
            "Foto sebenar masih boleh dicuri daripada profil orang lain",
            "Jangan hantar wang kepada orang yang hanya dikenali dalam talian"
        )
    } else {
        if (isEn) listOf(
            "Don't send money, bank details or OTP codes to this person",
            "Ask for a live video call — a fake AI face can't hold one",
            "Tell a family member before you reply"
        ) else listOf(
            "Jangan hantar wang, maklumat bank atau kod OTP kepada orang ini",
            "Minta panggilan video secara langsung — wajah AI palsu tidak boleh melakukannya",
            "Beritahu ahli keluarga sebelum anda membalas"
        )
    }

    private fun text(id: Int, value: String) {
        root.findViewById<TextView>(id).text = value
    }

    private fun fillBullets(containerId: Int, items: List<String>, bullet: String) {
        val container = root.findViewById<LinearLayout>(containerId)
        container.removeAllViews()
        val gap = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6f, context.resources.displayMetrics).roundToInt()
        items.forEach { item ->
            container.addView(TextView(context).apply {
                text = "$bullet  $item"
                setTextColor(BULLET_TEXT_COLOR)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setLineSpacing(0f, 1.1f)
                setPadding(0, gap, 0, 0)
            })
        }
    }

    /** Opens WhatsApp (or the share sheet) with the masked photo and the family alert message. */
    private fun sendFamilyAlert() {
        val r = result ?: return
        val alertText = r.familyAlertMessage.ifBlank { r.spokenWarning }
        val digits = prefs.configuredFamilyDigits()
        val imageUri: Uri? = imageFile?.takeIf { it.exists() }?.let {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
        }

        if (imageUri != null) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, imageUri)
                putExtra(Intent.EXTRA_TEXT, alertText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (digits.isNotEmpty()) putExtra("jid", "$digits@s.whatsapp.net")
            }
            if (launchWhatsApp(send)) return
        }
        if (digits.isNotEmpty()) {
            val wa = Uri.parse("https://wa.me/$digits?text=${URLEncoder.encode(alertText, "UTF-8")}")
            if (tryStart(Intent(Intent.ACTION_VIEW, wa))) return
        }
        if (launchWhatsApp(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, alertText))) return
        Toast.makeText(
            context,
            if (isEn) "Unable to open WhatsApp." else "Tidak dapat membuka WhatsApp.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun launchWhatsApp(base: Intent): Boolean {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            if (tryStart(Intent(base).setPackage(pkg))) return true
        }
        return tryStart(Intent.createChooser(base, if (isEn) "Tell my family" else "Beritahu keluarga"))
    }

    private fun tryStart(intent: Intent): Boolean = try {
        // Works from the overlay Service as well as from an Activity.
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val BULLET_TEXT_COLOR = 0xFF0F172A.toInt()
    }
}
