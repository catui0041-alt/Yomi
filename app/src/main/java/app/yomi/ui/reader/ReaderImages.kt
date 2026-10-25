package app.yomi.ui.reader

import android.content.Context
import app.yomi.source.mihon.RemoteImageHeaders
import coil.request.ImageRequest

/**
 * One construction path for every reader image.
 *
 * The visible page and the prefetcher must agree on headers and on the memory
 * cache key. Extension pages may demand their source's Referer or Cookie, and a
 * prefetch stored under the plain URL is never found by a page that looks under
 * a retry suffix — so both callers come through here.
 */
internal fun readerImageRequest(
    context: Context,
    url: String,
    retry: Int = 0,
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .apply {
        RemoteImageHeaders.forUrl(url).forEach { (name, value) ->
            addHeader(name, value)
        }
    }
    .memoryCacheKey(readerPageMemoryKey(url, retry))
    .build()

/**
 * Cache key for one page attempt. A retry deliberately uses a new key so Coil
 * does not answer with the failure it cached for the previous attempt.
 */
fun readerPageMemoryKey(url: String, retry: Int = 0): String = "$url#retry=$retry"
