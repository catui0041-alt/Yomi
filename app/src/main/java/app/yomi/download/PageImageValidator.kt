package app.yomi.download

/**
 * Accepts a page only when its bytes really are an image format the reader can
 * show. Sources sometimes answer a dead page with an HTML error or an empty
 * body; storing that would poison an otherwise good chapter.
 */
object PageImageValidator {

    /** Same ceiling as [HttpPageFetcher], enforced here too for non-HTTP fetchers. */
    const val MAX_PAGE_BYTES = 40 * 1024 * 1024

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())

    private val ISO_BMFF_BRANDS = setOf("avif", "avis", "heic", "heix", "mif1", "msf1")

    fun isValidPage(bytes: ByteArray): Boolean =
        bytes.isNotEmpty() && bytes.size <= MAX_PAGE_BYTES && isSupportedImage(bytes)

    fun isSupportedImage(bytes: ByteArray): Boolean =
        isJpeg(bytes) || isPng(bytes) || isGif(bytes) || isWebp(bytes) || isAvifOrHeif(bytes)

    private fun isJpeg(bytes: ByteArray): Boolean = startsWith(bytes, JPEG_SIGNATURE)

    private fun isPng(bytes: ByteArray): Boolean = startsWith(bytes, PNG_SIGNATURE)

    private fun isGif(bytes: ByteArray): Boolean =
        asciiEquals(bytes, 0, "GIF87a") || asciiEquals(bytes, 0, "GIF89a")

    private fun isWebp(bytes: ByteArray): Boolean =
        asciiEquals(bytes, 0, "RIFF") && asciiEquals(bytes, 8, "WEBP")

    private fun isAvifOrHeif(bytes: ByteArray): Boolean {
        if (!asciiEquals(bytes, 4, "ftyp")) return false
        // Offset 8 is the major brand; compatible brands follow the 4-byte
        // minor version at offset 16, inside this ftyp box.
        if (isIsoBrand(bytes, 8)) return true
        val boxSize = readUInt32(bytes, 0)
        val end = if (boxSize in 16L..bytes.size.toLong()) {
            boxSize.toInt()
        } else {
            minOf(bytes.size, 16 + 256)
        }
        var offset = 16
        while (offset + 4 <= end) {
            if (isIsoBrand(bytes, offset)) return true
            offset += 4
        }
        return false
    }

    private fun isIsoBrand(bytes: ByteArray, offset: Int): Boolean =
        ISO_BMFF_BRANDS.any { asciiEquals(bytes, offset, it) }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (index in prefix.indices) {
            if (bytes[index] != prefix[index]) return false
        }
        return true
    }

    private fun asciiEquals(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > bytes.size) return false
        for (index in text.indices) {
            if ((bytes[offset + index].toInt() and 0xFF) != text[index].code) return false
        }
        return true
    }

    private fun readUInt32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)
}
