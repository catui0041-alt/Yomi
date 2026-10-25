package eu.kanade.tachiyomi.network

import android.content.Context
import app.yomi.extensions.MihonHost
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Host-side network implementation used by the TachiyomiX API surface.
 *
 * The extension's generated client code looks for interceptors by simple name
 * and then adds OkHttp's CompressionInterceptor itself. Keep this list free of
 * IgnoreGzipInterceptor/BrotliInterceptor so that check keeps working.
 */
class NetworkHelper(@Suppress("UNUSED_PARAMETER") context: Context) {
    fun defaultUserAgentProvider(): String = MihonHost.USER_AGENT

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(MemoryCookieJar())
        .addInterceptor(UncaughtExceptionInterceptor())
        .addInterceptor(UserAgentInterceptor())
        .addInterceptor(CloudflareInterceptor())
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private class MemoryCookieJar : CookieJar {
    private val cookies = mutableMapOf<String, MutableList<Cookie>>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val hostCookies = this.cookies.getOrPut(url.host) { mutableListOf() }
        cookies.forEach { cookie ->
            hostCookies.removeAll { it.name == cookie.name && it.path == cookie.path }
            hostCookies.add(cookie)
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val hostCookies = cookies[url.host] ?: return emptyList()
        hostCookies.removeAll { it.expiresAt < System.currentTimeMillis() }
        return hostCookies.filter { it.matches(url) }
    }
}
