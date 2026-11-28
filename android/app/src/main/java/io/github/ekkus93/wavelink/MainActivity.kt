package io.github.ekkus93.wavelink

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ekkus93.wavelink.transport.ProbeStatus
import io.github.ekkus93.wavelink.transport.SecureRfcommProbe

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf(ProbeStatus(false, "Disconnected"))
    private var permissionAction: (() -> Unit)? = null
    private lateinit var probe: SecureRfcommProbe
    private val nearbyPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val action = permissionAction
        permissionAction = null
        if (result.values.all { it } && result.isNotEmpty()) action?.invoke()
        else status = ProbeStatus(false, "Nearby Devices permission denied — grant in app settings")
    }
    private val discoverability = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode > 0) {
            status = ProbeStatus(false, "Discoverable temporarily · start listening to accept a probe")
        } else {
            status = ProbeStatus(false, "Discoverability not enabled")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        probe = SecureRfcommProbe(this) { status = it }
        enableEdgeToEdge()
        setContent {
            WaveLinkTheme {
                FoundationScreen(
                    status = status,
                    onListen = { withPermission(Manifest.permission.BLUETOOTH_CONNECT) { probe.start() } },
                    onStop = { probe.stop() },
                    onDiscover = {
                        withPermission(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) {
                            requestDiscoverability()
                        }
                    },
                    onSettings = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                )
            }
        }
    }

    private fun withPermission(vararg permissions: String, action: () -> Unit) {
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) action()
        else if (permissionAction == null) {
            permissionAction = action
            nearbyPermission.launch(missing.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestDiscoverability() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            status = ProbeStatus(false, "Nearby Devices permission required")
            return
        }
        try {
            val adapter = getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) {
                status = ProbeStatus(false, "Enable Bluetooth in system settings first")
                return
            }
            discoverability.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            })
        } catch (_: SecurityException) {
            status = ProbeStatus(false, "Discoverability permission unavailable")
        } catch (_: android.content.ActivityNotFoundException) {
            status = ProbeStatus(false, "Discoverability is unavailable on this device")
        }
    }

    override fun onStop() {
        super.onStop()
        probe.stop() // Deliberately foreground-only until the production service exists.
    }

    override fun onDestroy() {
        probe.close()
        super.onDestroy()
    }
}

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
private fun FoundationScreen(
    status: ProbeStatus,
    onListen: () -> Unit,
    onStop: () -> Unit,
    onDiscover: () -> Unit,
    onSettings: () -> Unit
) {
    Scaffold { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text("WaveLink", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Your sound. Untethered.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Bluetooth feasibility probe", style = MaterialTheme.typography.titleLarge)
                    Text(status.message)
                    Text("Development only. No audio or application data is accepted. Listening ends when you leave this screen.")
                    if (status.active) Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop listening") }
                    else Button(onClick = onListen, modifier = Modifier.fillMaxWidth()) { Text("Start listening") }
                    OutlinedButton(onClick = onDiscover, enabled = !status.active, modifier = Modifier.fillMaxWidth()) {
                        Text("Make discoverable (2 minutes)")
                    }
                    OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("Bluetooth settings") }
                }
            }
        }
    }
}
