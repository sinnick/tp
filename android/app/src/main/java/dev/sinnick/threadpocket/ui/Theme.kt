package dev.sinnick.threadpocket.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(
    primary = Color(0xFF1A6FB0), secondary = Color(0xFF52606D),
    background = Color(0xFFFAF9F7), surface = Color(0xFFFAF9F7),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8CC8FF), secondary = Color(0xFFB9C7D4),
    background = Color(0xFF111315), surface = Color(0xFF111315),
)

@Composable
fun ThreadPocketTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private val ES = java.util.Locale.forLanguageTag("es-AR")

/** String.format with Argentine separators (12.345). */
fun String.es(vararg args: Any?): String = String.format(ES, this, *args)
