package com.ketupatlabs.perisaikasih

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ketupatlabs.perisaikasih.databinding.ActivitySettingsBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PrefsManager
    private var suppressPhoneWatcher = false
    private var suppressSwitchSync = false

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        val picked = UiUtils.extractPickedContact(this, uri) ?: return@registerForActivityResult

        prefs.familyContactName = picked.first
        prefs.familyPhone = picked.second
        suppressPhoneWatcher = true
        binding.etAppFamilyPhone.setText(picked.second)
        suppressPhoneWatcher = false
        updateContactSummary()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiUtils.applyEdgeToEdgePadding(binding.headerSettings, binding.scrollSettings)
        prefs = PrefsManager(this)

        // Hydrate inputs
        binding.etBackendUrl.setText(prefs.backendUrl)
        suppressPhoneWatcher = true
        binding.etAppFamilyPhone.setText(prefs.familyPhone)
        suppressPhoneWatcher = false
        syncAudioSwitches(prefs.audioCaptureEnabled)

        if (prefs.language == PrefsManager.LANG_EN) {
            binding.toggleAppLang.check(R.id.btnAppLangEn)
        } else {
            binding.toggleAppLang.check(R.id.btnAppLangMs)
        }

        val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, TAB_APP)
        if (initialTab == TAB_DEMO) {
            binding.toggleSettingsTab.check(R.id.btnTabDemoSettings)
            showTab(TAB_DEMO)
        } else {
            binding.toggleSettingsTab.check(R.id.btnTabAppSettings)
            showTab(TAB_APP)
        }

        binding.btnSettingsBack.setOnClickListener {
            saveUrlAndPhone()
            finish()
        }

        binding.toggleSettingsTab.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            if (checkedId == R.id.btnTabDemoSettings) {
                showTab(TAB_DEMO)
            } else {
                showTab(TAB_APP)
            }
        }

        binding.toggleAppLang.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.language = if (checkedId == R.id.btnAppLangEn) {
                PrefsManager.LANG_EN
            } else {
                PrefsManager.LANG_MS
            }
            applyLanguage()
        }

        binding.etAppFamilyPhone.doAfterTextChanged { editable ->
            if (suppressPhoneWatcher) return@doAfterTextChanged
            val typed = editable?.toString().orEmpty().trim()
            if (typed != prefs.familyPhone) {
                prefs.familyPhone = typed
                prefs.familyContactName = ""
                updateContactSummary()
            }
        }

        binding.etBackendUrl.doAfterTextChanged { editable ->
            prefs.backendUrl = editable?.toString().orEmpty()
        }

        binding.btnAppPickContact.setOnClickListener {
            val intent = Intent(
                Intent.ACTION_PICK,
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            )
            try {
                contactPickerLauncher.launch(intent)
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    if (prefs.language == PrefsManager.LANG_EN) {
                        "Unable to open Contacts app. You can type the number below."
                    } else {
                        "Tidak dapat membuka Kenalan. Anda boleh taip nombor di bawah."
                    },
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        binding.btnAppClearContact.setOnClickListener {
            prefs.clearFamilyContact()
            suppressPhoneWatcher = true
            binding.etAppFamilyPhone.setText("")
            suppressPhoneWatcher = false
            updateContactSummary()
        }

        binding.switchAppAudioCapture.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchSync) return@setOnCheckedChangeListener
            prefs.audioCaptureEnabled = isChecked
            syncAudioSwitches(isChecked)
        }

        binding.switchDemoAudioCapture.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchSync) return@setOnCheckedChangeListener
            prefs.audioCaptureEnabled = isChecked
            syncAudioSwitches(isChecked)
        }

        binding.btnPingServer.setOnClickListener {
            saveUrlAndPhone()
            pingServer()
        }

        binding.btnResetSession.setOnClickListener {
            saveUrlAndPhone()
            resetServerSession()
        }

        binding.btnTestDemo.setOnClickListener {
            saveUrlAndPhone()
            val demoJson = ScamAnalysisResult.demoRedPayload(prefs.language)
            val intent = Intent(this, ResultActivity::class.java).apply {
                putExtra(ResultActivity.EXTRA_RESULT_JSON, demoJson)
                putExtra(ResultActivity.EXTRA_REDACTED_COUNT, 2)
                putExtra(ResultActivity.EXTRA_AUDIO_INCLUDED, prefs.audioCaptureEnabled)
            }
            startActivity(intent)
        }

        binding.btnResetFullDemo.setOnClickListener {
            confirmFullDemoReset()
        }

        applyLanguage()
    }

    override fun onPause() {
        super.onPause()
        saveUrlAndPhone()
    }

    private fun showTab(tab: Int) {
        val isDemo = tab == TAB_DEMO
        binding.llTabAppSettings.visibility = if (isDemo) View.GONE else View.VISIBLE
        binding.llTabDemoSettings.visibility = if (isDemo) View.VISIBLE else View.GONE
    }

    private fun syncAudioSwitches(enabled: Boolean) {
        suppressSwitchSync = true
        binding.switchAppAudioCapture.isChecked = enabled
        binding.switchDemoAudioCapture.isChecked = enabled
        suppressSwitchSync = false
    }

    private fun saveUrlAndPhone() {
        prefs.backendUrl = binding.etBackendUrl.text?.toString().orEmpty()
        val typedPhone = binding.etAppFamilyPhone.text?.toString().orEmpty().trim()
        if (typedPhone != prefs.familyPhone) {
            prefs.familyPhone = typedPhone
        }
    }

    private fun pingServer() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.tvServerStatus.visibility = View.VISIBLE
        binding.tvServerStatus.text = if (isEn) "Checking server..." else "Menyemak pelayan..."
        lifecycleScope.launch {
            val result = ApiClient.checkHealth(prefs.backendUrl)
            result.onSuccess { health ->
                binding.tvServerStatus.setTextColor(
                    ContextCompat.getColor(this@SettingsActivity, R.color.pk_emerald_primary)
                )
                binding.tvServerStatus.text = if (health.aiEnabled) {
                    if (isEn) {
                        "Online · Gemini AI Ready (Active Sessions: ${health.activeSessions})"
                    } else {
                        "Dalam Talian · AI Gemini Sedia (Sesi Aktif: ${health.activeSessions})"
                    }
                } else {
                    if (isEn) {
                        "Online · Mock Mode (missing GEMINI_API_KEY)"
                    } else {
                        "Dalam Talian · Mod Mock (tiada GEMINI_API_KEY)"
                    }
                }
            }.onFailure { err ->
                binding.tvServerStatus.setTextColor(
                    ContextCompat.getColor(this@SettingsActivity, R.color.pk_red_bg)
                )
                binding.tvServerStatus.text = if (isEn) {
                    "Unreachable: ${err.localizedMessage}"
                } else {
                    "Gagal dihubungi: ${err.localizedMessage}"
                }
            }
        }
    }

    private fun resetServerSession() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.tvServerStatus.visibility = View.VISIBLE
        binding.tvServerStatus.text = if (isEn) "Resetting session..." else "Menetapkan semula sesi..."
        lifecycleScope.launch {
            val result = ApiClient.resetSession(prefs.backendUrl)
            result.onSuccess {
                binding.tvServerStatus.setTextColor(
                    ContextCompat.getColor(this@SettingsActivity, R.color.pk_emerald_primary)
                )
                binding.tvServerStatus.text = if (isEn) {
                    "Cross-app demo session cleared."
                } else {
                    "Sejarah sesi demo telah dikosongkan."
                }
            }.onFailure { err ->
                binding.tvServerStatus.setTextColor(
                    ContextCompat.getColor(this@SettingsActivity, R.color.pk_red_bg)
                )
                binding.tvServerStatus.text = if (isEn) {
                    "Reset failed: ${err.localizedMessage}"
                } else {
                    "Gagal tetapkan semula: ${err.localizedMessage}"
                }
            }
        }
    }

    private fun confirmFullDemoReset() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        MaterialAlertDialogBuilder(this)
            .setTitle(
                if (isEn) "Reset Full Demo & Restart Onboarding?" else "Set Semula Demo Penuh?"
            )
            .setMessage(
                if (isEn) {
                    "This will stop the active shield, clear all analytics, family contact, and settings, and restart from Page 1 of the intro carousel."
                } else {
                    "Ini akan menghentikan perisai aktif, memadam semua analitik, kenalan keluarga, dan tetapan, serta memulakan semula dari Halaman 1 pengenalan."
                }
            )
            .setNegativeButton(if (isEn) "Cancel" else "Batal", null)
            .setPositiveButton(if (isEn) "Reset Everything" else "Set Semula Semua") { _, _ ->
                executeFullDemoReset()
            }
            .show()
    }

    private fun executeFullDemoReset() {
        val currentUrl = prefs.backendUrl
        if (OverlayService.isServiceRunning) {
            OverlayService.stopShield(this)
        }
        OverlayService.clearCachedCaptures(cacheDir)

        lifecycleScope.launch {
            if (currentUrl.isNotBlank()) {
                withTimeoutOrNull(900L) {
                    ApiClient.resetSession(currentUrl)
                }
            }
            prefs.resetAll()
            val intent = Intent(this@SettingsActivity, IntroActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
        }
    }

    private fun updateContactSummary() {
        val (text, color, hasContact) = UiUtils.formatFamilyContactSummary(this, prefs)
        binding.tvAppSelectedContact.text = text
        binding.tvAppSelectedContact.setTextColor(color)
        binding.btnAppClearContact.visibility = if (hasContact) View.VISIBLE else View.GONE
    }

    private fun applyLanguage() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.btnSettingsBack.text = if (isEn) "Back" else "Kembali"
        binding.tvSettingsTitle.text = if (isEn) "Settings" else "Tetapan"
        binding.btnTabAppSettings.text = if (isEn) "App" else "Aplikasi"
        binding.btnTabDemoSettings.text = if (isEn) "Server & Demo" else "Pelayan & Demo"

        binding.tvAppFamilyLabel.text = if (isEn) {
            "Trusted Family WhatsApp Contact (Optional)"
        } else {
            "Kenalan WhatsApp Keluarga (Pilihan)"
        }
        binding.btnAppPickContact.text = if (isEn) "Select Contact" else "Pilih Kenalan"
        binding.btnAppClearContact.text = if (isEn) "Clear" else "Padam"
        binding.etAppFamilyPhone.hint = if (isEn) {
            "Or type number (e.g. 60123456789)"
        } else {
            "Atau taip nombor (cth: 60123456789)"
        }

        val audioSwitchLabel = if (isEn) {
            "Capture 3s Audio for Deepfake Check"
        } else {
            "Rakam Audio 3s untuk Semakan Deepfake"
        }
        binding.switchAppAudioCapture.text = audioSwitchLabel
        binding.switchDemoAudioCapture.text = audioSwitchLabel
        binding.tvAppAudioHint.text = if (isEn) {
            "When turned off, PerisaiKasih checks screen visuals only."
        } else {
            "Jika dimatikan, PerisaiKasih hanya menyemak paparan skrin sahaja."
        }

        binding.tvBackendUrlLabel.text = if (isEn) {
            "Backend Tunnel URL"
        } else {
            "URL Pelayan (Backend Tunnel URL)"
        }
        binding.btnPingServer.text = if (isEn) "Test Server" else "Semak Pelayan"
        binding.btnResetSession.text = if (isEn) "Reset Session" else "Set Semula Sesi"
        binding.btnTestDemo.text = if (isEn) {
            "Preview Offline Red Alert"
        } else {
            "Uji Amaran Demo (Pratonton Luar Talian)"
        }
        binding.btnResetFullDemo.text = if (isEn) {
            "Reset Full Demo & Restart Onboarding"
        } else {
            "Set Semula Demo & Mula Semula"
        }
        binding.tvResetFullDemoHint.text = if (isEn) {
            "Stops the shield, clears saved analytics & settings, and restarts from Page 1 of the intro carousel."
        } else {
            "Menghentikan perisai, memadam analitik & tetapan tersimpan, dan membuka semula halaman pengenalan."
        }
        updateContactSummary()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val TAB_APP = 0
        const val TAB_DEMO = 1
    }
}
