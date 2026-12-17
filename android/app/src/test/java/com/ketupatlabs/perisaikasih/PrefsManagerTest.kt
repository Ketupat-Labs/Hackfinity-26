package com.ketupatlabs.perisaikasih

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsManagerTest {

    @Test
    fun onboardingDefaultsFalseAndPersists() {
        val prefs = PrefsManager(InMemorySharedPreferences(), emulatorOverride = true)
        assertFalse(prefs.hasCompletedOnboarding)
        assertEquals(PrefsManager.EMULATOR_BACKEND_URL, prefs.backendUrl)

        prefs.hasCompletedOnboarding = true
        assertTrue(prefs.hasCompletedOnboarding)
    }

    @Test
    fun analyticsTrackScamsChecksAndPiiMasked() {
        val prefs = PrefsManager(InMemorySharedPreferences(), emulatorOverride = true)
        assertEquals(0, prefs.totalChecks)
        assertEquals(0, prefs.possibleScamsFlagged)
        assertEquals(0, prefs.totalPiiMasked)

        prefs.recordAnalysisOutcome("RED", "Love Scam", piiRedactedCount = 3, timestampMs = 1000L)
        prefs.recordAnalysisOutcome("AMBER", "Suspicious Link", piiRedactedCount = 1, timestampMs = 2000L)
        prefs.recordAnalysisOutcome("GREEN", "Safe Conversation", piiRedactedCount = 0, timestampMs = 3000L)

        assertEquals(3, prefs.totalChecks)
        assertEquals(1, prefs.highRiskScamsBlocked)
        assertEquals(1, prefs.amberWarningsCount)
        assertEquals(1, prefs.greenSafeCount)
        assertEquals(2, prefs.possibleScamsFlagged)
        assertEquals(4, prefs.totalPiiMasked)
        assertEquals("GREEN", prefs.lastVerdictRisk)
        assertEquals("Safe Conversation", prefs.lastVerdictCategory)
        assertEquals(3000L, prefs.lastCheckTimestampMs)
    }

    @Test
    fun resetAllClearsOnboardingAnalyticsAndCustomSettings() {
        val prefs = PrefsManager(InMemorySharedPreferences(), emulatorOverride = true)
        prefs.hasCompletedOnboarding = true
        prefs.language = PrefsManager.LANG_EN
        prefs.familyContactName = "Aina"
        prefs.familyPhone = "60198887766"
        prefs.audioCaptureEnabled = false
        prefs.backendUrl = "https://custom-tunnel.example.com"
        prefs.recordAnalysisOutcome("RED", "Love Scam", piiRedactedCount = 2, timestampMs = 5000L)

        prefs.resetAll()

        assertFalse(prefs.hasCompletedOnboarding)
        assertEquals(PrefsManager.LANG_MS, prefs.language)
        assertEquals("", prefs.familyContactName)
        assertEquals("", prefs.familyPhone)
        assertTrue(prefs.audioCaptureEnabled)
        assertEquals(PrefsManager.EMULATOR_BACKEND_URL, prefs.backendUrl)
        assertEquals(0, prefs.totalChecks)
        assertEquals(0, prefs.possibleScamsFlagged)
        assertEquals(0, prefs.totalPiiMasked)
        assertEquals("", prefs.lastVerdictRisk)
    }

    @Test
    fun normalizePhoneForWhatsAppFormatsLocalMalaysianNumbers() {
        assertEquals("60123456789", PrefsManager.normalizePhoneForWhatsApp("012-345 6789"))
        assertEquals("60198887766", PrefsManager.normalizePhoneForWhatsApp("+60 19-888 7766"))
        assertEquals("", PrefsManager.normalizePhoneForWhatsApp("   "))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int) = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long) = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float) = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean) = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?) = apply {
                if (key != null) pending[key] = REMOVED
            }

            override fun clear() = apply {
                clearAll = true
                pending.clear()
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) {
                    data.clear()
                }
                for ((k, v) in pending) {
                    if (v === REMOVED || v == null) {
                        data.remove(k)
                    } else {
                        data[k] = v
                    }
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private companion object {
            val REMOVED = Any()
        }
    }
}
