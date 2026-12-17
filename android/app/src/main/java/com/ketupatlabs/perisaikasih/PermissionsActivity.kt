package com.ketupatlabs.perisaikasih

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityPermissionsBinding

class PermissionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPermissionsBinding
    private lateinit var prefs: PrefsManager
    private var audioSkipped = false

    private val overlayLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionStates()
    }

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionStates()
    }

    private val audioLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            audioSkipped = false
            prefs.audioCaptureEnabled = true
        }
        refreshPermissionStates()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPermissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiUtils.applyEdgeToEdgePadding(binding.headerPermissions, binding.scrollPermissions)
        prefs = PrefsManager(this)
        audioSkipped = !prefs.audioCaptureEnabled

        binding.btnPermOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayLauncher.launch(intent)
        }

        binding.btnPermNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        binding.btnAllowAudio.setOnClickListener {
            audioSkipped = false
            prefs.audioCaptureEnabled = true
            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        binding.btnSkipAudio.setOnClickListener {
            audioSkipped = true
            prefs.audioCaptureEnabled = false
            refreshPermissionStates()
        }

        binding.btnPermBack.setOnClickListener {
            finish()
        }

        binding.btnPermContinue.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val msg = if (prefs.language == PrefsManager.LANG_EN) {
                    "Please allow Display Over Other Apps first to continue."
                } else {
                    "Sila benarkan Tindanan Skrin dahulu untuk meneruskan."
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            startActivity(Intent(this, EssentialSetupActivity::class.java))
        }

        applyLanguage()
        refreshPermissionStates()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
    }

    private fun applyLanguage() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.tvPermStepBadge.text = if (isEn) "Step 2 of 3" else "Langkah 2 / 3"
        binding.tvPermTitle.text = if (isEn) "Safety Permissions" else "Kebenaran Keselamatan"
        binding.tvPermSubtitle.text = if (isEn) {
            "See why each permission is needed before granting access."
        } else {
            "Ketahui sebab setiap kebenaran diperlukan sebelum memberi akses."
        }

        binding.tvOverlayCardTitle.text = if (isEn) {
            "1. Display Over Other Apps (Required)"
        } else {
            "1. Tindanan Skrin (Wajib)"
        }
        binding.tvOverlayWhy.text = if (isEn) {
            "Needed so the floating shield check button can stay visible over WhatsApp, Messenger, and Telegram."
        } else {
            "Diperlukan supaya butang terapung perisai boleh muncul di atas WhatsApp, Messenger, dan Telegram."
        }

        binding.tvNotifCardTitle.text = if (isEn) {
            "2. Notifications"
        } else {
            "2. Pemberitahuan"
        }
        binding.tvNotifWhy.text = if (isEn) {
            "Keeps the background protection service visible so Android does not pause the shield."
        } else {
            "Memastikan perkhidmatan perlindungan sentiasa aktif supaya sistem Android tidak menutup perisai."
        }

        binding.tvAudioCardTitle.text = if (isEn) {
            "3. Microphone (Optional)"
        } else {
            "3. Mikrofon (Pilihan)"
        }
        binding.tvAudioWhy.text = if (isEn) {
            "Enables a 3-second audio check to detect AI voice clones or deepfake video calls."
        } else {
            "Membolehkan semakan audio 3 saat untuk mengesan nota suara atau panggilan video palsu AI (deepfake)."
        }

        binding.btnAllowAudio.text = if (isEn) "Allow Mic" else "Benarkan"
        binding.btnSkipAudio.text = if (isEn) "Skip (Visual Only)" else "Langkau"
        binding.tvMediaProjectionNote.text = if (isEn) {
            "Security Note: For your privacy, Android asks for Screen Capture confirmation each time you activate the floating shield."
        } else {
            "Nota Keselamatan: Untuk privasi anda, Android akan meminta pengesahan Rakaman Skrin setiap kali anda menghidupkan butang perisai."
        }
        binding.btnPermBack.text = if (isEn) "Back" else "Kembali"
        binding.btnPermContinue.text = if (isEn) "Continue" else "Teruskan"
    }

    private fun refreshPermissionStates() {
        val isEn = prefs.language == PrefsManager.LANG_EN

        // 1. Overlay
        val overlayGranted = Settings.canDrawOverlays(this)
        binding.tvOverlayBadge.text = when {
            overlayGranted && isEn -> "Granted"
            overlayGranted -> "Dibenarkan"
            isEn -> "Needed"
            else -> "Diperlukan"
        }
        binding.tvOverlayBadge.setTextColor(
            ContextCompat.getColor(
                this,
                if (overlayGranted) R.color.pk_emerald_primary else R.color.pk_amber_bg
            )
        )
        binding.cardPermOverlay.strokeColor = ContextCompat.getColor(
            this,
            if (overlayGranted) R.color.pk_emerald_border else R.color.pk_amber_border
        )
        binding.btnPermOverlay.isEnabled = !overlayGranted
        binding.btnPermOverlay.text = when {
            overlayGranted && isEn -> "Overlay Granted"
            overlayGranted -> "Tindanan Dibenarkan"
            isEn -> "Allow Display Over Apps"
            else -> "Benarkan Tindanan Skrin"
        }

        // 2. Notifications
        val notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        binding.tvNotifBadge.text = when {
            notifGranted && isEn -> "Granted"
            notifGranted -> "Dibenarkan"
            isEn -> "Recommended"
            else -> "Disyorkan"
        }
        binding.tvNotifBadge.setTextColor(
            ContextCompat.getColor(
                this,
                if (notifGranted) R.color.pk_emerald_primary else R.color.pk_amber_bg
            )
        )
        binding.cardPermNotifications.strokeColor = ContextCompat.getColor(
            this,
            if (notifGranted) R.color.pk_emerald_border else R.color.pk_border
        )
        binding.btnPermNotif.visibility = if (notifGranted) View.GONE else View.VISIBLE
        binding.btnPermNotif.text = if (isEn) "Allow Notifications" else "Benarkan Pemberitahuan"

        // 3. Microphone (Optional)
        val audioGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        binding.tvAudioBadge.text = when {
            audioGranted && isEn -> "Granted"
            audioGranted -> "Dibenarkan"
            audioSkipped && isEn -> "Visual Only"
            audioSkipped -> "Imbasan Skrin Sahaja"
            isEn -> "Optional"
            else -> "Pilihan"
        }
        binding.tvAudioBadge.setTextColor(
            ContextCompat.getColor(
                this,
                if (audioGranted) R.color.pk_emerald_primary else R.color.pk_text_secondary
            )
        )
        binding.cardPermAudio.strokeColor = ContextCompat.getColor(
            this,
            if (audioGranted) R.color.pk_emerald_border else R.color.pk_border
        )
        binding.btnAllowAudio.isEnabled = !audioGranted
        if (audioGranted) {
            binding.btnAllowAudio.text = if (isEn) "Mic Allowed" else "Mikrofon Dibenarkan"
            binding.btnSkipAudio.visibility = View.GONE
        } else {
            binding.btnAllowAudio.text = if (isEn) "Allow Mic" else "Benarkan"
            binding.btnSkipAudio.visibility = View.VISIBLE
        }

        binding.btnPermContinue.alpha = if (overlayGranted) 1.0f else 0.65f
    }
}
