package app.yomi.compat

import android.app.Application

class CompatApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CompatHost.install(this)
        getExternalFilesDir("extensions")?.mkdirs()
        // This is the cold-start path. A new instrumentation process runs this
        // again, which is how the restart test proves that enabled extensions
        // are reconstructed from persisted state.
        CompatHost.registry.reloadAll()
    }
}
