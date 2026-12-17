package com.ketupatlabs.perisaikasih

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var backendUrl: String
        get() = prefs.getString(KEY_BACKEND_URL, defaultBackendUrl())
            ?.trim()
            ?.trimEnd('/')
            .orEmpty()
        set(value) {
            val cleaned = value.trim().trimEnd('/')
            prefs.edit().putString(KEY_BACKEND_URL, cleaned).apply()
        }

    var familyPhone: String
        get() = prefs.getString(KEY_FAMILY_PHONE, DEFAULT_FAMILY_PHONE)?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_FAMILY_PHONE, value.trim()).apply()
        }

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, LANG_MS) ?: LANG_MS
        set(value) {
            val normalized = if (value == LANG_EN) LANG_EN else LANG_MS
            prefs.edit().putString(KEY_LANGUAGE, normalized).apply()
        }

    companion object {
        private const val PREFS_NAME = "perisai_kasih_prefs"
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_FAMILY_PHONE = "family_phone"
        private const val KEY_LANGUAGE = "language"

        const val LANG_MS = "ms"
        const val LANG_EN = "en"
        const val EMULATOR_BACKEND_URL = "http://10.0.2.2:8000"
        const val DEVICE_BACKEND_URL = "https://carried-aside-johnny-labs.trycloudflare.com"
        const val DEFAULT_FAMILY_PHONE = "60123456789"

        fun isEmulator(): Boolean {
            return Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                Build.MODEL.contains("Emulator", ignoreCase = true) ||
                Build.MODEL.contains("Android SDK built for", ignoreCase = true)
        }

        fun defaultBackendUrl(): String {
            return if (isEmulator()) EMULATOR_BACKEND_URL else DEVICE_BACKEND_URL
        }
    }
}
