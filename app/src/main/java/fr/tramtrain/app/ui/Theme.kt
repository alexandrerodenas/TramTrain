package fr.tramtrain.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Green = Color(0xFF1B7F5A)

@Composable
fun TramTrainTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF7FD8B0), secondary = Color(0xFF9CC9B6))
    } else {
        lightColorScheme(primary = Green, secondary = Color(0xFF3E6B5A))
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** Couleurs de statut, lisibles en clair comme en sombre. */
object StatusColors {
    val onTime = Color(0xFF2E7D32)
    val delayed = Color(0xFFE65100)
    val cancelled = Color(0xFFC62828)
}
