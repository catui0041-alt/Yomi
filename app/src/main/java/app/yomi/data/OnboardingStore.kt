package app.yomi.data

import android.content.Context

/**
 * Whether the welcome screen has been seen. Kept out of Room because it is not
 * library data and must survive an empty database.
 */
class OnboardingStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isComplete(): Boolean = prefs.getBoolean(KEY_COMPLETE, false)

    fun complete() {
        prefs.edit().putBoolean(KEY_COMPLETE, true).apply()
    }

    fun reset() {
        prefs.edit().putBoolean(KEY_COMPLETE, false).apply()
    }

    private companion object {
        const val FILE = "welcome"
        const val KEY_COMPLETE = "complete_v1"
    }
}
