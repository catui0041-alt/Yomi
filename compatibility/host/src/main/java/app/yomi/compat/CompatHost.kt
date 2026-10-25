package app.yomi.compat

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.TypeReference
import java.lang.reflect.Type

object CompatHost {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    lateinit var application: Application
        private set

    lateinit var network: NetworkHelper
        private set

    lateinit var registry: ExtensionRegistry
        private set

    private var installed = false

    @Synchronized
    fun install(app: Application) {
        if (installed) return

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
        val proto = ProtoBuf { }
        val net = NetworkHelper(app)

        Injekt.addSingleton(SimpleTypeReference(Application::class.java), app)
        Injekt.addSingleton(SimpleTypeReference(Context::class.java), app)
        Injekt.addSingleton(SimpleTypeReference(Json::class.java), json)
        Injekt.addSingleton(SimpleTypeReference(ProtoBuf::class.java), proto)
        Injekt.addSingleton(SimpleTypeReference(NetworkHelper::class.java), net)
        Injekt.addSingleton(SimpleTypeReference(okhttp3.OkHttpClient::class.java), net.client)

        application = app
        network = net
        registry = ExtensionRegistry(app)
        installed = true
    }
}

private class SimpleTypeReference<T : Any>(private val raw: Class<T>) : TypeReference<T> {
    override val type: Type
        get() = raw
}
