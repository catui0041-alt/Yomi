package app.yomi.source.mihon

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteImageHeadersTest {

    @Before
    fun setUp() {
        RemoteImageHeaders.resetForTesting(NOW)
    }

    @After
    fun tearDown() {
        RemoteImageHeaders.resetForTesting()
    }

    @Test
    fun urlHeadersMergeOverHostHeaders() {
        RemoteImageHeaders.rememberHost(
            "https://site.example/chapter/1",
            mapOf("User-Agent" to "ua", "Referer" to "https://site.example/", "X-Host" to "host"),
        )
        RemoteImageHeaders.remember(
            "https://site.example/image.jpg",
            mapOf("Referer" to "https://site.example/chapter/1", "X-Url" to "url"),
        )

        val headers = RemoteImageHeaders.forUrl("https://site.example/image.jpg")

        assertEquals(4, headers.size)
        assertEquals("ua", headers["User-Agent"])
        assertEquals("https://site.example/chapter/1", headers["Referer"])
        assertEquals("host", headers["X-Host"])
        assertEquals("url", headers["X-Url"])
    }

    @Test
    fun hostHeadersDoNotLeakToOtherHosts() {
        RemoteImageHeaders.rememberHost("https://site.example/a", mapOf("Cookie" to "session=abc"))
        RemoteImageHeaders.remember("https://cdn.example/image.jpg", mapOf("Referer" to "cdn"))

        assertTrue(RemoteImageHeaders.forUrl("https://other.example/a").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("https://site.example.evil/a").isEmpty())
        assertEquals(
            mapOf("Referer" to "cdn"),
            RemoteImageHeaders.forUrl("https://cdn.example/image.jpg"),
        )
    }

    @Test
    fun invalidHeaderNamesAndValuesAreDropped() {
        RemoteImageHeaders.remember(
            "https://cdn.example/image.jpg",
            linkedMapOf(
                "Good-Name" to "ok",
                "Keep-Case" to "Value",
                "" to "blank name",
                "   " to "blank name",
                "Bad Name" to "space",
                "Bad:Name" to "colon",
                "Bad\r\nInjected" to "crlf",
                "X-Crlf" to "value\r\nInjected: yes",
                "X-Nul" to "value\u0000",
                "X-Tab" to "value\twith-tab",
                "X-Blank" to "   ",
                "X-Empty" to "",
                "X-Long-Value" to "v".repeat(RemoteImageHeaders.MAX_VALUE_LENGTH + 1),
                "N".repeat(RemoteImageHeaders.MAX_NAME_LENGTH + 1) to "long name",
            ),
        )

        val headers = RemoteImageHeaders.forUrl("https://cdn.example/image.jpg")

        assertEquals(setOf("Good-Name", "Keep-Case"), headers.keys)
        assertEquals("ok", headers["Good-Name"])
        assertEquals("Value", headers["Keep-Case"])
        assertEquals(1, RemoteImageHeaders.sizeForTesting().first)
    }

    @Test
    fun tooManyHeadersAreCappedAndEmptyResultIsNotStored() {
        val many = (0 until RemoteImageHeaders.MAX_HEADERS + 8).associate { "X-$it" to "$it" }
        RemoteImageHeaders.remember("https://cdn.example/many.jpg", many)

        val headers = RemoteImageHeaders.forUrl("https://cdn.example/many.jpg")

        assertEquals(RemoteImageHeaders.MAX_HEADERS, headers.size)
        assertEquals("0", headers["X-0"])
        assertEquals("${RemoteImageHeaders.MAX_HEADERS - 1}", headers["X-${RemoteImageHeaders.MAX_HEADERS - 1}"])
        assertFalse(headers.containsKey("X-${RemoteImageHeaders.MAX_HEADERS}"))

        RemoteImageHeaders.remember("https://cdn.example/none.jpg", mapOf("Bad Name" to "x"))
        RemoteImageHeaders.rememberHost("https://site.example/none", mapOf("X-Crlf" to "a\r\nb"))

        assertTrue(RemoteImageHeaders.forUrl("https://cdn.example/none.jpg").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("https://site.example/other").isEmpty())
        assertEquals(1 to 0, RemoteImageHeaders.sizeForTesting())
    }

    @Test
    fun malformedOrBlankUrlsAreIgnoredSafely() {
        val headers = mapOf("User-Agent" to "ua")
        val tooLong = "https://cdn.example/" + "a".repeat(RemoteImageHeaders.MAX_URL_LENGTH)

        RemoteImageHeaders.remember(null, headers)
        RemoteImageHeaders.remember("", headers)
        RemoteImageHeaders.remember("   ", headers)
        RemoteImageHeaders.remember("https://cdn.example/image with space.jpg", headers)
        RemoteImageHeaders.remember("not a url", headers)
        RemoteImageHeaders.remember("https://bad\r\n.example/image.jpg", headers)
        RemoteImageHeaders.remember(tooLong, headers)
        RemoteImageHeaders.rememberHost(null, headers)
        RemoteImageHeaders.rememberHost("https://cdn.example/image with space.jpg", headers)
        RemoteImageHeaders.rememberHost(tooLong, headers)

        assertTrue(RemoteImageHeaders.forUrl(null).isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("   ").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("https://cdn.example/image with space.jpg").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl("not a url").isEmpty())
        assertTrue(RemoteImageHeaders.forUrl(tooLong).isEmpty())
        assertEquals(0 to 0, RemoteImageHeaders.sizeForTesting())
    }

    @Test
    fun urlCapacityEvictsLeastRecentlyUsedEntries() {
        for (i in 0 until RemoteImageHeaders.MAX_URL_ENTRIES) {
            RemoteImageHeaders.remember("https://cdn.example/$i.jpg", mapOf("X-Index" to "$i"))
        }
        assertEquals(
            RemoteImageHeaders.MAX_URL_ENTRIES to 0,
            RemoteImageHeaders.sizeForTesting(),
        )

        // Touch the oldest entry so its neighbor becomes the eviction target.
        assertEquals(
            "0",
            RemoteImageHeaders.forUrl("https://cdn.example/0.jpg")["X-Index"],
        )
        RemoteImageHeaders.remember("https://cdn.example/new.jpg", mapOf("X-Index" to "new"))

        assertEquals(
            RemoteImageHeaders.MAX_URL_ENTRIES to 0,
            RemoteImageHeaders.sizeForTesting(),
        )
        assertEquals("0", RemoteImageHeaders.forUrl("https://cdn.example/0.jpg")["X-Index"])
        assertTrue(RemoteImageHeaders.forUrl("https://cdn.example/1.jpg").isEmpty())
        assertEquals(
            "new",
            RemoteImageHeaders.forUrl("https://cdn.example/new.jpg")["X-Index"],
        )

        // Updating an existing URL must not grow the registry.
        RemoteImageHeaders.remember("https://cdn.example/new.jpg", mapOf("X-Index" to "newer"))
        assertEquals(
            RemoteImageHeaders.MAX_URL_ENTRIES to 0,
            RemoteImageHeaders.sizeForTesting(),
        )
        assertEquals(
            "newer",
            RemoteImageHeaders.forUrl("https://cdn.example/new.jpg")["X-Index"],
        )
    }

    @Test
    fun hostCapacityIsBoundedAndEvictsLeastRecentlyUsedEntries() {
        for (i in 0 until RemoteImageHeaders.MAX_HOST_ENTRIES) {
            RemoteImageHeaders.rememberHost("https://host$i.example/a", mapOf("X-Host" to "$i"))
        }
        assertEquals(0 to RemoteImageHeaders.MAX_HOST_ENTRIES, RemoteImageHeaders.sizeForTesting())

        assertEquals(
            "0",
            RemoteImageHeaders.forUrl("https://host0.example/a")["X-Host"],
        )
        RemoteImageHeaders.rememberHost("https://extra.example/a", mapOf("X-Host" to "extra"))

        assertEquals(0 to RemoteImageHeaders.MAX_HOST_ENTRIES, RemoteImageHeaders.sizeForTesting())
        assertTrue(RemoteImageHeaders.forUrl("https://host1.example/a").isEmpty())
        assertEquals(
            "0",
            RemoteImageHeaders.forUrl("https://host0.example/a")["X-Host"],
        )
        assertEquals(
            "extra",
            RemoteImageHeaders.forUrl("https://extra.example/a")["X-Host"],
        )
    }

    @Test
    fun expiredEntriesAreNotReturnedAndAreRemovedOnLookup() {
        RemoteImageHeaders.rememberHost("https://site.example/chapter/1", mapOf("X-Host" to "host"))
        RemoteImageHeaders.remember("https://site.example/image.jpg", mapOf("X-Url" to "url"))

        RemoteImageHeaders.setNowForTesting(NOW + RemoteImageHeaders.TTL_MS - 1)
        assertEquals(
            mapOf("X-Host" to "host", "X-Url" to "url"),
            RemoteImageHeaders.forUrl("https://site.example/image.jpg"),
        )

        RemoteImageHeaders.setNowForTesting(NOW + RemoteImageHeaders.TTL_MS)
        assertTrue(RemoteImageHeaders.forUrl("https://site.example/image.jpg").isEmpty())
        assertEquals(0 to 0, RemoteImageHeaders.sizeForTesting())
    }

    @Test
    fun writesPurgeExpiredEntriesFromBothCaches() {
        RemoteImageHeaders.rememberHost("https://site.example/a", mapOf("X-Host" to "host"))
        RemoteImageHeaders.remember("https://site.example/a.jpg", mapOf("X-Url" to "url"))
        RemoteImageHeaders.remember("https://site.example/b.jpg", mapOf("X-Url" to "url"))

        RemoteImageHeaders.setNowForTesting(NOW + RemoteImageHeaders.TTL_MS + 1)
        RemoteImageHeaders.remember("https://site.example/fresh.jpg", mapOf("X-Url" to "fresh"))

        assertEquals(1 to 0, RemoteImageHeaders.sizeForTesting())
        assertEquals(
            mapOf("X-Url" to "fresh"),
            RemoteImageHeaders.forUrl("https://site.example/fresh.jpg"),
        )
        assertTrue(RemoteImageHeaders.forUrl("https://site.example/a.jpg").isEmpty())
    }

    @Test
    fun clearDropsAllEntries() {
        RemoteImageHeaders.rememberHost("https://site.example/a", mapOf("X-Host" to "host"))
        RemoteImageHeaders.remember("https://site.example/a.jpg", mapOf("X-Url" to "url"))
        assertEquals(1 to 1, RemoteImageHeaders.sizeForTesting())

        RemoteImageHeaders.clear()

        assertEquals(0 to 0, RemoteImageHeaders.sizeForTesting())
        assertTrue(RemoteImageHeaders.forUrl("https://site.example/a.jpg").isEmpty())
    }

    @Test
    fun repeatedWritesStayWithinCapacity() {
        val urlKeys = RemoteImageHeaders.MAX_URL_ENTRIES * 2
        val hostKeys = RemoteImageHeaders.MAX_HOST_ENTRIES * 2
        repeat(RemoteImageHeaders.MAX_URL_ENTRIES * 3) { i ->
            RemoteImageHeaders.remember(
                "https://cdn.example/${i % urlKeys}.jpg",
                mapOf("User-Agent" to "ua", "Referer" to "https://site.example/$i"),
            )
            RemoteImageHeaders.rememberHost(
                "https://host${i % hostKeys}.example/chapter/$i",
                mapOf("User-Agent" to "ua"),
            )
            val (urls, hosts) = RemoteImageHeaders.sizeForTesting()
            assertTrue(urls <= RemoteImageHeaders.MAX_URL_ENTRIES)
            assertTrue(hosts <= RemoteImageHeaders.MAX_HOST_ENTRIES)
        }

        assertEquals(
            RemoteImageHeaders.MAX_URL_ENTRIES to RemoteImageHeaders.MAX_HOST_ENTRIES,
            RemoteImageHeaders.sizeForTesting(),
        )
    }

    private companion object {
        const val NOW = 1_000_000L
    }
}
