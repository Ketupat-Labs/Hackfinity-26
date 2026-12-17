package com.ketupatlabs.perisaikasih

import org.json.JSONObject

data class ScamAnalysisResult(
    val riskLevel: String,
    val confidenceScore: Double,
    val scamCategory: String,
    val redFlags: List<String>,
    val deepfakeDetected: Boolean,
    val deepfakeNotes: String,
    val crossAppEscalation: Boolean,
    val spokenWarning: String,
    val familyAlertMessage: String
) {
    companion object {
        fun fromJson(jsonString: String): ScamAnalysisResult {
            val obj = JSONObject(jsonString)
            val flagsArray = obj.optJSONArray("red_flags")
            val flags = buildList {
                if (flagsArray != null) {
                    for (i in 0 until flagsArray.length()) {
                        val item = flagsArray.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }
            return ScamAnalysisResult(
                riskLevel = obj.optString("risk_level", "AMBER").uppercase(),
                confidenceScore = obj.optDouble("confidence_score", 0.0),
                scamCategory = obj.optString("scam_category", "Unknown"),
                redFlags = flags,
                deepfakeDetected = obj.optBoolean("deepfake_detected", false),
                deepfakeNotes = obj.optString("deepfake_notes", ""),
                crossAppEscalation = obj.optBoolean("cross_app_escalation", false),
                spokenWarning = obj.optString("spoken_warning", ""),
                familyAlertMessage = obj.optString("family_alert_message", "")
            )
        }

        fun demoRedPayload(language: String): String {
            return if (language == PrefsManager.LANG_EN) {
                """
                {
                  "risk_level": "RED",
                  "confidence_score": 0.98,
                  "scam_category": "Love Scam & Parcel Extortion",
                  "red_flags": [
                    "Claims to be stuck at KLIA customs needing RM 2,500 clearance fee",
                    "Pressures you to transfer money urgently to a personal mule account",
                    "Asks you to keep the transfer secret from your children"
                  ],
                  "deepfake_detected": true,
                  "deepfake_notes": "Profile photo shows synthetic AI facial smoothing and mismatched lighting.",
                  "cross_app_escalation": true,
                  "spoken_warning": "Warning! This is very likely a Love Scam. Do not transfer any money or share your bank details. Please call your family right now.",
                  "family_alert_message": "ALERT from PerisaiKasih: A high-risk Love Scam (98% confidence) was detected on Mum/Dad's phone asking for an urgent RM 2,500 transfer. Please check in with them immediately."
                }
                """.trimIndent()
            } else {
                """
                {
                  "risk_level": "RED",
                  "confidence_score": 0.98,
                  "scam_category": "Penipuan Cinta (Love Scam)",
                  "red_flags": [
                    "Mendakwa bungkusan ditahan kastam dan meminta bayaran RM 2,500 segera",
                    "Mendesak supaya pindahkan wang ke akaun bank individu yang tidak dikenali",
                    "Melarang anda memberitahu anak atau ahli keluarga tentang bayaran ini"
                  ],
                  "deepfake_detected": true,
                  "deepfake_notes": "Gambar profil menunjukkan ciri wajah AI sintetik dan pencahayaan tidak sekata.",
                  "cross_app_escalation": true,
                  "spoken_warning": "Amaran bahaya! Mesej ini hampir pasti penipuan Love Scam. Jangan pindahkan wang atau beri maklumat bank anda. Sila hubungi anak atau keluarga anda sekarang.",
                  "family_alert_message": "AMARAN PerisaiKasih: Penipuan berisiko tinggi (Love Scam, 98% yakin) dikesan pada telefon ibu/bapa anda yang meminta wang RM 2,500. Sila hubungi mereka segera."
                }
                """.trimIndent()
            }
        }

        fun networkErrorFallbackJson(language: String, errorDetail: String): String {
            val escapedDetail = JSONObject.quote(errorDetail)
            return if (language == PrefsManager.LANG_EN) {
                """
                {
                  "risk_level": "AMBER",
                  "confidence_score": 0.0,
                  "scam_category": "Connection Error",
                  "red_flags": [
                    "Could not reach the PerisaiKasih analysis server",
                    $escapedDetail,
                    "Check your Backend Tunnel URL in PerisaiKasih setup or internet connection"
                  ],
                  "deepfake_detected": false,
                  "deepfake_notes": "",
                  "cross_app_escalation": false,
                  "spoken_warning": "Unable to connect to the PerisaiKasih server right now. Please check your internet or backend URL, and do not transfer any money until verified.",
                  "family_alert_message": "PerisaiKasih could not connect to the server to check a suspicious screen. Please help verify."
                }
                """.trimIndent()
            } else {
                """
                {
                  "risk_level": "AMBER",
                  "confidence_score": 0.0,
                  "scam_category": "Ralat Sambungan Pelayan",
                  "red_flags": [
                    "Tidak dapat menghubungi pelayan analisis PerisaiKasih",
                    $escapedDetail,
                    "Semak URL Pelayan di skrin tetapan PerisaiKasih atau sambungan internet anda"
                  ],
                  "deepfake_detected": false,
                  "deepfake_notes": "",
                  "cross_app_escalation": false,
                  "spoken_warning": "Maaf, tidak dapat menyambung ke pelayan PerisaiKasih sekarang. Sila semak internet atau URL pelayan, dan jangan pindahkan wang sehingga disahkan.",
                  "family_alert_message": "PerisaiKasih gagal menghubungi pelayan untuk menyemak skrin. Sila bantu semak."
                }
                """.trimIndent()
            }
        }
    }
}
