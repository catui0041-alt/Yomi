package app.yomi.extensions

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.TypeReference
import java.lang.reflect.Type

/**
 * The launch surface for the TachiyomiX 1.6 API.
 *
 * Extensions are compiled against this exact class shape: they call into these
 * stubs, resolve `NetworkHelper`, `Json` and `ProtoBuf` through Injekt at
 * construction time, and expect the network helper to be ready before any
 * source is instantiated. That is why every binding below is registered in one
 * place instead of lazily from the UI.
 *
 * Nothing from `eu.kanade.tachiyomi.*` may leave this module's boundary except
 * through [ExtensionManager], which returns plain [eu.kanade.tachiyomi.source.Source]
 * objects for the app adapter to translate.
 */
object MihonHost {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
    }

    val proto: ProtoBuf by lazy { ProtoBuf { } }

    lateinit var application: Application
        private set

    lateinit var network: NetworkHelper
        private set

    private var installed = false

    @Synchronized
    fun install(app: Application) {
        if (installed) return

        val net = NetworkHelper(app)

        Injekt.addSingleton(SimpleTypeReference(Application::class.java), app)
        Injekt.addSingleton(SimpleTypeReference(Context::class.java), app)
        Injekt.addSingleton(SimpleTypeReference(Json::class.java), json)
        Injekt.addSingleton(SimpleTypeReference(ProtoBuf::class.java), proto)
        Injekt.addSingleton(SimpleTypeReference(NetworkHelper::class.java), net)
        Injekt.addSingleton(SimpleTypeReference(okhttp3.OkHttpClient::class.java), net.client)

        application = app
        network = net
        installed = true
    }
}

private class SimpleTypeReference<T : Any>(private val raw: Class<T>) : TypeReference<T> {
    override val type: Type
        get() = raw
}
