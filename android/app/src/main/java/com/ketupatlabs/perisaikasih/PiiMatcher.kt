package com.ketupatlabs.perisaikasih

/**
 * Pure-Kotlin PII pattern matcher for Malaysian NRICs, contiguous/spaced/hyphenated
 * bank or card numbers, and contextual OTP/TAC/PIN codes.
 */
object PiiMatcher {

    enum class PiiType {
        NRIC,
        BANK_OR_CARD,
        OTP_OR_TAC
    }

    data class MatchSpan(
        val start: Int,
        val endExclusive: Int,
        val type: PiiType
    )

    private val NRIC_REGEX = Regex("""(?<!\d)\d{6}[\s-]?\d{2}[\s-]?\d{4}(?!\d)""")
    private val BANK_OR_CARD_REGEX = Regex("""(?<!\d)\d(?:[\s-]?\d){9,15}(?!\d)""")
    private val ISO_DATE_PREFIX_REGEX = Regex("""^(?:19|20)\d{2}[-/]\d{2}[-/]\d{2}\b""")
    private val OTP_KEYWORD_REGEX =
        Regex("""(?i)\b(otp|tac|pin|verification|passcode|kod|pengesahan)\b""")
    private val OTP_CODE_REGEX =
        Regex("""(?<!\d)(?:\d{3}[\s-]?\d{3}|\d{4,8})(?!\d)""")
    private val STANDALONE_OTP_LINE_REGEX =
        Regex("""^\s*(?:\d{3}[\s-]?\d{3}|\d{4,8})\s*$""")

    fun findSensitiveSpans(lineText: String, hasOtpContextInBlock: Boolean = false): List<MatchSpan> {
        if (lineText.isBlank()) return emptyList()

        val rawMatches = mutableListOf<MatchSpan>()

        NRIC_REGEX.findAll(lineText).forEach { match ->
            rawMatches.add(MatchSpan(match.range.first, match.range.last + 1, PiiType.NRIC))
        }

        BANK_OR_CARD_REGEX.findAll(lineText).forEach { match ->
            val nextChar = lineText.getOrNull(match.range.last + 1)
            val isTimeTail = nextChar == ':'
            val isIsoDatePrefix = ISO_DATE_PREFIX_REGEX.containsMatchIn(match.value)
            val digitCount = match.value.count { it.isDigit() }
            if (!isTimeTail && !isIsoDatePrefix && digitCount in 10..16) {
                rawMatches.add(
                    MatchSpan(match.range.first, match.range.last + 1, PiiType.BANK_OR_CARD)
                )
            }
        }

        val hasOtpKeyword = OTP_KEYWORD_REGEX.containsMatchIn(lineText)
        if (hasOtpKeyword) {
            OTP_CODE_REGEX.findAll(lineText).forEach { match ->
                val nextChar = lineText.getOrNull(match.range.last + 1)
                val digitCount = match.value.count { it.isDigit() }
                if (nextChar != ':' && digitCount in 4..8) {
                    rawMatches.add(
                        MatchSpan(match.range.first, match.range.last + 1, PiiType.OTP_OR_TAC)
                    )
                }
            }
        } else if (hasOtpContextInBlock && STANDALONE_OTP_LINE_REGEX.matches(lineText)) {
            OTP_CODE_REGEX.find(lineText)?.let { match ->
                rawMatches.add(
                    MatchSpan(match.range.first, match.range.last + 1, PiiType.OTP_OR_TAC)
                )
            }
        }

        if (rawMatches.isEmpty()) return emptyList()

        // Merge overlapping spans so each distinct PII token is boxed once.
        val sorted = rawMatches.sortedWith(compareBy<MatchSpan> { it.start }.thenByDescending { it.endExclusive })
        val merged = mutableListOf<MatchSpan>()
        for (span in sorted) {
            val prev = merged.lastOrNull()
            if (prev == null || span.start >= prev.endExclusive) {
                merged.add(span)
            } else if (span.endExclusive > prev.endExclusive) {
                merged[merged.lastIndex] = prev.copy(endExclusive = span.endExclusive)
            }
        }
        return merged
    }

    fun hasOtpKeyword(text: String): Boolean = OTP_KEYWORD_REGEX.containsMatchIn(text)
}
