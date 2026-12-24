package app.yomi.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Device appearance, independent of library data and the reader's page background. */
enum class AppAppearance { Dark, Light, System }

class AppearanceSettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("appearance_settings", Context.MODE_PRIVATE)
    private val saved = prefs.getString("appearance", null)
    private val _appearance = MutableStateFlow(
        AppAppearance.entries.firstOrNull { it.name == saved } ?: AppAppearance.Dark,
    )
    val appearance: StateFlow<AppAppearance> = _appearance.asStateFlow()

    fun select(appearance: AppAppearance) {
        if (appearance == _appearance.value) return
        prefs.edit().putString("appearance", appearance.name).apply()
        _appearance.value = appearance
    }
}
