package com.ketupatlabs.perisaikasih

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ketupatlabs.perisaikasih.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateOverlayStatus()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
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
            val msg = if (prefs.language == PrefsManager.LANG_EN) {
                "PerisaiKasih Shield is active! Look for the 🛡️ SEMAK button."
            } else {
                "PerisaiKasih aktif! Cari butang 🛡️ SEMAK di skrin."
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
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        binding.etBackendUrl.setText(prefs.backendUrl)
        binding.etFamilyPhone.setText(prefs.familyPhone)

        if (prefs.language == PrefsManager.LANG_EN) {
            binding.toggleLanguage.check(R.id.btnLangEn)
        } else {
            binding.toggleLanguage.check(R.id.btnLangMs)
        }
        applyLanguageStrings()

        binding.toggleLanguage.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.language = if (checkedId == R.id.btnLangEn) {
                PrefsManager.LANG_EN
            } else {
                PrefsManager.LANG_MS
            }
            applyLanguageStrings()
        }

        binding.btnGrantOverlay.setOnClickListener {
            saveInputs()
            openOverlaySettings()
        }

        binding.btnStartShield.setOnClickListener {
            saveInputs()
            if (prefs.backendUrl.isBlank()) {
                val msg = if (prefs.language == PrefsManager.LANG_EN) {
                    "Please enter the Backend Tunnel URL first."
                } else {
                    "Sila masukkan URL Pelayan (Backend Tunnel URL) dahulu."
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (!Settings.canDrawOverlays(this)) {
                val msg = if (prefs.language == PrefsManager.LANG_EN) {
                    "Please allow Display Over Other Apps first."
                } else {
                    "Sila benarkan Tindanan Skrin dahulu."
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                openOverlaySettings()
                return@setOnClickListener
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                requestScreenCapture()
            }
        }

        binding.btnTestDemo.setOnClickListener {
            saveInputs()
            val demoJson = ScamAnalysisResult.demoRedPayload(prefs.language)
            val intent = Intent(this, ResultActivity::class.java).apply {
                putExtra(ResultActivity.EXTRA_RESULT_JSON, demoJson)
            }
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        updateOverlayStatus()
    }

    private fun saveInputs() {
        prefs.backendUrl = binding.etBackendUrl.text?.toString().orEmpty()
        prefs.familyPhone = binding.etFamilyPhone.text?.toString().orEmpty()
        binding.etBackendUrl.setText(prefs.backendUrl)
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun requestScreenCapture() {
        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun updateOverlayStatus() {
        val granted = Settings.canDrawOverlays(this)
        if (prefs.language == PrefsManager.LANG_EN) {
            binding.tvOverlayStatus.text = if (granted) {
                "Overlay Permission: Granted ✅"
            } else {
                "Overlay Permission: Not Granted ⚠️"
            }
        } else {
            binding.tvOverlayStatus.text = if (granted) {
                "Kebenaran Tindanan Skrin: Dibenarkan ✅"
            } else {
                "Kebenaran Tindanan Skrin: Belum Dibenarkan ⚠️"
            }
        }
        binding.tvOverlayStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (granted) R.color.pk_green_bg else R.color.pk_amber_bg
            )
        )
    }

    private fun applyLanguageStrings() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.tvAppSubtitle.text = if (isEn) {
            "Senior Anti-Scam & Deepfake Shield"
        } else {
            "Pelindung Warga Emas Anti-Scam & Deepfake"
        }
        binding.tvBackendUrlLabel.text = if (isEn) {
            "Backend Tunnel URL"
        } else {
            "URL Pelayan (Backend Tunnel URL)"
        }
        binding.tvFamilyPhoneLabel.text = if (isEn) {
            "Trusted Family WhatsApp Number"
        } else {
            "Nombor WhatsApp Keluarga Dipercayai"
        }
        binding.btnGrantOverlay.text = if (isEn) {
            "1. Grant Overlay Permission"
        } else {
            "1. Benarkan Tindanan Skrin"
        }
        binding.btnStartShield.text = if (isEn) {
            "2. Start PerisaiKasih Shield"
        } else {
            "2. Aktifkan PerisaiKasih"
        }
        binding.btnTestDemo.text = if (isEn) {
            "Test Demo Alert (Offline Preview)"
        } else {
            "Uji Amaran Demo (Pratonton Luar Talian)"
        }
        updateOverlayStatus()
    }
}
