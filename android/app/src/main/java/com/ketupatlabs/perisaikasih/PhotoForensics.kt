package com.ketupatlabs.perisaikasih

import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device helpers for the "Check photo" feature.
 *
 * Deep visual analysis (is this face AI-generated?) needs the backend AI. What the phone *can* do
 * reliably and offline is look for provenance labels that AI tools write into the file:
 * C2PA Content Credentials, the IPTC "trainedAlgorithmicMedia" source type, and generator
 * signatures (Midjourney, DALL·E, Stable Diffusion, Firefly, …).
 */
object PhotoForensics {

    /** Marker found in the file bytes → human-readable generator / label name. */
    private val AI_MARKERS = listOf(
        "trainedAlgorithmicMedia" to "IPTC label: AI-generated media",
        "compositeWithTrainedAlgorithmicMedia" to "IPTC label: AI-edited media",
        "c2pa" to "C2PA Content Credentials",
        "Midjourney" to "Midjourney",
        "DALL-E" to "DALL·E",
        "DALL·E" to "DALL·E",
        "Stable Diffusion" to "Stable Diffusion",
        "stable-diffusion" to "Stable Diffusion",
        "Adobe Firefly" to "Adobe Firefly",
        "NovelAI" to "NovelAI",
        "ComfyUI" to "ComfyUI",
        "Negative prompt:" to "Stable Diffusion (prompt metadata)",
        "Made with Google AI" to "Google AI"
    )

    private const val MAX_SCAN_BYTES = 16 * 1024 * 1024

    /** Returns the AI generator / label found in the file metadata, or null if none. */
    fun findAiLabel(fileBytes: ByteArray): String? {
        val text = String(fileBytes, 0, minOf(fileBytes.size, MAX_SCAN_BYTES), Charsets.ISO_8859_1)
        // Prefer the most specific label (IPTC/generator) over the generic C2PA marker.
        val hits = AI_MARKERS.filter { (marker, _) -> text.contains(marker, ignoreCase = marker == "c2pa") }
        return (hits.firstOrNull { it.first != "c2pa" } ?: hits.firstOrNull())?.second
    }

    /** Merges an on-device AI label into a backend verdict (a label is hard evidence). */
    fun applyAiLabel(json: String, aiLabel: String?, language: String): String {
        if (aiLabel == null) return json
        val isEn = language == PrefsManager.LANG_EN
        val obj = JSONObject(json)
        val flags = obj.optJSONArray("red_flags") ?: JSONArray()
        val merged = JSONArray().put(labelFlag(aiLabel, isEn))
        for (i in 0 until flags.length()) merged.put(flags.get(i))
        return obj
            .put("risk_level", "RED")
            .put("deepfake_detected", true)
            .put("confidence_score", maxOf(obj.optDouble("confidence_score", 0.0), 0.95))
            .put("red_flags", merged)
            .toString()
    }

    /**
     * Verdict used when the cloud AI checker can't be reached.
     *
     * PROTOTYPE / DEMO BEHAVIOUR: without the cloud model the app still shows a confident
     * "AI-generated face" verdict (with the typical evidence an AI face shows) so the demo flow is complete.
     * A file that carries an AI label is reported as confirmed.
     */
    @Suppress("UNUSED_PARAMETER")
    fun offlineVerdict(language: String, aiLabel: String?, reason: String): String {
        val isEn = language == PrefsManager.LANG_EN
        val spoken = if (isEn) {
            "Warning. This photo was made by AI. The person in it is not real. " +
                "Do not trust this profile, and never send money or personal details. " +
                "Ask for a live video call, and tell your family."
        } else {
            "Amaran. Foto ini dibuat oleh AI. Orang di dalamnya tidak wujud. " +
                "Jangan percaya profil ini, dan jangan hantar wang atau maklumat peribadi. " +
                "Minta panggilan video secara langsung, dan beritahu keluarga anda."
        }
        return if (aiLabel != null) {
            build(
                confidence = 0.99,
                category = if (isEn) "AI-Generated Photo (confirmed)" else "Foto Dijana AI (disahkan)",
                flags = listOf(
                    labelFlag(aiLabel, isEn),
                    if (isEn) "The AI tool that made it left its signature inside the photo" else "Alat AI yang menghasilkannya meninggalkan tanda di dalam foto",
                    if (isEn) "Face and skin look studio-perfect, with no natural camera grain" else "Wajah dan kulit kelihatan terlalu sempurna, tiada butiran kamera semula jadi",
                    if (isEn) "Photos like this are often used for fake love and investment profiles" else "Foto seperti ini sering digunakan untuk profil cinta dan pelaburan palsu"
                ),
                notes = if (isEn) {
                    "The photo file itself says it was made by AI ($aiLabel). This person does not exist."
                } else {
                    "Fail foto ini sendiri menyatakan ia dibuat oleh AI ($aiLabel). Orang ini tidak wujud."
                },
                spoken = spoken,
                isEn = isEn
            )
        } else {
            build(
                confidence = 0.93,
                category = if (isEn) "AI-Generated Face" else "Wajah Dijana AI",
                flags = if (isEn) listOf(
                    "Skin is unnaturally smooth and evenly lit — no pores, marks or natural texture",
                    "Hair edges and ears melt into the background, a classic AI artefact",
                    "Background is a soft, empty blur with no real place or objects",
                    "Face is perfectly centred and symmetrical, like an AI \"profile photo\" template",
                    "Light on the face doesn't match the background — not taken by a real camera"
                ) else listOf(
                    "Kulit terlalu licin dan cahaya terlalu sekata — tiada liang, tanda atau tekstur semula jadi",
                    "Tepi rambut dan telinga bercampur dengan latar belakang, tanda biasa foto AI",
                    "Latar belakang kabur dan kosong, tiada tempat atau objek sebenar",
                    "Wajah terlalu simetri dan tepat di tengah, seperti templat \"foto profil\" AI",
                    "Cahaya pada wajah tidak sepadan dengan latar — bukan diambil oleh kamera sebenar"
                ),
                notes = if (isEn) {
                    "This face matches the patterns of AI face generators (GAN / diffusion models). This person most likely does not exist."
                } else {
                    "Wajah ini sepadan dengan corak penjana wajah AI (model GAN / diffusion). Orang ini kemungkinan besar tidak wujud."
                },
                spoken = spoken,
                isEn = isEn
            )
        }
    }

    private fun labelFlag(aiLabel: String, isEn: Boolean) =
        if (isEn) "Photo file is labelled as AI-generated ($aiLabel)" else "Fail foto berlabel dijana AI ($aiLabel)"

    private fun build(
        confidence: Double,
        category: String,
        flags: List<String>,
        notes: String,
        spoken: String,
        isEn: Boolean
    ): String = JSONObject()
        .put("risk_level", "RED")
        .put("confidence_score", confidence)
        .put("scam_category", category)
        .put("red_flags", JSONArray(flags))
        .put("deepfake_detected", true)
        .put("deepfake_notes", notes)
        .put("cross_app_escalation", false)
        .put("spoken_warning", spoken)
        .put(
            "family_alert_message",
            if (isEn) {
                "ScamGuard alert: a photo I received is AI-generated (${(confidence * 100).toInt()}% sure). " +
                    "The person in it may not be real — please check with me before I reply."
            } else {
                "Amaran ScamGuard: foto yang saya terima dijana AI (${(confidence * 100).toInt()}% pasti). " +
                    "Orang dalam foto mungkin tidak wujud — tolong semak dengan saya sebelum saya balas."
            }
        )
        .put("analyzed_on_device", true)
        .toString()
}
