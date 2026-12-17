package com.ketupatlabs.perisaikasih

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.ketupatlabs.perisaikasih.databinding.ActivityEssentialSetupBinding

class EssentialSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEssentialSetupBinding
    private lateinit var prefs: PrefsManager
    private var suppressPhoneWatcher = false

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        val picked = UiUtils.extractPickedContact(this, uri) ?: return@registerForActivityResult

        prefs.familyContactName = picked.first
        prefs.familyPhone = picked.second
        suppressPhoneWatcher = true
        binding.etSetupFamilyPhone.setText(picked.second)
        suppressPhoneWatcher = false
        updateContactSummary()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEssentialSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiUtils.applyEdgeToEdgePadding(binding.headerEssentialSetup, binding.scrollEssentialSetup)
        prefs = PrefsManager(this)

        suppressPhoneWatcher = true
        binding.etSetupFamilyPhone.setText(prefs.familyPhone)
        suppressPhoneWatcher = false

        if (prefs.language == PrefsManager.LANG_EN) {
            binding.toggleSetupLang.check(R.id.btnSetupLangEn)
        } else {
            binding.toggleSetupLang.check(R.id.btnSetupLangMs)
        }

        binding.etSetupFamilyPhone.doAfterTextChanged { editable ->
            if (suppressPhoneWatcher) return@doAfterTextChanged
            val typed = editable?.toString().orEmpty().trim()
            if (typed != prefs.familyPhone) {
                prefs.familyPhone = typed
                prefs.familyContactName = ""
                updateContactSummary()
            }
        }

        binding.toggleSetupLang.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.language = if (checkedId == R.id.btnSetupLangEn) {
                PrefsManager.LANG_EN
            } else {
                PrefsManager.LANG_MS
            }
            applyLanguage()
        }

        binding.btnSetupPickContact.setOnClickListener {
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

        binding.btnSetupClearContact.setOnClickListener {
            prefs.clearFamilyContact()
            suppressPhoneWatcher = true
            binding.etSetupFamilyPhone.setText("")
            suppressPhoneWatcher = false
            updateContactSummary()
        }

        binding.btnSetupBack.setOnClickListener {
            finish()
        }

        binding.btnFinishSetup.setOnClickListener {
            val typed = binding.etSetupFamilyPhone.text?.toString().orEmpty().trim()
            if (typed.isNotEmpty()) {
                val normalized = PrefsManager.normalizePhoneForWhatsApp(typed)
                prefs.familyPhone = normalized.ifEmpty { typed }
            }
            completeOnboardingAndOpenDashboard()
        }

        binding.btnSkipSetup.setOnClickListener {
            completeOnboardingAndOpenDashboard()
        }

        applyLanguage()
    }

    private fun applyLanguage() {
        val isEn = prefs.language == PrefsManager.LANG_EN
        binding.tvSetupStepBadge.text = if (isEn) "Step 3 of 3" else "Langkah 3 / 3"
        binding.tvSetupTitle.text = if (isEn) "Essential Setup" else "Tetapan Asas"
        binding.tvSetupSubtitle.text = if (isEn) {
            "Choose a trusted family contact and your preferred voice language."
        } else {
            "Tetapkan ahli keluarga dipercayai dan bahasa pilihan anda."
        }
        binding.tvSetupContactTitle.text = if (isEn) {
            "Trusted Family WhatsApp Contact (Optional)"
        } else {
            "Kenalan WhatsApp Keluarga (Pilihan)"
        }
        binding.tvSetupContactHelper.text = if (isEn) {
            "If set, scam alerts pre-target this family member. Leave blank to open your WhatsApp contact list at alert time."
        } else {
            "Jika ditetapkan, amaran akan terus ditujukan kepada kenalan ini. Jika kosong, senarai kenalan WhatsApp akan dibuka."
        }
        binding.btnSetupPickContact.text = if (isEn) "Select Contact" else "Pilih Kenalan"
        binding.btnSetupClearContact.text = if (isEn) "Clear" else "Padam"
        binding.etSetupFamilyPhone.hint = if (isEn) {
            "Or type number (e.g. 60123456789)"
        } else {
            "Atau taip nombor (cth: 60123456789)"
        }
        binding.tvSetupLangTitle.text = if (isEn) {
            "Preferred Language (Voice & Display)"
        } else {
            "Bahasa Pilihan (Suara & Paparan)"
        }
        binding.btnFinishSetup.text = if (isEn) {
            "Save & Open Dashboard"
        } else {
            "Simpan & Masuk ke Papan Pemuka"
        }
        binding.btnSetupBack.text = if (isEn) "Back" else "Kembali"
        binding.btnSkipSetup.text = if (isEn) "Skip for Now" else "Langkau Buat Masa Ini"
        updateContactSummary()
    }

    private fun updateContactSummary() {
        val (text, color, hasContact) = UiUtils.formatFamilyContactSummary(this, prefs)
        binding.tvSetupSelectedContact.text = text
        binding.tvSetupSelectedContact.setTextColor(color)
        binding.btnSetupClearContact.visibility = if (hasContact) View.VISIBLE else View.GONE
    }

    private fun completeOnboardingAndOpenDashboard() {
        prefs.hasCompletedOnboarding = true
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
    }
}
