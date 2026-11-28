package io.github.ekkus93.wavelink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { WaveLinkTheme { FoundationScreen() } }
    }
}

// Provisional local colors; Agent 3 owns the canonical generated theme.
@Composable
private fun WaveLinkTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFA78BFA), onPrimary = Color(0xFF20153B),
        secondary = Color(0xFF2DD4BF), onSecondary = Color(0xFF003731),
        background = Color(0xFF0B0E17), surface = Color(0xFF151A28),
        onSurface = Color(0xFFF1F3FA), onBackground = Color(0xFFF1F3FA),
        onSurfaceVariant = Color(0xFF9CA8BF)
    ) else lightColorScheme(
        primary = Color(0xFF6944C1), onPrimary = Color.White,
        secondary = Color(0xFF087F72), onSecondary = Color.White,
        background = Color(0xFFF7F7FC), surface = Color.White,
        onSurface = Color(0xFF151A28), onBackground = Color(0xFF151A28)
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun FoundationScreen() {
    Scaffold { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text("WaveLink", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Your sound. Untethered.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Development build", style = MaterialTheme.typography.titleLarge)
                    Text("Disconnected")
                    Text("Bluetooth listening and audio playback are not yet enabled.")
                }
            }
        }
    }
}
