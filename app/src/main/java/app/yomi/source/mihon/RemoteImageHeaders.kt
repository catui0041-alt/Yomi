package app.yomi.source.mihon

import java.net.URI

/**
 * HTTP headers extension images need, keyed by URL.
 *
 * Extension sources often refuse an image request without their own User-Agent
 * or Referer. The extension's `imageRequest(page)` already builds exactly those
 * headers, so the adapter records them here and the reader/cover image request
 * replays them through Coil. Nothing is persisted: after a restart the adapter
 * asks the extension again on the next listing.
 *
 * The registry is a bounded, expiring in-memory cache. Entries are dropped
 * after [TTL_MS] and evicted least-recently-used past [MAX_URL_ENTRIES] URLs
 * or [MAX_HOST_ENTRIES] hosts, so sessions on long-running devices cannot grow
 * without limit or replay stale cookies forever.
 */
object RemoteImageHeaders {

    internal const val MAX_URL_ENTRIES = 512
    internal const val MAX_HOST_ENTRIES = 128
    internal const val TTL_MS = 30 * 60 * 1000L
    internal const val MAX_URL_LENGTH = 8192
    internal const val MAX_HOST_LENGTH = 255
    internal const val MAX_HEADERS = 32
    internal const val MAX_NAME_LENGTH = 128
    internal const val MAX_VALUE_LENGTH = 4096

    private data class Entry(val headers: Map<String, String>, val storedAt: Long)

    private val lock = Any()

    // Access-order maps: get() moves an entry to the most-recent end, so the
    // eldest entry is always the least recently used one.
    private val perUrl = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val perHost = LinkedHashMap<String, Entry>(16, 0.75f, true)

    // Tests pin this to a fake monotonic millisecond clock.
    private var fakeNowMs: Long? = null

    fun remember(url: String?, headers: Map<String, String>) {
        if (url == null || parseUrl(url) == null) return
        val clean = sanitizeHeaders(headers)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val now = now()
            purgeExpired(now)
            putBounded(perUrl, url, clean, now, MAX_URL_ENTRIES)
        }
    }

    fun rememberHost(url: String?, headers: Map<String, String>) {
        if (url == null) return
        val host = parseUrl(url)?.host?.takeIf(::validHost) ?: return
        val clean = sanitizeHeaders(headers)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val now = now()
            purgeExpired(now)
            putBounded(perHost, host, clean, now, MAX_HOST_ENTRIES)
        }
    }

    fun forUrl(url: String?): Map<String, String> {
        if (url == null) return emptyMap()
        val host = parseUrl(url)?.host?.takeIf(::validHost)
        synchronized(lock) {
            val now = now()
            val hostHeaders = host?.let { liveHeaders(perHost, it, now) }
            val urlHeaders = liveHeaders(perUrl, url, now)
            return buildMap {
                if (hostHeaders != null) putAll(hostHeaders)
                if (urlHeaders != null) putAll(urlHeaders)
            }
        }
    }

    /**
     * java.net.URI instead of android.net.Uri so the exact merge and header
     * replay rules stay testable on the JVM, without a device or Robolectric.
     */
    private fun parseUrl(url: String): URI? {
        if (url.isBlank() || url.length > MAX_URL_LENGTH) return null
        if (url.any(::isControl)) return null
        return runCatching { URI(url) }.getOrNull()
    }

    private fun validHost(host: String): Boolean =
        host.isNotBlank() && host.length <= MAX_HOST_LENGTH && host.none(::isControl)

    private fun sanitizeHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val clean = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            if (clean.size >= MAX_HEADERS) break
            if (name.isEmpty() || name.length > MAX_NAME_LENGTH || !isToken(name)) continue
            if (value.isBlank() || value.length > MAX_VALUE_LENGTH) continue
            if (value.any(::isControl)) continue
            clean[name] = value
        }
        return clean
    }

    // RFC 7230 token characters; header names cannot contain whitespace,
    // separators or control characters such as CR/LF.
    private fun isToken(name: String): Boolean = name.all { c ->
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' ||
            c in "!#\$%&'*+-.^_`|~"
    }

    private fun isControl(c: Char): Boolean = c < ' ' || c in '\u007F'..'\u009F'

    private fun now(): Long = fakeNowMs ?: (System.nanoTime() / 1_000_000L)

    private fun isExpired(entry: Entry, now: Long): Boolean = now - entry.storedAt >= TTL_MS

    private fun liveHeaders(
        map: LinkedHashMap<String, Entry>,
        key: String,
        now: Long,
    ): Map<String, String>? {
        val entry = map[key] ?: return null
        if (!isExpired(entry, now)) return entry.headers
        map.remove(key)
        return null
    }

    private fun purgeExpired(now: Long) {
        purgeExpired(perUrl, now)
        purgeExpired(perHost, now)
    }

    private fun purgeExpired(map: LinkedHashMap<String, Entry>, now: Long) {
        val iterator = map.entries.iterator()
        while (iterator.hasNext()) {
            if (isExpired(iterator.next().value, now)) iterator.remove()
        }
    }

    private fun putBounded(
        map: LinkedHashMap<String, Entry>,
        key: String,
        headers: Map<String, String>,
        now: Long,
        capacity: Int,
    ) {
        map[key] = Entry(headers, now)
        while (map.size > capacity) {
            val iterator = map.entries.iterator()
            if (!iterator.hasNext()) break
            iterator.next()
            iterator.remove()
        }
    }

    /** Only for tests; the registry is process-local and rebuilds itself. */
    fun clear() {
        synchronized(lock) {
            perUrl.clear()
            perHost.clear()
            fakeNowMs = null
        }
    }

    internal fun resetForTesting(nowMs: Long? = null) {
        synchronized(lock) {
            perUrl.clear()
            perHost.clear()
            fakeNowMs = nowMs
        }
    }

    internal fun setNowForTesting(nowMs: Long) {
        synchronized(lock) {
            fakeNowMs = nowMs
        }
    }

    /** URL entries to host entries. */
    internal fun sizeForTesting(): Pair<Int, Int> = synchronized(lock) {
        perUrl.size to perHost.size
    }
}
