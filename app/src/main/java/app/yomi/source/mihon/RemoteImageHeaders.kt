package app.yomi.source.mihon

import android.net.Uri
import java.util.concurrent.ConcurrentHashMap

/**
 * HTTP headers extension images need, keyed by URL.
 *
 * Extension sources often refuse an image request without their own User-Agent
 * or Referer. The extension's `imageRequest(page)` already builds exactly those
 * headers, so the adapter records them here and the reader/cover image request
 * replays them through Coil. Nothing is persisted: after a restart the adapter
 * asks the extension again on the next listing.
 */
object RemoteImageHeaders {

    private val perUrl = ConcurrentHashMap<String, Map<String, String>>()
    private val perHost = ConcurrentHashMap<String, Map<String, String>>()

    fun remember(url: String?, headers: Map<String, String>) {
        if (url.isNullOrBlank() || headers.isEmpty()) return
        perUrl[url] = headers
    }

    fun rememberHost(url: String?, headers: Map<String, String>) {
        if (url.isNullOrBlank() || headers.isEmpty()) return
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return
        perHost[host] = headers
    }

    fun forUrl(url: String?): Map<String, String> {
        if (url.isNullOrBlank()) return emptyMap()
        val host = runCatching { Uri.parse(url).host }.getOrNull()
        return buildMap {
            if (host != null) putAll(perHost[host].orEmpty())
            putAll(perUrl[url].orEmpty())
        }
    }

    /** Only for tests; the registry is process-local and rebuilds itself. */
    fun clear() {
        perUrl.clear()
        perHost.clear()
    }
}
