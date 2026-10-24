package app.yomi.source.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which folder the local source reads: the app's private shelf by default, or a
 * folder the user picked through the system picker.
 *
 * Only the tree URI is stored. The permission itself lives with the system, and
 * [SafShelf] refuses to read when it has been revoked — falling back silently to
 * the private shelf would make the library look empty for no reason.
 */
class ShelfLocation(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _tree = MutableStateFlow(prefs.getString(KEY_TREE, null))
    val tree: StateFlow<String?> = _tree.asStateFlow()

    fun useTree(uri: Uri) {
        prefs.edit().putString(KEY_TREE, uri.toString()).apply()
        _tree.value = uri.toString()
    }

    fun clear() {
        prefs.edit().remove(KEY_TREE).apply()
        _tree.value = null
    }

    private companion object {
        const val FILE = "shelf_location"
        const val KEY_TREE = "tree"
    }
}
