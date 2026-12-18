package com.ketupatlabs.perisaikasih

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshDashboard()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        ensureAudioPermissionThenCapture()
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Audio permission skipped — ScamGuard will scan screen visuals only."
            } else {
                "Kebenaran audio dilangkau — ScamGuard akan imbas paparan skrin sahaja."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        refreshDashboard()
        requestScreenCapture()
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, OverlayService::class.java).apply {
                putExtra(OverlayService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(OverlayService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            refreshDashboard()
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "ScamGuard Shield is active!"
            } else {
                "ScamGuard aktif!"
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        } else {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Screen capture permission is required to check messages."
            } else {
                "Kebenaran rakaman skrin diperlukan untuk menyemak mesej."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)

        // Onboarding Gate: first launch or after full demo reset
        if (!prefs.hasCompletedOnboarding) {
            startActivity(Intent(this, IntroActivity::class.java))
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiUtils.applyEdgeToEdgePadding(binding.headerMain, binding.scrollMain)

        // Set side menu drawer width to 50% of parent screen width
        binding.drawerNav.post {
            val halfWidth = (resources.displayMetrics.widthPixels * 0.5f).toInt()
            val params = binding.drawerNav.layoutParams
            params.width = halfWidth
            binding.drawerNav.layoutParams = params
        }

        // Menu Toggle Button listener (Right side drawer)
        binding.btnToggleMenu.setOnClickListener {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
                binding.drawerLayout.closeDrawer(GravityCompat.END)
            } else {
                binding.drawerLayout.openDrawer(GravityCompat.END)
            }
        }

        // Side Drawer Navigation items
        binding.btnNavAppSettings.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            val intent = Intent(this, SettingsActivity::class.java).apply {
                putExtra(SettingsActivity.EXTRA_INITIAL_TAB, SettingsActivity.TAB_APP)
            }
            startActivity(intent)
        }

        binding.btnNavDemoSettings.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            val intent = Intent(this, SettingsActivity::class.java).apply {
                putExtra(SettingsActivity.EXTRA_INITIAL_TAB, SettingsActivity.TAB_DEMO)
            }
            startActivity(intent)
        }

        binding.btnScanClipboard.setOnClickListener { scanClipboard() }
        binding.btnViewHistory.setOnClickListener {
            startActivity(Intent(this, ScanHistoryActivity::class.java))
        }

        binding.btnNavDemoChat.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, DemoChatActivity::class.java))
        }

        // Close drawer on Back press if open
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.END)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        binding.btnToggleShield.setOnClickListener {
            if (OverlayService.isServiceRunning) {
                OverlayService.stopShield(this)
                refreshDashboard()
                val msg = if (prefs.language == PrefsManager.LANG_EN) {
                    "ScamGuard Shield stopped."
                } else {
                    "ScamGuard dihentikan."
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            } else {
                startShieldFlow()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        OverlayService.stateListener = {
            runOnUiThread { refreshDashboard() }
        }
    }

    override fun onStop() {
        OverlayService.stateListener = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        if (!prefs.hasCompletedOnboarding) {
            startActivity(Intent(this, IntroActivity::class.java))
            finish()
            return
        }
        refreshDashboard()
    }

    /** Scans whatever the user last copied (a message, an email, or a caller's number). */
    private fun scanClipboard() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
            .orEmpty()
        if (text.isBlank()) {
            Toast.makeText(
                this,
                if (isEn) {
                    "Nothing copied yet. Long-press a message or number and tap Copy first."
                } else {
                    "Tiada teks disalin. Tekan lama mesej atau nombor dan pilih Salin dahulu."
                },
                Toast.LENGTH_LONG
            ).show()
            return
        }
        startActivity(
            TextScanActivity.scanIntent(this, text, if (isEn) "Copied text" else "Teks disalin")
        )
    }

    private fun startShieldFlow() {
        if (prefs.backendUrl.isBlank()) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Please set the Backend Tunnel URL in Demo & Server Settings first."
            } else {
                "Sila tetapkan URL Pelayan di Tetapan Pelayan & Demo dahulu."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            val intent = Intent(this, SettingsActivity::class.java).apply {
                putExtra(SettingsActivity.EXTRA_INITIAL_TAB, SettingsActivity.TAB_DEMO)
            }
            startActivity(intent)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "Please allow Display Over Other Apps first."
            } else {
                "Sila benarkan Tindanan Skrin dahulu."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ensureAudioPermissionThenCapture()
        }
    }

    private fun ensureAudioPermissionThenCapture() {
        if (prefs.audioCaptureEnabled &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            requestScreenCapture()
        }
    }

    private fun requestScreenCapture() {
        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // The shield checks whatever app is on screen, so ask for the whole screen.
        // Android 14+ then hides the "Share one app" choice (which would only ever capture one app).
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            projectionManager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            projectionManager.createScreenCaptureIntent()
        }
        mediaProjectionLauncher.launch(captureIntent)
    }

    private fun refreshDashboard() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val overlayGranted = Settings.canDrawOverlays(this)
        val audioPermGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val running = OverlayService.isServiceRunning

        // Drawer Menu strings
        binding.tvDrawerTitle.text = if (isEn) "Navigation" else "Navigasi"
        binding.btnNavAppSettings.text = if (isEn) "App Settings" else "Tetapan Aplikasi"
        binding.btnNavDemoSettings.text = if (isEn) "Server & Demo" else "Pelayan & Demo"
        binding.btnNavDemoChat.text = if (isEn) "Scam Demo Chat" else "Chat Demo Penipuan"

        // Shield Status & Activation Card
        when {
            running -> {
                binding.llShieldStatusHeader.setBackgroundColor(
                    ContextCompat.getColor(this, R.color.pk_emerald_light)
                )
                binding.ivShieldStatusIcon.setImageResource(R.drawable.ic_shield_check)
                binding.ivShieldStatusIcon.setColorFilter(
                    ContextCompat.getColor(this, R.color.pk_emerald_primary)
                )
                binding.tvShieldStatusTitle.text = if (isEn) "Protection Active" else "Perisai Aktif"
                binding.tvShieldStatusTitle.setTextColor(
                    ContextCompat.getColor(this, R.color.pk_emerald_primary)
                )
                binding.tvShieldStatusDesc.text = if (isEn) {
                    "Floating shield is live on your screen across messaging apps."
                } else {
                    "Butang terapung perisai sedang aktif di atas aplikasi mesej anda."
                }
            }
            overlayGranted -> {
                binding.llShieldStatusHeader.setBackgroundColor(
                    ContextCompat.getColor(this, R.color.pk_navy_soft)
                )
                binding.ivShieldStatusIcon.setImageResource(R.drawable.ic_shield)
                binding.ivShieldStatusIcon.setColorFilter(
                    ContextCompat.getColor(this, R.color.pk_navy_primary)
                )
                binding.tvShieldStatusTitle.text = if (isEn) "Protection Ready" else "Perisai Sedia"
                binding.tvShieldStatusTitle.setTextColor(
                    ContextCompat.getColor(this, R.color.pk_navy_primary)
                )
                binding.tvShieldStatusDesc.text = if (isEn) {
                    "Tap Activate Shield below to show the check button on your screen."
                } else {
                    "Tekan Aktifkan Perisai di bawah untuk paparkan butang semakan di skrin."
                }
            }
            else -> {
                binding.llShieldStatusHeader.setBackgroundColor(
                    ContextCompat.getColor(this, R.color.pk_amber_light)
                )
                binding.ivShieldStatusIcon.setImageResource(R.drawable.ic_shield_alert)
                binding.ivShieldStatusIcon.setColorFilter(
                    ContextCompat.getColor(this, R.color.pk_amber_bg)
                )
                binding.tvShieldStatusTitle.text = if (isEn) "Permission Required" else "Kebenaran Diperlukan"
                binding.tvShieldStatusTitle.setTextColor(
                    ContextCompat.getColor(this, R.color.pk_amber_bg)
                )
                binding.tvShieldStatusDesc.text = if (isEn) {
                    "Display over other apps permission is required to enable floating shield."
                } else {
                    "Kebenaran tindanan skrin diperlukan sebelum menghidupkan butang perisai."
                }
            }
        }

        binding.cardShieldStatus.strokeColor = ContextCompat.getColor(
            this,
            when {
                running -> R.color.pk_emerald_border
                overlayGranted -> R.color.pk_navy_primary
                else -> R.color.pk_amber_border
            }
        )

        binding.tvActiveLayersTitle.text = if (isEn) "Active Protection Layers" else "Lapisan Perlindungan Aktif"
        binding.tvOverlayLabel.text = if (isEn) "Screen Overlay Shield" else "Tindanan Skrin Perisai"
        binding.tvPiiLabel.text = if (isEn) "On-Device PII Masking" else "Tapisan PII di Telefon"
        binding.tvAudioLabel.text = if (isEn) "Audio Deepfake Check" else "Semakan Audio Deepfake"
        binding.tvFamilyLabel.text = if (isEn) "Trusted Family Contact" else "Kenalan Keluarga Dipercayai"

        binding.btnToggleShield.text = when {
            running && isEn -> "Stop Shield"
            running -> "Hentikan Perisai"
            isEn -> "Activate Shield"
            else -> "Aktifkan Perisai"
        }
        binding.btnToggleShield.setIconResource(
            if (running) R.drawable.ic_stop else R.drawable.ic_play
        )
        binding.btnToggleShield.setBackgroundColor(
            ContextCompat.getColor(
                this,
                if (running) R.color.pk_red_bg else R.color.pk_navy_primary
            )
        )
        binding.btnToggleShield.setTextColor(
            ContextCompat.getColor(
                this,
                if (running) R.color.white else R.color.pk_gold_bright
            )
        )
        binding.btnToggleShield.setIconTintResource(
            if (running) R.color.white else R.color.pk_gold_bright
        )

        binding.tvOverlayStatus.text = if (isEn) {
            if (overlayGranted) "Granted" else "Required"
        } else {
            if (overlayGranted) "Dibenarkan" else "Diperlukan"
        }
        binding.tvOverlayStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (overlayGranted) R.color.pk_emerald_primary else R.color.pk_amber_bg
            )
        )

        binding.tvPiiStatus.text = if (isEn) "Active" else "Aktif"

        binding.tvAudioStatus.text = when {
            !prefs.audioCaptureEnabled && isEn -> "Visual Only"
            !prefs.audioCaptureEnabled -> "Skrin Sahaja"
            audioPermGranted && isEn -> "Ready"
            audioPermGranted -> "Sedia"
            isEn -> "Prompt on Start"
            else -> "Minta Bila Mula"
        }
        binding.tvAudioStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (prefs.audioCaptureEnabled && audioPermGranted) {
                    R.color.pk_emerald_primary
                } else {
                    R.color.pk_text_secondary
                }
            )
        )

        val digits = prefs.configuredFamilyDigits()
        val contactLabel = prefs.familyContactName.ifBlank {
            digits.takeIf { it.isNotEmpty() }?.let { "+$it" }
        }
        binding.tvDashboardFamilyPill.text = when {
            contactLabel != null -> contactLabel
            isEn -> "WhatsApp Picker"
            else -> "Senarai WhatsApp"
        }

        // Protection Analytics Card
        binding.tvAnalyticsHeader.text = if (isEn) {
            "Protection Analytics"
        } else {
            "Analitik Perlindungan"
        }
        binding.tvMetricScamsValue.text = prefs.possibleScamsFlagged.toString()
        binding.tvMetricChecksValue.text = prefs.totalChecks.toString()
        binding.tvMetricPiiValue.text = prefs.totalPiiMasked.toString()

        binding.tvMetricScamsLabel.text = if (isEn) "Threats Flagged" else "Ancaman Dikesan"
        binding.tvMetricChecksLabel.text = if (isEn) "Total Checks" else "Jumlah Semakan"
        binding.tvMetricPiiLabel.text = if (isEn) "PII Masked" else "PII Ditapis"

        binding.tvMetricBreakdown.text = if (isEn) {
            "${prefs.highRiskScamsBlocked} High Risk · ${prefs.amberWarningsCount} Caution · ${prefs.greenSafeCount} Safe"
        } else {
            "${prefs.highRiskScamsBlocked} Risiko Tinggi · ${prefs.amberWarningsCount} Berhati-hati · ${prefs.greenSafeCount} Selamat"
        }

        val history = prefs.getScanHistory()
        val today = ScanStats.threatsToday(history)
        val week = ScanStats.threatsLast7Days(history)
        binding.tvMetricTrend.text = if (isEn) {
            "📈 Scams caught — Today: $today · Last 7 days: $week"
        } else {
            "📈 Penipuan dikesan — Hari ini: $today · 7 hari lepas: $week"
        }
        val sources = ScanStats.threatsBySource(history).take(3)
        binding.tvMetricSources.text = if (sources.isEmpty()) {
            if (isEn) "Top sources: none yet" else "Sumber utama: belum ada"
        } else {
            (if (isEn) "Top sources: " else "Sumber utama: ") +
                sources.joinToString(" · ") { "${it.first} (${it.second})" }
        }

        // Scan copied text card
        binding.tvScanTextTitle.text = if (isEn) "Check a Message" else "Semak Mesej"
        binding.tvScanTextDesc.text = if (isEn) {
            "In Messages, Gmail or Phone: select text and tap \"Scan message\", share it to ScamGuard, or copy it and tap below."
        } else {
            "Dalam Messages, Gmail atau Phone: pilih teks dan tekan \"Scan message\", kongsi ke ScamGuard, atau salin dan tekan di bawah."
        }
        binding.btnScanClipboard.text = if (isEn) "Scan Copied Text" else "Semak Teks Disalin"
        binding.btnViewHistory.text = if (isEn) "View all" else "Lihat semua"

        // Recent Activity Card (Max 3 items)
        binding.tvRecentTitle.text = if (isEn) "Recent Activity" else "Aktiviti Terkini"
        renderRecentActivity(isEn)
    }

    private fun renderRecentActivity(isEn: Boolean) {
        val history = prefs.getScanHistory()
        val sourceByTimestamp = history.associate { it.timestampMs to it.sourceApp }
        val recentItems = if (history.isNotEmpty()) {
            history.take(3).map { RecentCheckItem(it.riskLevel, it.category, it.timestampMs) }
        } else {
            prefs.getRecentChecks()
        }
        binding.llRecentList.removeAllViews()

        if (recentItems.isEmpty()) {
            val emptyTv = TextView(this).apply {
                id = R.id.tvRecentEmpty
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setBackgroundResource(R.drawable.bg_status_pill)
                gravity = Gravity.CENTER
                val density = resources.displayMetrics.density
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                text = if (isEn) "No recent screen checks performed yet" else "Belum ada semakan skrin dilakukan"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.pk_text_muted))
                textSize = 15f
            }
            binding.llRecentList.addView(emptyTv)
        } else {
            val density = resources.displayMetrics.density
            recentItems.take(3).forEach { item ->
                val rowView = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = (8 * density).toInt()
                    }
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(R.drawable.bg_status_pill)
                    setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                }

                val iconView = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams((20 * density).toInt(), (20 * density).toInt()).apply {
                        marginEnd = (10 * density).toInt()
                    }
                    val iconRes = when (item.riskLevel) {
                        "RED" -> R.drawable.ic_shield_alert
                        "GREEN" -> R.drawable.ic_check_circle
                        else -> R.drawable.ic_warning
                    }
                    val iconTint = when (item.riskLevel) {
                        "RED" -> R.color.pk_red_bg
                        "GREEN" -> R.color.pk_emerald_primary
                        else -> R.color.pk_amber_bg
                    }
                    setImageResource(iconRes)
                    setColorFilter(ContextCompat.getColor(this@MainActivity, iconTint))
                }

                val infoLayout = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    orientation = LinearLayout.VERTICAL
                }

                val titleTv = TextView(this).apply {
                    text = item.category.ifBlank {
                        when (item.riskLevel) {
                            "RED" -> if (isEn) "Scam Threat Flagged" else "Ancaman Penipuan Dikesan"
                            "GREEN" -> if (isEn) "No Scam Detected" else "Tiada Penipuan Dikesan"
                            else -> if (isEn) "Suspicious Cues" else "Petunjuk Mencurigakan"
                        }
                    }
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.pk_text_primary))
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                }

                val timeTv = TextView(this).apply {
                    val source = sourceByTimestamp[item.timestampMs].orEmpty()
                    text = listOf(source, formatRelativeTime(item.timestampMs, isEn))
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.pk_text_muted))
                    textSize = 12f
                }

                infoLayout.addView(titleTv)
                infoLayout.addView(timeTv)

                val badgeTv = TextView(this).apply {
                    val label = when (item.riskLevel) {
                        "RED" -> if (isEn) "HIGH RISK" else "RISIKO TINGGI"
                        "GREEN" -> if (isEn) "SAFE" else "SELAMAT"
                        else -> if (isEn) "CAUTION" else "BERHATI-HATI"
                    }
                    text = label
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    val colorRes = when (item.riskLevel) {
                        "RED" -> R.color.pk_red_bg
                        "GREEN" -> R.color.pk_emerald_primary
                        else -> R.color.pk_amber_bg
                    }
                    setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
                }

                rowView.addView(iconView)
                rowView.addView(infoLayout)
                rowView.addView(badgeTv)

                binding.llRecentList.addView(rowView)
            }
        }
    }

    private fun formatRelativeTime(tsMs: Long, isEn: Boolean): String {
        if (tsMs <= 0L) return if (isEn) "Just now" else "Baru sahaja"
        val diffSec = (System.currentTimeMillis() - tsMs) / 1000L
        return when {
            diffSec < 60 -> if (isEn) "Just now" else "Baru sahaja"
            diffSec < 3600 -> if (isEn) "${diffSec / 60}m ago" else "${diffSec / 60}m lalu"
            diffSec < 86400 -> if (isEn) "${diffSec / 3600}h ago" else "${diffSec / 3600}j lalu"
            else -> if (isEn) "${diffSec / 86400}d ago" else "${diffSec / 86400}h lalu"
        }
    }
}
