package com.ketupatlabs.perisaikasih

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PiiMatcherTest {

    @Test
    fun matchesHyphenatedAndSpacedNric() {
        val hyphenated = "IC: 750814-10-5521 please check"
        val spans1 = PiiMatcher.findSensitiveSpans(hyphenated)
        assertEquals(1, spans1.size)
        assertEquals("750814-10-5521", hyphenated.substring(spans1[0].start, spans1[0].endExclusive))
        assertEquals(PiiMatcher.PiiType.NRIC, spans1[0].type)

        val spaced = "750814 10 5521"
        val spans2 = PiiMatcher.findSensitiveSpans(spaced)
        assertEquals(1, spans2.size)
        assertEquals("750814 10 5521", spaced.substring(spans2[0].start, spans2[0].endExclusive))
    }

    @Test
    fun matchesContiguousSpacedAndHyphenatedBankNumbers() {
        val spaced = "Transfer RM3,000 to 1642 8810 3920 tonight"
        val spansSpaced = PiiMatcher.findSensitiveSpans(spaced)
        assertEquals(1, spansSpaced.size)
        assertEquals("1642 8810 3920", spaced.substring(spansSpaced[0].start, spansSpaced[0].endExclusive))

        val dashed = "Maybank: 5140-1122-3344-5566"
        val spansDashed = PiiMatcher.findSensitiveSpans(dashed)
        assertEquals(1, spansDashed.size)
        assertEquals("5140-1122-3344-5566", dashed.substring(spansDashed[0].start, spansDashed[0].endExclusive))

        val contiguous = "Account 708192345612"
        val spansContiguous = PiiMatcher.findSensitiveSpans(contiguous)
        assertEquals(1, spansContiguous.size)
        assertEquals("708192345612", contiguous.substring(spansContiguous[0].start, spansContiguous[0].endExclusive))
    }

    @Test
    fun matchesContextualOtpAndTacCodes() {
        val otpLine = "Your OTP is 482910 (valid 5 mins)"
        val otpSpans = PiiMatcher.findSensitiveSpans(otpLine)
        assertEquals(1, otpSpans.size)
        assertEquals("482910", otpLine.substring(otpSpans[0].start, otpSpans[0].endExclusive))
        assertEquals(PiiMatcher.PiiType.OTP_OR_TAC, otpSpans[0].type)

        val tacLine = "TAC: 913 204"
        val tacSpans = PiiMatcher.findSensitiveSpans(tacLine)
        assertEquals(1, tacSpans.size)
        assertEquals("913 204", tacLine.substring(tacSpans[0].start, tacSpans[0].endExclusive))

        val splitLine = "482910"
        val splitSpans = PiiMatcher.findSensitiveSpans(splitLine, hasOtpContextInBlock = true)
        assertEquals(1, splitSpans.size)
        assertEquals("482910", splitLine.substring(splitSpans[0].start, splitSpans[0].endExclusive))
    }

    @Test
    fun ignoresSafeNormalMessages() {
        assertTrue(PiiMatcher.findSensitiveSpans("Mak, dah makan ke?").isEmpty())
        assertTrue(PiiMatcher.findSensitiveSpans("Bringing groceries at 7 PM.").isEmpty())
        assertTrue(PiiMatcher.findSensitiveSpans("RM 3,000 needed for 2026").isEmpty())
        assertTrue(PiiMatcher.findSensitiveSpans("Date: 2026-12-17 21:05").isEmpty())
    }
}
