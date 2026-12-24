package app.yomi

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.view.WindowCompat
import app.yomi.data.AppAppearance
import app.yomi.design.LocalImageHeaders
import app.yomi.design.LocalMotionScale
import app.yomi.design.YomiTheme
import app.yomi.design.systemMotionScale
import app.yomi.source.mihon.RemoteImageHeaders
import app.yomi.ui.YomiRoot

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setContent {
            val appearance by Graph.appearanceSettings.appearance.collectAsState()
            val darkTheme = when (appearance) {
                AppAppearance.Dark -> true
                AppAppearance.Light -> false
                AppAppearance.System -> isSystemInDarkTheme()
            }
            // One read of the system animation preference, provided to every
            // animated component. Zero means the app does not animate at all.
            val motionScale = remember { systemMotionScale(this) }
            CompositionLocalProvider(
                LocalMotionScale provides motionScale,
                LocalImageHeaders provides { url -> RemoteImageHeaders.forUrl(url) },
            ) {
                YomiTheme(darkTheme = darkTheme) {
                    Surface(
                        modifier = Modifier.fillMaxSize().testTag("app-surface"),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        YomiRoot(darkTheme = darkTheme, onSystemBarTheme = ::updateSystemBars)
                    }
                }
            }
        }
    }

    private fun updateSystemBars(darkSurface: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkSurface
            isAppearanceLightNavigationBars = !darkSurface
        }
    }
}
