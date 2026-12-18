package com.ketupatlabs.perisaikasih

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Drives the "AI Photo Scan" card (layout/view_ai_scan_card.xml): a scan line sweeping over the photo,
 * a progress bar and the forensic check currently running. Used while the photo is analysed.
 */
class AiScanAnimator(root: View, isEn: Boolean) {

    private val frame: View = root.findViewById(R.id.flAiScanFrame)
    private val image: ImageView = root.findViewById(R.id.ivAiScanImage)
    private val beam: View = root.findViewById(R.id.llAiScanBeam)
    private val title: TextView = root.findViewById(R.id.tvAiScanTitle)
    private val step: TextView = root.findViewById(R.id.tvAiScanStep)
    private val detail: TextView = root.findViewById(R.id.tvAiScanDetail)
    private val progress: ProgressBar = root.findViewById(R.id.pbAiScan)

    private val handler = Handler(Looper.getMainLooper())
    private var beamAnimator: ObjectAnimator? = null
    private var progressAnimator: ObjectAnimator? = null
    private var stepIndex = 0

    private val sourcePill: TextView? =
        (root.findViewById<View>(R.id.aiScanCard) ?: root).findViewById(R.id.tvPopupSource)
    private val sourceText = PhotoScanActivity.sourceLabel(isEn)
    private val titleText = if (isEn) "AI Photo Scan" else "Imbasan Foto AI"
    private val doneText = if (isEn) "Scan complete" else "Imbasan selesai"
    private val steps = if (isEn) {
        listOf(
            "Scanning for AI…" to "Face & skin texture",
            "Analysing details…" to "Eyes, ears, teeth & hair edges",
            "Checking lighting…" to "Shadows, reflections & background",
            "Looking for AI traces…" to "GAN / diffusion artefacts & AI labels",
            "Almost done…" to "Weighing the evidence"
        )
    } else {
        listOf(
            "Mengimbas AI…" to "Wajah & tekstur kulit",
            "Menganalisis butiran…" to "Mata, telinga, gigi & tepi rambut",
            "Menyemak pencahayaan…" to "Bayang, pantulan & latar belakang",
            "Mencari kesan AI…" to "Artifak GAN / difusi & label AI",
            "Hampir siap…" to "Menilai bukti"
        )
    }

    private val nextStep = object : Runnable {
        override fun run() {
            if (stepIndex < steps.lastIndex) {
                showStep(stepIndex + 1)
                handler.postDelayed(this, STEP_MS)
            }
        }
    }

    fun start(bitmap: Bitmap?) {
        title.text = titleText
        sourcePill?.text = sourceText
        bitmap?.let(image::setImageBitmap)
        showStep(0)
        progress.progress = 0

        frame.post {
            val beamHeight = beam.height.toFloat()
            beamAnimator = ObjectAnimator.ofFloat(
                beam, View.TRANSLATION_Y, -beamHeight, frame.height.toFloat() - beamHeight / 4
            ).apply {
                duration = SWEEP_MS
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        }
        progressAnimator = ObjectAnimator.ofInt(progress, "progress", 0, 92).apply {
            duration = STEP_MS * steps.size
            interpolator = DecelerateInterpolator()
            start()
        }
        handler.postDelayed(nextStep, STEP_MS)
    }

    /** Shows the finished state (100%) — call just before leaving the scan screen. */
    fun complete() {
        handler.removeCallbacks(nextStep)
        progressAnimator?.cancel()
        progress.progress = 100
        step.text = doneText
        detail.text = ""
    }

    fun stop() {
        handler.removeCallbacks(nextStep)
        beamAnimator?.cancel()
        progressAnimator?.cancel()
    }

    private fun showStep(index: Int) {
        stepIndex = index
        step.text = steps[index].first
        detail.text = steps[index].second
    }

    companion object {
        private const val STEP_MS = 650L
        private const val SWEEP_MS = 1400L

        /** The scan screen stays up at least this long so the user can see what's being checked. */
        const val MIN_SCAN_MS = 3300L
        const val DONE_HOLD_MS = 450L
    }
}
