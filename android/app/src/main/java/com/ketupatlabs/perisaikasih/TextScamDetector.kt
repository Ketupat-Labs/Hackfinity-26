package com.ketupatlabs.perisaikasih

import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline, rule-based scam checker for copied/shared text (SMS, email, chat, phone numbers).
 * Used when the backend AI is unreachable so the user always gets a verdict.
 * It is intentionally simple: it scores well-known scam patterns and explains which ones matched.
 */
object TextScamDetector {

    private data class Rule(
        val weight: Int,
        val regex: Regex,
        val categoryEn: String,
        val categoryMs: String,
        val flagEn: String,
        val flagMs: String
    )

    private fun r(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private val rules = listOf(
        Rule(3, r("""(transfer|bank in|pindah(kan)?|hantar duit|deposit|top ?up|bayar(an)?|pay(ment)?)\b.{0,80}\b(rm|myr)\s?\d"""),
            "Money Request Scam", "Penipuan Permintaan Wang",
            "Asks you to send or pay money", "Meminta anda menghantar atau membayar wang"),
        Rule(3, r("""\b(otp|tac|pin|password|kata laluan|kod pengesahan|verification code)\b"""),
            "Account Takeover / Phishing", "Pancingan Data (Phishing)",
            "Asks for a secret code (OTP/TAC/PIN) — never share these", "Meminta kod rahsia (OTP/TAC/PIN) — jangan sekali-kali kongsi"),
        Rule(3, r("""\b(ic|nric|kad pengenalan|mykad|card number|nombor kad|cvv)\b"""),
            "Identity Theft / Phishing", "Kecurian Identiti",
            "Asks for your IC or card details", "Meminta nombor IC atau butiran kad anda"),
        Rule(3, r("""https?://\S*\.(top|xyz|icu|click|link|live|shop|online|site|buzz|cc)\b|bit\.ly|tinyurl|wa\.me/"""),
            "Phishing Link", "Pautan Pancingan Data",
            "Contains a suspicious or shortened link", "Mengandungi pautan mencurigakan atau dipendekkan"),
        Rule(2, r("""\b(urgent|segera|immediately|within \d+ ?(min|minutes|hours|h)|dalam \d+ ?(minit|jam)|last chance|before \d+ ?(am|pm)|sebelum \d+)"""),
            "Pressure Tactics", "Taktik Desakan",
            "Creates urgency so you don't have time to think", "Mendesak supaya anda tidak sempat berfikir"),
        Rule(3, r("""(account|akaun).{0,30}(frozen|blocked|suspended|dibekukan|disekat|ditutup)|(frozen|suspended|dibekukan|disekat)"""),
            "Bank Impersonation", "Penyamaran Bank",
            "Claims your account is frozen or blocked", "Mendakwa akaun anda dibekukan atau disekat"),
        Rule(2, r("""(parcel|bungkusan|pakej|courier|kurier|customs|kastam).{0,80}(fee|caj|bayar|pay|held|ditahan|tahan)"""),
            "Parcel / Customs Scam", "Penipuan Bungkusan / Kastam",
            "Fake parcel or customs fee", "Caj bungkusan atau kastam palsu"),
        Rule(3, r("""(new number|nombor baru|phone (fell|broke|lost)|telefon (rosak|hilang|jatuh))"""),
            "Family Impersonation Scam", "Penipuan Menyamar Ahli Keluarga",
            "Claims to be family using a new number", "Mendakwa ahli keluarga yang guna nombor baru"),
        Rule(3, r("""(don'?t tell|do not tell|jangan (beritahu|bagitahu|cakap)|keep (this )?(a )?secret|rahsia)"""),
            "Secrecy Coercion", "Arahan Merahsiakan",
            "Tells you to keep it secret from family or bank", "Menyuruh anda merahsiakan daripada keluarga atau bank"),
        Rule(2, r("""(earn|dapat|gaji|commission|komisen|profit|untung|pulangan).{0,40}(rm|%)\s?\d|\blike (youtube|videos?|tiktok)\b|part[- ]?time|kerja sambilan"""),
            "Job / Investment Scam", "Penipuan Kerja / Pelaburan",
            "Promises easy money or high returns", "Menjanjikan wang mudah atau pulangan tinggi"),
        Rule(2, r("""(you (have )?won|tahniah anda|congratulations|menang|hadiah|prize|lucky draw|cabutan bertuah)"""),
            "Prize Scam", "Penipuan Hadiah",
            "Says you won a prize", "Mendakwa anda menang hadiah"),
        Rule(2, r("""\b(pdrm|polis|police|lhdn|bank negara|bnm|mahkamah|court|warrant|waran|saman|kastam diraja)\b"""),
            "Authority Impersonation (Macau Scam)", "Penyamaran Pihak Berkuasa (Macau Scam)",
            "Claims to be police, court, tax office or bank regulator", "Mendakwa dari polis, mahkamah, LHDN atau Bank Negara"),
        Rule(2, r("""(sayang|darling|honey|my love|soulmate|jodoh).{0,120}(rm|money|duit|wang|transfer|help)"""),
            "Love Scam", "Penipuan Cinta (Love Scam)",
            "Romantic talk combined with money requests", "Kata-kata romantik bersama permintaan wang"),
        Rule(1, r("""(safe (holding )?account|akaun (simpanan )?selamat|akaun keldai|mule)"""),
            "Bank Impersonation", "Penyamaran Bank",
            "Asks you to move money to a 'safe' account", "Meminta pindah wang ke akaun 'selamat'")
    )

    /** Demo blocklist of reported scam numbers (digits only, with country code). */
    private val reportedScamNumbers = setOf(
        "60198765432",  // demo: fake "bank officer" caller
        "60323456789",  // demo: fake "PDRM / court" caller
        "60112345678"   // demo: "new number" family impersonation
    )

    private val phoneOnlyRegex = Regex("""^\s*\+?[\d\s\-()]{7,18}\s*$""")

    fun analyze(rawText: String, language: String): String {
        val isEn = language == PrefsManager.LANG_EN
        val text = rawText.trim()

        if (phoneOnlyRegex.matches(text)) return analyzePhoneNumber(text, isEn)

        val hits = rules.filter { it.regex.containsMatchIn(text) }
        val score = hits.sumOf { it.weight }

        val risk = when {
            score >= 5 -> "RED"
            score >= 2 -> "AMBER"
            else -> "GREEN"
        }
        val confidence = when (risk) {
            "RED" -> (0.75 + score * 0.03).coerceAtMost(0.97)
            "AMBER" -> 0.55 + score * 0.05
            else -> 0.7
        }
        val topRule = hits.maxByOrNull { it.weight }
        val category = when {
            topRule == null -> if (isEn) "Safe Conversation" else "Perbualan Selamat"
            isEn -> topRule.categoryEn
            else -> topRule.categoryMs
        }
        val flags = hits.map { if (isEn) it.flagEn else it.flagMs }.distinct()
            .ifEmpty {
                listOf(
                    if (isEn) "No common scam patterns found" else "Tiada corak penipuan biasa dikesan"
                )
            }

        return build(risk, confidence, category, flags, isEn)
    }

    private fun analyzePhoneNumber(text: String, isEn: Boolean): String {
        val digits = PrefsManager.normalizePhoneForWhatsApp(text)
        val reported = digits in reportedScamNumbers
        val foreign = text.trim().startsWith("+") && !digits.startsWith("60")
        val (risk, category, flags) = when {
            reported -> Triple(
                "RED",
                if (isEn) "Reported Scam Number" else "Nombor Penipuan Dilaporkan",
                listOf(
                    if (isEn) "This number is on the reported scam list" else "Nombor ini dalam senarai penipuan yang dilaporkan",
                    if (isEn) "Do not call back or share any codes" else "Jangan hubungi semula atau kongsi sebarang kod"
                )
            )
            foreign -> Triple(
                "AMBER",
                if (isEn) "Unknown Overseas Number" else "Nombor Luar Negara Tidak Dikenali",
                listOf(
                    if (isEn) "Call is from an overseas number" else "Panggilan dari nombor luar negara",
                    if (isEn) "Be careful if they ask for money or codes" else "Berhati-hati jika diminta wang atau kod"
                )
            )
            else -> Triple(
                "GREEN",
                if (isEn) "No Reports for This Number" else "Tiada Laporan untuk Nombor Ini",
                listOf(
                    if (isEn) "Not on the reported scam list" else "Tiada dalam senarai penipuan",
                    if (isEn) "Still never share OTP/TAC codes over the phone" else "Jangan kongsi kod OTP/TAC melalui telefon"
                )
            )
        }
        val confidence = when (risk) { "RED" -> 0.95; "AMBER" -> 0.6; else -> 0.6 }
        return build(risk, confidence, category, flags, isEn)
    }

    private fun build(risk: String, confidence: Double, category: String, flags: List<String>, isEn: Boolean): String {
        val spoken = when (risk) {
            "RED" -> if (isEn) "This looks like a scam. Do not reply, click links, or send money." else "Ini kelihatan seperti penipuan. Jangan balas, tekan pautan, atau hantar wang."
            "AMBER" -> if (isEn) "Be careful. Check with your family before doing anything." else "Berhati-hati. Semak dengan keluarga sebelum berbuat apa-apa."
            else -> if (isEn) "No scam signs found, but stay alert." else "Tiada tanda penipuan, tetapi sentiasa berwaspada."
        }
        return JSONObject()
            .put("risk_level", risk)
            .put("confidence_score", confidence)
            .put("scam_category", category)
            .put("red_flags", JSONArray(flags))
            .put("deepfake_detected", false)
            .put("deepfake_notes", "")
            .put("cross_app_escalation", false)
            .put("spoken_warning", spoken)
            .put("family_alert_message", if (isEn) "ScamGuard flagged a message as $risk risk: $category." else "ScamGuard menanda mesej sebagai risiko $risk: $category.")
            .put("analyzed_on_device", true)
            .toString()
    }
}
