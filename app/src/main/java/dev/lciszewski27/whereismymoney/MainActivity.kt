package dev.lciszewski27.whereismymoney

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lciszewski27.whereismymoney.ui.navigation.AppNavHost
import dev.lciszewski27.whereismymoney.ui.settings.ColorPreset
import dev.lciszewski27.whereismymoney.ui.theme.WhereIsMyMoneyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as WhereIsMyMoneyApp

        setContent {
            val dynamicColorEnabled by app.preferences.dynamicColorEnabled.collectAsStateWithLifecycle(initialValue = true)
            val darkThemeMode by app.preferences.darkThemeEnabled.collectAsStateWithLifecycle(initialValue = "auto")
            val amoledMode by app.preferences.amoledModeEnabled.collectAsStateWithLifecycle(initialValue = false)
            val animationsEnabled by app.preferences.animationsEnabled.collectAsStateWithLifecycle(initialValue = true)
            val colorPresetStr by app.preferences.colorPreset.collectAsStateWithLifecycle(initialValue = "DEFAULT")
            val appFontStr by app.preferences.appFont.collectAsStateWithLifecycle(initialValue = "quicksand")
            val colorPreset = try { ColorPreset.valueOf(colorPresetStr) } catch (e: Exception) { ColorPreset.DEFAULT }
            val useSystemFont = appFontStr == "system"

            val isDarkTheme = when (darkThemeMode) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            WhereIsMyMoneyTheme(
                darkTheme = isDarkTheme,
                dynamicColor = dynamicColorEnabled,
                amoledMode = amoledMode,
                animationsEnabled = animationsEnabled,
                colorPreset = colorPreset,
                useSystemFont = useSystemFont
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavHost()
                }
            }
        }
    }
}