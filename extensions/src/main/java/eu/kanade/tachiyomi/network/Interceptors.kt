package eu.kanade.tachiyomi.network

import app.yomi.extensions.MihonHost
import okhttp3.Interceptor
import okhttp3.Response

class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}

class UserAgentInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header("User-Agent") != null) {
            return chain.proceed(request)
        }
        return chain.proceed(
            request.newBuilder()
                .header("User-Agent", MihonHost.USER_AGENT)
                .build(),
        )
    }
}

/**
 * Deliberately passive. The compatibility gate records the real HTTP status
 * instead of pretending to solve a challenge that no sample needs.
 */
class CloudflareInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}
