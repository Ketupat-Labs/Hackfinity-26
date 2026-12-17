package com.ketupatlabs.perisaikasih

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    private var btnCheck: TextView? = null
    private var tvScanning: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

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
        prefs = PrefsManager(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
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
            .setSmallIcon(android.R.drawable.ic_dialog_info)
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
                // Drain buffer so SurfaceFlinger never stalls
                img.close()
            }
        }, handler)

        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "PerisaiKasihCapture",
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
        val checkButton = view.findViewById<TextView>(R.id.btnCheck)
        val scanningPill = view.findViewById<TextView>(R.id.tvScanning)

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
                        onCheckTapped()
                    }
                    true
                }

                else -> false
            }
        }

        overlayView = view
        btnCheck = checkButton
        tvScanning = scanningPill
        overlayParams = params
        windowManager.addView(view, params)
    }

    private fun onCheckTapped() {
        if (isScanning) return
        if (mediaProjection == null || imageReader == null) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Screen capture is not ready. Please restart PerisaiKasih from the app."
            } else {
                "Rakaman skrin belum bersedia. Sila aktifkan semula dari aplikasi."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }

        isScanning = true
        Toast.makeText(this, "Mengimbas skrin... / Scanning screen...", Toast.LENGTH_SHORT).show()

        serviceScope.launch {
            try {
                // 1. Arm capture after 200ms and hide floating button to trigger a clean frame
                val deferred = CompletableDeferred<Bitmap?>()
                allowFrameCaptureAfterMs = System.currentTimeMillis() + 200L
                captureDeferred = deferred

                btnCheck?.visibility = View.GONE
                tvScanning?.visibility = View.GONE
                delay(200L)

                // 2. Wait for the fresh frame from ImageReader (with fallback poll)
                var rawBitmap = withTimeoutOrNull(1200L) {
                    deferred.await()
                }
                captureDeferred = null

                if (rawBitmap == null) {
                    // Fallback: poll acquireLatestImage() directly in case listener missed a frame
                    rawBitmap = pollLatestImageFallback()
                }

                if (rawBitmap == null) {
                    val err = if (prefs.language == PrefsManager.LANG_EN) {
                        "Unable to capture screen frame."
                    } else {
                        "Gagal merakam skrin."
                    }
                    Toast.makeText(this@OverlayService, err, Toast.LENGTH_LONG).show()
                    return@launch
                }

                // Show scanning indicator now that the screen frame is captured
                tvScanning?.text = if (prefs.language == PrefsManager.LANG_EN) {
                    "Scanning..."
                } else {
                    "Memeriksa..."
                }
                tvScanning?.visibility = View.VISIBLE

                val scaledBitmap = withContext(Dispatchers.Default) {
                    scaleBitmapMaxDimension(rawBitmap, MAX_IMAGE_DIMENSION).also { scaled ->
                        if (scaled !== rawBitmap) {
                            rawBitmap.recycle()
                        }
                    }
                }

                // 3. On-device ML Kit PII Redaction
                val redactedBitmap = PiiRedactor.redact(scaledBitmap)

                // 4. Compress redacted Bitmap to JPEG (quality = 75) & upload
                val jpegFile = withContext(Dispatchers.IO) {
                    saveBitmapToCache(redactedBitmap)
                }
                redactedBitmap.recycle()

                val apiResult = ApiClient.analyzeScreen(
                    baseUrl = prefs.backendUrl,
                    imageFile = jpegFile,
                    sourceApp = "screen_capture",
                    language = prefs.language,
                    deviceId = "android_senior_demo",
                    useMock = false
                )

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
                captureDeferred = null
                tvScanning?.visibility = View.GONE
                btnCheck?.visibility = View.VISIBLE
                isScanning = false
            }
        }
    }

    private suspend fun pollLatestImageFallback(): Bitmap? {
        val reader = imageReader ?: return null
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
        serviceScope.cancel()
        overlayView?.let {
            if (it.isAttachedToWindow) {
                windowManager.removeView(it)
            }
        }
        overlayView = null
        releaseCaptureResources()
    }

    companion object {
        private const val TAG = "OverlayService"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "perisai_kasih_shield"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_IMAGE_DIMENSION = 1024
        private const val JPEG_QUALITY = 75
    }
}
