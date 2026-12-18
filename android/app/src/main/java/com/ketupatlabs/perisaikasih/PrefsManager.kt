package com.ketupatlabs.perisaikasih

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

data class RecentCheckItem(
    val riskLevel: String,
    val category: String,
    val timestampMs: Long
)

/** One saved scan (text or screen) shown in Scan History. [snippet] is already PII-masked. */
data class ScanRecord(
    val riskLevel: String,
    val category: String,
    val sourceApp: String,
    val snippet: String,
    val redFlags: List<String>,
    val timestampMs: Long
) {
    val isThreat: Boolean get() = riskLevel == "RED" || riskLevel == "AMBER"
}

class PrefsManager internal constructor(
    private val prefs: SharedPreferences,
    private val emulatorOverride: Boolean? = null
) {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        null
    )

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()
        }

    var backendUrl: String
        get() {
            val saved = prefs.getString(KEY_BACKEND_URL, null)?.trim()?.trimEnd('/')
            if (saved.isNullOrEmpty() || (resolveIsEmulator() && saved == DEVICE_BACKEND_URL)) {
                return defaultBackendUrl(resolveIsEmulator())
            }
            return saved
        }
        set(value) {
            val cleaned = value.trim().trimEnd('/')
            prefs.edit().putString(KEY_BACKEND_URL, cleaned).apply()
        }

    /**
     * Digits-only WhatsApp number for the trusted family contact.
     * Blank means unset (opening WhatsApp's contact picker when alerting family).
     */
    var familyPhone: String
        get() = prefs.getString(KEY_FAMILY_PHONE, "")?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_FAMILY_PHONE, value.trim()).apply()
        }

    var familyContactName: String
        get() = prefs.getString(KEY_FAMILY_CONTACT_NAME, "")?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_FAMILY_CONTACT_NAME, value.trim()).apply()
        }

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, LANG_MS) ?: LANG_MS
        set(value) {
            val normalized = if (value == LANG_EN) LANG_EN else LANG_MS
            prefs.edit().putString(KEY_LANGUAGE, normalized).apply()
        }

    var audioCaptureEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUDIO_CAPTURE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUDIO_CAPTURE_ENABLED, value).apply()
        }

    // Protection analytics counters
    var totalChecks: Int
        get() = prefs.getInt(KEY_TOTAL_CHECKS, 0)
        private set(value) {
            prefs.edit().putInt(KEY_TOTAL_CHECKS, value.coerceAtLeast(0)).apply()
        }

    var highRiskScamsBlocked: Int
        get() = prefs.getInt(KEY_HIGH_RISK_BLOCKED, 0)
        private set(value) {
            prefs.edit().putInt(KEY_HIGH_RISK_BLOCKED, value.coerceAtLeast(0)).apply()
        }

    var amberWarningsCount: Int
        get() = prefs.getInt(KEY_AMBER_WARNINGS, 0)
        private set(value) {
            prefs.edit().putInt(KEY_AMBER_WARNINGS, value.coerceAtLeast(0)).apply()
        }

    var greenSafeCount: Int
        get() = prefs.getInt(KEY_GREEN_SAFE, 0)
        private set(value) {
            prefs.edit().putInt(KEY_GREEN_SAFE, value.coerceAtLeast(0)).apply()
        }

    var totalPiiMasked: Int
        get() = prefs.getInt(KEY_TOTAL_PII_MASKED, 0)
        private set(value) {
            prefs.edit().putInt(KEY_TOTAL_PII_MASKED, value.coerceAtLeast(0)).apply()
        }

    var lastVerdictRisk: String
        get() = prefs.getString(KEY_LAST_VERDICT_RISK, "")?.trim().orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_LAST_VERDICT_RISK, value.trim()).apply()
        }

    var lastVerdictCategory: String
        get() = prefs.getString(KEY_LAST_VERDICT_CATEGORY, "")?.trim().orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_LAST_VERDICT_CATEGORY, value.trim()).apply()
        }

    var lastCheckTimestampMs: Long
        get() = prefs.getLong(KEY_LAST_CHECK_TS, 0L)
        private set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_TS, value).apply()
        }

    val possibleScamsFlagged: Int
        get() = highRiskScamsBlocked + amberWarningsCount

    fun getRecentChecks(): List<RecentCheckItem> {
        val raw = prefs.getString(KEY_RECENT_CHECKS, "")?.trim().orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size >= 3) {
                val ts = parts[2].toLongOrNull() ?: 0L
                RecentCheckItem(parts[0], parts[1], ts)
            } else null
        }
    }

    fun recordAnalysisOutcome(
        riskLevel: String,
        scamCategory: String,
        piiRedactedCount: Int,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val normalizedRisk = riskLevel.trim().uppercase()
        val safeCategory = scamCategory.replace("|", " ").replace(";", " ").trim()

        val currentRecent = getRecentChecks().toMutableList()
        currentRecent.add(0, RecentCheckItem(normalizedRisk, safeCategory, timestampMs))
        val trimmed = currentRecent.take(3)
        val serializedRecent = trimmed.joinToString(";") { "${it.riskLevel}|${it.category}|${it.timestampMs}" }

        val editor = prefs.edit()
            .putInt(KEY_TOTAL_CHECKS, totalChecks + 1)
            .putInt(KEY_TOTAL_PII_MASKED, totalPiiMasked + piiRedactedCount.coerceAtLeast(0))
            .putString(KEY_LAST_VERDICT_RISK, normalizedRisk)
            .putString(KEY_LAST_VERDICT_CATEGORY, safeCategory)
            .putLong(KEY_LAST_CHECK_TS, timestampMs)
            .putString(KEY_RECENT_CHECKS, serializedRecent)

        when (normalizedRisk) {
            "RED" -> editor.putInt(KEY_HIGH_RISK_BLOCKED, highRiskScamsBlocked + 1)
            "AMBER" -> editor.putInt(KEY_AMBER_WARNINGS, amberWarningsCount + 1)
            "GREEN" -> editor.putInt(KEY_GREEN_SAFE, greenSafeCount + 1)
        }
        editor.apply()
    }

    fun getScanHistory(): List<ScanRecord> {
        val raw = prefs.getString(KEY_SCAN_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val flagsArr = o.optJSONArray("flags")
                ScanRecord(
                    riskLevel = o.optString("risk"),
                    category = o.optString("category"),
                    sourceApp = o.optString("source"),
                    snippet = o.optString("snippet"),
                    redFlags = (0 until (flagsArr?.length() ?: 0)).map { flagsArr!!.optString(it) },
                    timestampMs = o.optLong("ts")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Updates the dashboard counters and appends the scan to the persistent history (newest first). */
    fun recordScan(
        riskLevel: String,
        scamCategory: String,
        sourceApp: String,
        maskedSnippet: String,
        redFlags: List<String>,
        piiRedactedCount: Int,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        recordAnalysisOutcome(riskLevel, scamCategory, piiRedactedCount, timestampMs)

        val entry = JSONObject()
            .put("risk", riskLevel.trim().uppercase())
            .put("category", scamCategory.trim())
            .put("source", sourceApp.trim())
            .put("snippet", maskedSnippet.trim().take(MAX_SNIPPET_CHARS))
            .put("flags", JSONArray(redFlags.take(5)))
            .put("ts", timestampMs)

        val existing = prefs.getString(KEY_SCAN_HISTORY, null)
            ?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
        val updated = JSONArray().put(entry)
        for (i in 0 until minOf(existing.length(), MAX_HISTORY - 1)) {
            updated.put(existing.get(i))
        }
        prefs.edit().putString(KEY_SCAN_HISTORY, updated.toString()).apply()
    }

    fun clearFamilyContact() {
        prefs.edit()
            .remove(KEY_FAMILY_PHONE)
            .remove(KEY_FAMILY_CONTACT_NAME)
            .apply()
    }

    fun configuredFamilyDigits(): String {
        return familyPhone.filter { it.isDigit() }
    }

    fun resetAll() {
        prefs.edit().clear().commit()
    }

    private fun resolveIsEmulator(): Boolean = emulatorOverride ?: isEmulator()

    companion object {
        private const val PREFS_NAME = "perisai_kasih_prefs"
        private const val KEY_ONBOARDING_COMPLETED = "has_completed_onboarding"
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_FAMILY_PHONE = "family_phone"
        private const val KEY_FAMILY_CONTACT_NAME = "family_contact_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_AUDIO_CAPTURE_ENABLED = "audio_capture_enabled"

        private const val KEY_TOTAL_CHECKS = "analytics_total_checks"
        private const val KEY_HIGH_RISK_BLOCKED = "analytics_high_risk_blocked"
        private const val KEY_AMBER_WARNINGS = "analytics_amber_warnings"
        private const val KEY_GREEN_SAFE = "analytics_green_safe"
        private const val KEY_TOTAL_PII_MASKED = "analytics_total_pii_masked"
        private const val KEY_LAST_VERDICT_RISK = "analytics_last_verdict_risk"
        private const val KEY_LAST_VERDICT_CATEGORY = "analytics_last_verdict_category"
        private const val KEY_LAST_CHECK_TS = "analytics_last_check_ts"
        private const val KEY_RECENT_CHECKS = "analytics_recent_checks"
        private const val KEY_SCAN_HISTORY = "scan_history_json"
        private const val MAX_HISTORY = 200
        private const val MAX_SNIPPET_CHARS = 600

        const val LANG_MS = "ms"
        const val LANG_EN = "en"
        const val EMULATOR_BACKEND_URL = "http://10.0.2.2:8000"
        const val DEVICE_BACKEND_URL = "https://carried-aside-johnny-labs.trycloudflare.com"

        fun normalizePhoneForWhatsApp(raw: String): String {
            val digits = raw.filter { it.isDigit() }
            if (digits.isEmpty()) return ""
            return if (digits.startsWith("0") && digits.length >= 9) {
                "6$digits"
            } else {
                digits
            }
        }

        fun isEmulator(): Boolean {
            return Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                Build.FINGERPRINT.contains("emu", ignoreCase = true) ||
                Build.MODEL.contains("Emulator", ignoreCase = true) ||
                Build.MODEL.contains("Android SDK built for", ignoreCase = true) ||
                Build.MODEL.contains("sdk_gphone", ignoreCase = true) ||
                Build.PRODUCT.contains("sdk_gphone", ignoreCase = true) ||
                Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
                Build.HARDWARE.contains("goldfish", ignoreCase = true)
        }

        fun defaultBackendUrl(emulator: Boolean = isEmulator()): String {
            return if (emulator) EMULATOR_BACKEND_URL else DEVICE_BACKEND_URL
        }
    }
}
