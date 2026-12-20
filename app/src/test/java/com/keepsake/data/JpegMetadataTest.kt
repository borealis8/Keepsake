package com.keepsake.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The manual export's JPEG must carry no metadata segments at all. */
class JpegMetadataTest {

    private fun segment(marker: Int, body: ByteArray): ByteArray {
        val length = body.size + 2
        return byteArrayOf(
            0xFF.toByte(), marker.toByte(),
            (length shr 8).toByte(), (length and 0xFF).toByte(),
        ) + body
    }

    private fun sampleJpeg(): ByteArray {
        val app0 = segment(0xE0, "JFIF\u0000".toByteArray())
        val exif = segment(
            0xE1,
            "Exif\u0000\u0000".toByteArray() + "GPSLatitude=secret".toByteArray(),
        )
        val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x/>".toByteArray())
        val icc = segment(0xE2, "ICC_PROFILE\u0000".toByteArray())
        val comment = segment(0xFE, "taken at home".toByteArray())
        val quant = segment(0xDB, byteArrayOf(1, 2, 3, 4))
        val scan = byteArrayOf(
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x01, 0x02,
            0x11, 0x22, 0xFF.toByte(), 0x00, 0x33, 0xFF.toByte(), 0xD9.toByte(),
        )
        return byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
            app0 + exif + xmp + icc + comment + quant + scan
    }

    @Test
    fun exifAndOtherMetadataSegmentsAreRemoved() {
        val cleaned = stripJpegMetadata(sampleJpeg())
        val app0 = segment(0xE0, "JFIF\u0000".toByteArray())

        assertEquals(0xFF, cleaned[0].toInt() and 0xFF)
        assertEquals(0xD8, cleaned[1].toInt() and 0xFF)
        assertArrayEquals(app0, cleaned.copyOfRange(2, 2 + app0.size))
        val text = String(cleaned, Charsets.ISO_8859_1)
        assertFalse(text.contains("Exif"))
        assertFalse(text.contains("GPSLatitude"))
        assertFalse(text.contains("xap/1.0"))
        assertFalse(text.contains("ICC_PROFILE"))
        assertFalse(text.contains("taken at home"))
    }

    @Test
    fun pixelDataAndQuantTableAreCopiedByteForByte() {
        val cleaned = stripJpegMetadata(sampleJpeg())
        val quant = segment(0xDB, byteArrayOf(1, 2, 3, 4))
        val scan = byteArrayOf(
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x01, 0x02,
            0x11, 0x22, 0xFF.toByte(), 0x00, 0x33, 0xFF.toByte(), 0xD9.toByte(),
        )
        val suffix = quant + scan
        assertArrayEquals(
            suffix,
            cleaned.copyOfRange(cleaned.size - suffix.size, cleaned.size),
        )
    }

    @Test
    fun nonJpegInputIsReturnedUnchanged() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        assertTrue(stripJpegMetadata(bytes).contentEquals(bytes))
    }
}
