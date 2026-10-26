package app.yomi.download

import app.yomi.source.mihon.RemoteImageHeaders
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pages over plain HTTP, with the headers the source recorded for them.
 *
 * `HttpURLConnection` rather than a new HTTP client: the app already ships one
 * inside Coil and the extension runtime, but neither is exposed to this module,
 * and downloading a picture does not justify a third. It follows redirects, and
 * extension pages that need a Referer or a Cookie get them from
 * [RemoteImageHeaders], exactly like the reader's image requests.
 */
class HttpPageFetcher : PageFetcher {

    override suspend fun fetch(url: String): ByteArray = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            RemoteImageHeaders.forUrl(url).forEach { (name, value) ->
                setRequestProperty(name, value)
            }
        }

        try {
            val status = connection.responseCode
            if (status !in 200..299) error("HTTP $status")

            // Read with a ceiling. A source that streams an endless response
            // must not be able to fill the phone through this code path.
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_PAGE_BYTES) error("page larger than the limit")
                    buffer.write(chunk, 0, read)
                }
            }
            buffer.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 30_000

        /** Some hosts answer 403 to an empty agent; this one identifies nobody. */
        const val USER_AGENT = "Mozilla/5.0 (Android) Yomi/0.7"

        /** Generous for a scanned page, small enough to bound a broken source. */
        const val MAX_PAGE_BYTES = 40L * 1024 * 1024
    }
}
