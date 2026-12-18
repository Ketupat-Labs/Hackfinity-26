package com.ketupatlabs.perisaikasih

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoForensicsTest {

    private fun fakeJpeg(metadata: String): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + metadata.toByteArray(Charsets.ISO_8859_1) +
            ByteArray(64) { (it * 7).toByte() }

    @Test
    fun detectsIptcAiSourceType() {
        val bytes = fakeJpeg(
            "<Iptc4xmpExt:DigitalSourceType>http://cv.iptc.org/newscodes/digitalsourcetype/trainedAlgorithmicMedia</Iptc4xmpExt:DigitalSourceType>"
        )
        assertEquals("IPTC label: AI-generated media", PhotoForensics.findAiLabel(bytes))
    }

    @Test
    fun prefersGeneratorNameOverGenericC2pa() {
        val bytes = fakeJpeg("jumb c2pa.manifest ... softwareAgent: Adobe Firefly")
        assertEquals("Adobe Firefly", PhotoForensics.findAiLabel(bytes))
    }

    @Test
    fun detectsStableDiffusionPromptMetadata() {
        val bytes = fakeJpeg("parameters a portrait photo\nNegative prompt: blurry\nSteps: 30")
        assertEquals("Stable Diffusion (prompt metadata)", PhotoForensics.findAiLabel(bytes))
    }

    @Test
    fun plainCameraPhotoHasNoLabel() {
        val bytes = fakeJpeg("Exif MM Make Google Model Pixel 8 DateTimeOriginal 2026:12:18")
        assertNull(PhotoForensics.findAiLabel(bytes))
    }
}
