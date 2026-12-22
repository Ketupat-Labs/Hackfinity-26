package com.ketupatlabs.perisaikasih

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: PrefsManager
    private lateinit var windowManager: WindowManager

    private var overlayView: View? = null
    private var btnCheck: View? = null
    private var llScanningPill: LinearLayout? = null
    private var tvScanning: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    // Popup menu opened by tapping the shield: "Check this chat" / "Scan photo for AI"
    private var shieldMenuView: View? = null

    // Full-screen popup: "AI Photo Scan" animation, then the verdict card
    private var aiScanView: View? = null
    private var aiScanAnimator: AiScanAnimator? = null
    private var photoVerdictCard: PhotoVerdictCard? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth: Int = 0
    private var captureHeight: Int = 0

    private var isScanning = false
    @Volatile
    private var captureDeferred: CompletableDeferred<Bitmap?>? = null
    @Volatile
    private var allowFrameCaptureAfterMs: Long = 0L

    // Most recent frame, kept so a scan still works when no new frame arrives
    // (e.g. "Share one app" mode: hiding our shield doesn't change the shared app's picture).
    private var latestImage: Image? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.d(TAG, "MediaProjection stopped by system")
            serviceScope.launch {
                releaseCaptureResources()
                stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        stateListener?.invoke(true)
        prefs = PrefsManager(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SHIELD) {
            releaseCaptureResources()
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()

        if (intent != null) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            val resultData = IntentCompat.getParcelableExtra(
                intent,
                EXTRA_RESULT_DATA,
                Intent::class.java
            )
            if (resultCode == Activity.RESULT_OK && resultData != null) {
                releaseCaptureResources()
                val projectionManager =
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = projectionManager.getMediaProjection(resultCode, resultData)?.apply {
                    registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
                }
                setupPersistentVirtualDisplay()
            }
        }

        if (overlayView == null) {
            showFloatingOverlay()
        }

        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var serviceTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                serviceTypes = serviceTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIFICATION_ID, notification, serviceTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_shield)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun setupPersistentVirtualDisplay() {
        val projection = mediaProjection ?: return
        val (width, height, densityDpi) = getScreenMetrics()
        captureWidth = width
        captureHeight = height

        val handler = Handler(Looper.getMainLooper())
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ r ->
            val img = try {
                r.acquireLatestImage()
            } catch (e: Exception) {
                Log.w(TAG, "acquireLatestImage failed", e)
                null
            } ?: return@setOnImageAvailableListener

            val deferred = captureDeferred
            if (deferred != null && !deferred.isCompleted &&
                System.currentTimeMillis() >= allowFrameCaptureAfterMs
            ) {
                try {
                    val bmp = imageToBitmap(img, captureWidth, captureHeight)
                    deferred.complete(bmp)
                } catch (e: Exception) {
                    Log.e(TAG, "imageToBitmap failed", e)
                    deferred.complete(null)
                } finally {
                    img.close()
                }
            } else {
                // Keep only the newest frame (older ones are released so SurfaceFlinger never stalls)
                latestImage?.close()
                latestImage = img
            }
        }, handler)

        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "ScamGuardCapture",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun showFloatingOverlay() {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_shield, null)
        val checkButton = view.findViewById<View>(R.id.btnCheck)
        val scanningContainer = view.findViewById<LinearLayout>(R.id.llScanningPill)
        val scanningText = view.findViewById<TextView>(R.id.tvScanning)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        checkButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        overlayView?.let { windowManager.updateViewLayout(it, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        showShieldMenu()
                    }
                    true
                }

                else -> false
            }
        }

        overlayView = view
        btnCheck = checkButton
        llScanningPill = scanningContainer
        tvScanning = scanningText
        overlayParams = params
        windowManager.addView(view, params)
    }

    /** Popup shown when the shield is tapped: pick a scam check of the chat, or an AI photo scan. */
    @SuppressLint("InflateParams")
    private fun showShieldMenu() {
        if (isScanning) return
        removeShieldMenu()
        val isEn = prefs.language == PrefsManager.LANG_EN
        // A Service has no app theme; Material components (MaterialCardView) need one to inflate.
        val themed = ContextThemeWrapper(this, R.style.Theme_PerisaiKasih)
        val view = LayoutInflater.from(themed).inflate(R.layout.overlay_shield_menu, null)

        fun setText(id: Int, value: String) {
            view.findViewById<TextView>(id).text = value
        }
        setText(R.id.tvPopupSource, if (isEn) "On-screen check" else "Semakan skrin")
        setText(R.id.tvShieldMenuSubtitle, if (isEn) "What would you like me to check?" else "Apa yang anda mahu saya semak?")
        setText(R.id.tvOptCheckChatTitle, if (isEn) "Check this chat" else "Semak chat ini")
        setText(
            R.id.tvOptCheckChatDesc,
            if (isEn) "Scam messages, links & calls on screen" else "Mesej, pautan & panggilan penipuan di skrin"
        )
        setText(R.id.tvOptScanPhotoTitle, if (isEn) "Scan photo for AI" else "Imbas foto AI")
        setText(
            R.id.tvOptScanPhotoDesc,
            if (isEn) "Is this face real, or made by AI?" else "Adakah wajah ini asli, atau dibuat oleh AI?"
        )
        setText(
            R.id.tvShieldMenuPrivacy,
            if (isEn) "Your IC, bank numbers & OTP are hidden before anything leaves your phone."
            else "IC, nombor bank & OTP anda disembunyikan sebelum apa-apa keluar dari telefon."
        )

        view.findViewById<View>(R.id.flShieldMenuScrim).setOnClickListener { removeShieldMenu() }
        view.findViewById<View>(R.id.btnShieldMenuClose).setOnClickListener { removeShieldMenu() }
        view.findViewById<View>(R.id.optCheckChat).setOnClickListener {
            removeShieldMenu()
            onCheckTapped()
        }
        view.findViewById<View>(R.id.optScanPhoto).setOnClickListener {
            removeShieldMenu()
            onScanPhotoTapped()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(view, params)
        shieldMenuView = view
    }

    private fun removeShieldMenu() {
        shieldMenuView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        shieldMenuView = null
    }

    private fun ensureCaptureReady(): Boolean {
        if (mediaProjection != null && imageReader != null) return true
        val msg = if (prefs.language == PrefsManager.LANG_EN) {
            "Screen capture is not ready. Please restart ScamGuard from the app."
        } else {
            "Rakaman skrin belum bersedia. Sila aktifkan semula dari aplikasi."
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        return false
    }

    /**
     * Hides ScamGuard's own floating views, waits for a fresh frame and returns it (or null).
     * Callers must call [restoreOverlayViews] when done.
     */
    private suspend fun captureCleanFrame(): Bitmap? {
        val deferred = CompletableDeferred<Bitmap?>()
        allowFrameCaptureAfterMs = System.currentTimeMillis() + 200L
        captureDeferred = deferred

        btnCheck?.visibility = View.GONE
        llScanningPill?.visibility = View.GONE
        delay(200L)

        val frame = withTimeoutOrNull(1200L) { deferred.await() }
        captureDeferred = null
        return frame ?: pollLatestImageFallback()
    }

    private fun restoreOverlayViews() {
        llScanningPill?.visibility = View.GONE
        btnCheck?.visibility = View.VISIBLE
    }

    private fun showCaptureError() {
        val err = if (prefs.language == PrefsManager.LANG_EN) {
            "Unable to capture screen frame."
        } else {
            "Gagal merakam skrin."
        }
        Toast.makeText(this, err, Toast.LENGTH_LONG).show()
    }

    /** "Scan photo for AI": is the photo on screen AI-generated or manipulated? */
    private fun onScanPhotoTapped() {
        if (isScanning || !ensureCaptureReady()) return
        isScanning = true
        val isEn = prefs.language == PrefsManager.LANG_EN

        serviceScope.launch {
            try {
                val rawBitmap = captureCleanFrame() ?: run {
                    showCaptureError()
                    return@launch
                }
                val scaled = withContext(Dispatchers.Default) {
                    scaleBitmapMaxDimension(rawBitmap, MAX_PHOTO_DIMENSION).also {
                        if (it !== rawBitmap) rawBitmap.recycle()
                    }
                }
                val startedAt = SystemClock.elapsedRealtime()
                // Thumbnail for the verdict card (on-device redaction draws onto the analysed bitmap).
                val preview = scaled.copy(Bitmap.Config.ARGB_8888, false)
                val animator = showAiScanOverlay(isEn)

                val outcome = PhotoScanActivity.analyzeBitmap(
                    context = this@OverlayService,
                    prefs = prefs,
                    bitmap = scaled,
                    aiLabel = null, // a screen capture has no file metadata
                    sourceApp = PhotoScanActivity.sourceLabel(isEn)
                )

                delay((AiScanAnimator.MIN_SCAN_MS - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0))
                animator.complete()
                delay(AiScanAnimator.DONE_HOLD_MS)
                showPhotoVerdict(outcome, preview)
            } catch (e: Exception) {
                Log.e(TAG, "Error during photo check", e)
                removeAiScanOverlay()
                Toast.makeText(
                    this@OverlayService,
                    "Error: ${e.localizedMessage ?: "Unexpected error"}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                restoreOverlayViews()
                isScanning = false
            }
        }
    }

    /** Turns the scan popup into the verdict popup; it stays until the user closes it. */
    private fun showPhotoVerdict(outcome: PhotoScanActivity.PhotoScanOutcome, preview: Bitmap) {
        val view = aiScanView ?: return
        aiScanAnimator?.stop()
        aiScanAnimator = null
        val themed = ContextThemeWrapper(this, R.style.Theme_PerisaiKasih)
        photoVerdictCard = PhotoVerdictCard(themed, view, prefs).also {
            it.show(outcome, preview) { removeAiScanOverlay() }
        }
        // The scan itself is see-through; dim lightly only behind the verdict card.
        view.findViewById<View>(R.id.flAiScanScrim).apply {
            setBackgroundColor(ContextCompat.getColor(this@OverlayService, R.color.pk_scan_scrim))
            setOnClickListener { removeAiScanOverlay() }
        }
    }

    @SuppressLint("InflateParams")
    private fun showAiScanOverlay(isEn: Boolean): AiScanAnimator {
        removeAiScanOverlay()
        // A Service has no app theme; Material components (MaterialCardView) need one to inflate.
        val themed = ContextThemeWrapper(this, R.style.Theme_PerisaiKasih)
        val view = LayoutInflater.from(themed).inflate(R.layout.overlay_ai_scan, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(view, params)
        aiScanView = view
        return AiScanAnimator(view, isEn).also {
            aiScanAnimator = it
            it.start(null) // see-through: the scan line sweeps over the real screen
        }
    }

    private fun removeAiScanOverlay() {
        aiScanAnimator?.stop()
        aiScanAnimator = null
        photoVerdictCard?.release()
        photoVerdictCard = null
        aiScanView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        aiScanView = null
    }

    private fun onCheckTapped() {
        if (isScanning || !ensureCaptureReady()) return

        isScanning = true

        serviceScope.launch {
            var audioFile: File? = null
            try {
                // 1-2. Hide our floating views and grab a clean frame
                val rawBitmap = captureCleanFrame() ?: run {
                    showCaptureError()
                    return@launch
                }

                val isEn = prefs.language == PrefsManager.LANG_EN
                val hasAudioPerm = ContextCompat.checkSelfPermission(
                    this@OverlayService,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val shouldRecordAudio = prefs.audioCaptureEnabled && hasAudioPerm

                tvScanning?.text = when {
                    shouldRecordAudio && isEn -> "Listening & Redacting..."
                    shouldRecordAudio -> "Mendengar & Menapis..."
                    isEn -> "Redacting PII..."
                    else -> "Menapis Maklumat..."
                }
                llScanningPill?.visibility = View.VISIBLE

                val scaledBitmap = withContext(Dispatchers.Default) {
                    scaleBitmapMaxDimension(rawBitmap, MAX_IMAGE_DIMENSION).also { scaled ->
                        if (scaled !== rawBitmap) {
                            rawBitmap.recycle()
                        }
                    }
                }

                // 3. Run on-device ML Kit PII Redaction and short audio capture concurrently
                val redactionResult: RedactionResult
                coroutineScope {
                    val redactionDeferred = async {
                        PiiRedactor.redactWithStats(scaledBitmap)
                    }
                    val audioDeferred = async {
                        if (shouldRecordAudio) {
                            AudioClipRecorder.recordSnippet(
                                context = this@OverlayService,
                                mediaProjection = mediaProjection,
                                cacheDir = cacheDir
                            )
                        } else {
                            null
                        }
                    }
                    redactionResult = redactionDeferred.await()
                    audioFile = audioDeferred.await()
                }

                // 4. Compress redacted Bitmap to JPEG & upload image + optional audio
                tvScanning?.text = if (isEn) "Analyzing..." else "Menganalisis..."
                val jpegFile = withContext(Dispatchers.IO) {
                    saveBitmapToCache(redactionResult.bitmap)
                }
                redactionResult.bitmap.recycle()

                val apiResult = ApiClient.analyzeScreen(
                    baseUrl = prefs.backendUrl,
                    imageFile = jpegFile,
                    audioFile = audioFile,
                    sourceApp = "screen_capture",
                    language = prefs.language,
                    deviceId = "android_senior_demo",
                    useMock = false
                )

                apiResult.onSuccess { json ->
                    try {
                        val parsed = ScamAnalysisResult.fromJson(json)
                        prefs.recordScan(
                            riskLevel = parsed.riskLevel,
                            scamCategory = parsed.scamCategory,
                            sourceApp = if (isEn) "Screen check" else "Semakan skrin",
                            maskedSnippet = "",
                            redFlags = parsed.redFlags,
                            piiRedactedCount = redactionResult.redactedCount
                        )
                    } catch (parseErr: Exception) {
                        Log.w(TAG, "Skipping analytics update due to invalid JSON", parseErr)
                    }
                }

                val payloadJson = apiResult.getOrElse { error ->
                    val errDetail = error.localizedMessage ?: "Network error"
                    Toast.makeText(this@OverlayService, errDetail, Toast.LENGTH_SHORT).show()
                    ScamAnalysisResult.networkErrorFallbackJson(prefs.language, errDetail)
                }

                // 5. Launch ResultActivity immediately
                val resultIntent = Intent(this@OverlayService, ResultActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(ResultActivity.EXTRA_RESULT_JSON, payloadJson)
                    putExtra(ResultActivity.EXTRA_IMAGE_URI, Uri.fromFile(jpegFile).toString())
                    putExtra(ResultActivity.EXTRA_REDACTED_COUNT, redactionResult.redactedCount)
                    putExtra(ResultActivity.EXTRA_AUDIO_INCLUDED, audioFile != null)
                }
                startActivity(resultIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Error during screen check", e)
                val errDetail = e.localizedMessage ?: "Unexpected error"
                Toast.makeText(
                    this@OverlayService,
                    "Error: $errDetail",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                audioFile?.delete()
                captureDeferred = null
                restoreOverlayViews()
                isScanning = false
            }
        }
    }

    private suspend fun pollLatestImageFallback(): Bitmap? {
        val reader = imageReader ?: return null
        // No fresh frame came in: use the newest frame we already have, if any.
        latestImage?.let { cached ->
            latestImage = null
            return try {
                withContext(Dispatchers.Default) { imageToBitmap(cached, captureWidth, captureHeight) }
            } catch (e: Exception) {
                Log.w(TAG, "Cached frame unusable", e)
                null
            } finally {
                cached.close()
            }
        }
        repeat(6) {
            val img = try {
                reader.acquireLatestImage()
            } catch (_: Exception) {
                null
            }
            if (img != null) {
                return try {
                    withContext(Dispatchers.Default) {
                        imageToBitmap(img, captureWidth, captureHeight)
                    }
                } finally {
                    img.close()
                }
            }
            delay(100L)
        }
        return null
    }

    private fun getScreenMetrics(): Triple<Int, Int, Int> {
        val densityDpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
        }
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width

        val paddedBitmap = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888
        )
        paddedBitmap.copyPixelsFromBuffer(buffer)

        return if (rowPadding == 0) {
            paddedBitmap
        } else {
            val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
            paddedBitmap.recycle()
            cropped
        }
    }

    private fun scaleBitmapMaxDimension(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val longest = max(width, height)
        if (longest <= maxDim) return bitmap

        val scale = maxDim.toFloat() / longest.toFloat()
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun saveBitmapToCache(bitmap: Bitmap): File {
        val outFile = File(cacheDir, "redacted_capture_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
            fos.flush()
        }
        return outFile
    }

    private fun releaseCaptureResources() {
        latestImage?.close()
        latestImage = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        stateListener?.invoke(false)
        serviceScope.cancel()
        overlayView?.let {
            if (it.isAttachedToWindow) {
                windowManager.removeView(it)
            }
        }
        overlayView = null
        removeShieldMenu()
        removeAiScanOverlay()
        releaseCaptureResources()
    }

    companion object {
        private const val TAG = "OverlayService"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val ACTION_STOP_SHIELD = "com.ketupatlabs.perisaikasih.ACTION_STOP_SHIELD"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var stateListener: ((Boolean) -> Unit)? = null

        fun stopShield(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }

        fun clearCachedCaptures(cacheDir: File) {
            cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("redacted_capture_") ||
                    file.name.startsWith("audio_capture_")
                ) {
                    file.delete()
                }
            }
        }

        private const val CHANNEL_ID = "perisai_kasih_shield"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_IMAGE_DIMENSION = 1024
        private const val MAX_PHOTO_DIMENSION = 1536
        private const val JPEG_QUALITY = 75
    }
}
