package app.yomi.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageImageValidatorTest {

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val gif87 = "GIF87a".toByteArray()
    private val gif89 = "GIF89a".toByteArray()
    private val webp = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray()

    @Test
    fun `valid jpeg png gif and webp pages are accepted`() {
        assertTrue(PageImageValidator.isValidPage(jpeg))
        assertTrue(PageImageValidator.isValidPage(png))
        assertTrue(PageImageValidator.isValidPage(gif87))
        assertTrue(PageImageValidator.isValidPage(gif89))
        assertTrue(PageImageValidator.isValidPage(webp))
    }

    @Test
    fun `valid avif and heif pages are accepted`() {
        assertTrue(PageImageValidator.isValidPage(isoBmff("avif")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("avis")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("heic")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("heix")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("mif1")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("msf1")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("iso8", "avif")))
        assertTrue(PageImageValidator.isValidPage(isoBmff("iso8", "mif1", "heic")))
    }

    @Test
    fun `html empty text and random bytes are rejected`() {
        assertFalse(PageImageValidator.isValidPage("<html><body>404</body></html>".toByteArray()))
        assertFalse(PageImageValidator.isValidPage("not an image".toByteArray()))
        assertFalse(PageImageValidator.isValidPage(ByteArray(0)))
        assertFalse(PageImageValidator.isValidPage(ByteArray(64) { 7 }))
    }

    @Test
    fun `truncated or malformed headers are rejected`() {
        assertFalse(PageImageValidator.isValidPage(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertFalse(PageImageValidator.isValidPage(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
        assertFalse(PageImageValidator.isValidPage("GIF8".toByteArray()))
        assertFalse(
            PageImageValidator.isValidPage(
                "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray().copyOf(2),
            ),
        )
        assertFalse(PageImageValidator.isValidPage(isoBmff("iso8")))
        assertFalse(PageImageValidator.isValidPage("0000ftypiso8".toByteArray()))
    }

    @Test
    fun `an oversized page is rejected even with a valid header`() {
        val oversized = ByteArray(PageImageValidator.MAX_PAGE_BYTES + 1)
        png.copyInto(oversized)
        assertFalse(PageImageValidator.isValidPage(oversized))
        assertTrue(PageImageValidator.isValidPage(png))
    }

    private fun isoBmff(major: String, vararg compatible: String): ByteArray {
        val compatBytes = compatible.joinToString(separator = "") { it }.toByteArray()
        val size = 16 + compatBytes.size
        val bytes = ByteArray(size)
        bytes[0] = ((size ushr 24) and 0xFF).toByte()
        bytes[1] = ((size ushr 16) and 0xFF).toByte()
        bytes[2] = ((size ushr 8) and 0xFF).toByte()
        bytes[3] = (size and 0xFF).toByte()
        "ftyp".toByteArray().copyInto(bytes, 4)
        major.toByteArray().copyInto(bytes, 8)
        compatBytes.copyInto(bytes, 16)
        return bytes
    }
}
