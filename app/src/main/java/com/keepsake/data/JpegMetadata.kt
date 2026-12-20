package com.keepsake.data

import java.io.ByteArrayOutputStream

/**
 * Removes metadata segments from a JPEG: every application segment except the
 * JFIF APP0 header (so EXIF and XMP in APP1, ICC/XMP in APP2, IPTC in APP13 and
 * the rest), and every comment segment. Pixel data and tables are copied byte
 * for byte. A stream that is not a JPEG is returned unchanged.
 */
fun stripJpegMetadata(jpeg: ByteArray): ByteArray {
    if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return jpeg
    val out = ByteArrayOutputStream(jpeg.size)
    out.write(jpeg, 0, 2)
    var i = 2
    while (i < jpeg.size) {
        if (i + 1 >= jpeg.size || jpeg[i] != 0xFF.toByte()) {
            out.write(jpeg, i, jpeg.size - i)
            return out.toByteArray()
        }
        val marker = jpeg[i + 1].toInt() and 0xFF
        // Fill bytes are allowed between segments. Skip them but keep at most
        // the marker that follows.
        if (marker == 0xFF) {
            i++
            continue
        }
        if (marker == 0xD9) {
            out.write(jpeg, i, 2)
            return out.toByteArray()
        }
        // Standalone markers carry no length: TEM and the restart markers.
        if (marker == 0x01 || marker in 0xD0..0xD7) {
            out.write(jpeg, i, 2)
            i += 2
            continue
        }
        if (i + 3 >= jpeg.size) {
            out.write(jpeg, i, jpeg.size - i)
            return out.toByteArray()
        }
        val length = ((jpeg[i + 2].toInt() and 0xFF) shl 8) or (jpeg[i + 3].toInt() and 0xFF)
        if (length < 2 || i + 2 + length > jpeg.size) {
            out.write(jpeg, i, jpeg.size - i)
            return out.toByteArray()
        }
        // The scan starts after SOS; everything left is entropy-coded data.
        if (marker == 0xDA) {
            out.write(jpeg, i, jpeg.size - i)
            return out.toByteArray()
        }
        val metadata = marker == 0xFE || marker in 0xE1..0xEF
        if (!metadata) out.write(jpeg, i, 2 + length)
        i += 2 + length
    }
    return out.toByteArray()
}
