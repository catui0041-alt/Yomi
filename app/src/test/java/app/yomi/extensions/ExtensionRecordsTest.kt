package app.yomi.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionRecordsTest {

    private val record = ExtensionRecord(
        packageName = "eu.kanade.tachiyomi.extension.all.webtoons",
        name = "Webtoons",
        versionName = "1.6.2",
        versionCode = 106002L,
        sha256 = "8a9842dc5db97f9d3939a35eb819b154d5805a5338f5e35706d62bd3f0476079",
        certificateSha256 = ExtensionTrust.KEIYOUSHI,
        entryClass = "keiyoushi.source.Generated",
        enabled = true,
        installedAt = 1_700_000_000_000L,
        sourceNames = listOf("Webtoons.com"),
        sourceIds = listOf("2522335540328470744"),
    )

    @Test
    fun roundTripKeepsEveryField() {
        val decoded = ExtensionRecords.decode(ExtensionRecords.encode(listOf(record)))

        assertEquals(listOf(record), decoded)
        assertTrue(decoded.single().trusted)
        assertEquals(1, decoded.single().sourceCount)
    }

    @Test
    fun disabledRecordWithErrorSurvives() {
        val failed = record.copy(enabled = false, error = "The extension APK is missing.")
        val decoded = ExtensionRecords.decode(ExtensionRecords.encode(listOf(failed)))

        assertEquals(listOf(failed), decoded)
    }

    @Test
    fun corruptFileDoesNotThrow() {
        assertEquals(emptyList<ExtensionRecord>(), ExtensionRecords.decode("{not json"))
        assertEquals(emptyList<ExtensionRecord>(), ExtensionRecords.decode(""))
        assertEquals(emptyList<ExtensionRecord>(), ExtensionRecords.decode(null))
    }

    @Test
    fun unknownFieldsAreIgnoredForForwardCompatibility() {
        val text = """
            {"schema":2,"extensions":[{
              "packageName":"a.b","name":"A","versionName":"2.0","versionCode":2,
              "sha256":"00","certificateSha256":"11","entryClass":"x.Y",
              "enabled":true,"installedAt":1,"upstreamField":"ignored",
              "sourceNames":[],"sourceIds":[]
            }]}
        """.trimIndent()

        val decoded = ExtensionRecords.decode(text)

        assertEquals("a.b", decoded.single().packageName)
        assertEquals("x.Y", decoded.single().entryClass)
    }
}
