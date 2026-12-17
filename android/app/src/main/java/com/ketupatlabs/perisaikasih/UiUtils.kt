package com.ketupatlabs.perisaikasih

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

object UiUtils {

    fun applyEdgeToEdgePadding(topView: View, bottomView: View, rootView: View = bottomView) {
        val baseTop = topView.paddingTop
        val baseBottom = bottomView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topView.setPadding(
                topView.paddingLeft,
                baseTop + bars.top,
                topView.paddingRight,
                topView.paddingBottom
            )
            bottomView.setPadding(
                bottomView.paddingLeft,
                bottomView.paddingTop,
                bottomView.paddingRight,
                baseBottom + bars.bottom
            )
            insets
        }
    }

    fun extractPickedContact(context: Context, contactUri: Uri): Pair<String, String>? {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(contactUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0).orEmpty().trim()
                val rawNumber = cursor.getString(1).orEmpty().trim()
                val normalized = PrefsManager.normalizePhoneForWhatsApp(rawNumber)
                if (normalized.isNotEmpty()) {
                    return name to normalized
                }
            }
        }
        return null
    }

    fun formatFamilyContactSummary(
        context: Context,
        prefs: PrefsManager
    ): Triple<String, Int, Boolean> {
        val isEn = prefs.language == PrefsManager.LANG_EN
        val digits = prefs.configuredFamilyDigits()
        val name = prefs.familyContactName

        return if (digits.isEmpty()) {
            Triple(
                if (isEn) {
                    "Unset — WhatsApp contact list will open when alerting"
                } else {
                    "Belum dipilih — senarai kenalan WhatsApp akan dibuka"
                },
                ContextCompat.getColor(context, R.color.pk_text_secondary),
                false
            )
        } else {
            val label = if (name.isNotBlank()) "$name (+$digits)" else "+$digits"
            Triple(
                if (isEn) "✅ Always send to: $label" else "✅ Sentiasa hantar ke: $label",
                ContextCompat.getColor(context, R.color.pk_green_bg),
                true
            )
        }
    }
}
