package app.yomi

import android.app.Application

class YomiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
