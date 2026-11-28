package io.github.ekkus93.wavelink

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ekkus93.wavelink.security.PeerRegistryRuntime
import io.github.ekkus93.wavelink.service.BridgeRuntime
import io.github.ekkus93.wavelink.service.WaveLinkService
import io.github.ekkus93.wavelink.ui.BondedComputer
import io.github.ekkus93.wavelink.ui.WaveLinkScreen
import io.github.ekkus93.wavelink.ui.theme.WaveLinkTheme

class MainActivity : ComponentActivity() {
    private var notice by mutableStateOf("")
    private var themeMode by mutableStateOf("System")
    private var computers by mutableStateOf<List<BondedComputer>>(emptyList())
    private var hasNearby by mutableStateOf(false)
    private enum class PermissionAction(vararg val permissions: String) {
        START(Manifest.permission.BLUETOOTH_CONNECT),
        DISCOVER(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_ADVERTISE),
        REFRESH(Manifest.permission.BLUETOOTH_CONNECT)
    }
    private var permissionAction: PermissionAction? = null
    private val settings by lazy { getSharedPreferences("wavelink_ui", MODE_PRIVATE) }

    private val nearby = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val action = permissionAction
        permissionAction = null
        refreshDevices()
        if (action == null) return@registerForActivityResult
        if (result.isNotEmpty() && action.permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED })
            execute(action)
        else notice = "Nearby Devices permission denied. Grant access in app settings."
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notice = if (granted) "Notifications enabled" else "Notifications denied; the foreground service still requires Android system visibility."
    }
    private val discoverability = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        notice = if (result.resultCode > 0) "Discoverable temporarily. Pair from the Linux computer."
            else "Discoverability not enabled."
        refreshDevices()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notice=savedInstanceState?.getString("notice").orEmpty()
        permissionAction=savedInstanceState?.getString("permissionAction")?.let { name ->
            PermissionAction.entries.firstOrNull { it.name == name }
        }
        themeMode = settings.getString("theme", "System")?.takeIf { it in setOf("System","Dark","Light") } ?: "System"
        if (!BridgeRuntime.state.host.active) {
            val audio = getSharedPreferences("wavelink_audio", MODE_PRIVATE)
            BridgeRuntime.update(BridgeRuntime.state.copy(volume=audio.getFloat("volume",1f).takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 1f,muted=audio.getBoolean("muted",false)))
        }
        enableEdgeToEdge()
        refreshDevices()
        setContent {
            val dark = when (themeMode) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
            WaveLinkTheme(dark=dark) {
                WaveLinkScreen(
                    state=BridgeRuntime.state, benchAvailable=BuildConfig.DEBUG, notice=notice,
                    computers=computers, nearbyGranted=hasNearby, theme=themeMode,
                    onStart={ withPermissions(PermissionAction.START) },
                    onStop={ command(WaveLinkService.STOP) },
                    onDiscover={ withPermissions(PermissionAction.DISCOVER) },
                    onBluetoothSettings={ startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    onAppSettings={ startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:"+packageName))) },
                    onApprove={ id, accepted -> command(if(accepted) WaveLinkService.APPROVE else WaveLinkService.DENY) { putExtra(WaveLinkService.APPROVAL_ID,id) } },
                    onVolume={ value -> command(WaveLinkService.VOLUME) { putExtra(WaveLinkService.VALUE,value) } },
                    onMute={ command(WaveLinkService.MUTE) },
                    onTheme={ mode -> themeMode=mode; settings.edit().putString("theme",mode).apply() },
                    onNotifications={
                        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else notice = "Notifications are controlled in Android settings."
                    },
                    onRefreshDevices={ withPermissions(PermissionAction.REFRESH) },
                    onCopyDiagnostics={ copyDiagnostics() },
                    trusted=PeerRegistryRuntime.state,
                    onRenameTrusted={ id,label -> PeerRegistryRuntime.rename(this,id,label) },
                    onForgetTrusted={ id -> PeerRegistryRuntime.forget(this,id) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDevices()
        PeerRegistryRuntime.refresh(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("notice",notice)
        outState.putString("permissionAction",permissionAction?.name)
        super.onSaveInstanceState(outState)
    }

    private fun withPermissions(action: PermissionAction) {
        val missing = action.permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) execute(action)
        else if (permissionAction == null) {
            permissionAction = action
            try { nearby.launch(missing.toTypedArray()) }
            catch (_: IllegalStateException) {
                permissionAction=null
                notice="Permission request unavailable. Please try again."
            }
        }
    }

    private fun execute(action: PermissionAction) {
        when(action) {
            PermissionAction.START -> startBench()
            PermissionAction.DISCOVER -> makeDiscoverable()
            PermissionAction.REFRESH -> refreshDevices()
        }
    }

    private fun startBench() {
        if (!BuildConfig.DEBUG || BridgeRuntime.state.host.active) return
        try {
            startForegroundService(Intent(this,WaveLinkService::class.java).setAction(WaveLinkService.START)
                .putExtra(WaveLinkService.BENCH_CONFIRMED,true))
            notice = ""
        } catch (_: Exception) { notice = "Unable to start foreground listener." }
    }
    private fun command(action: String, extras: Intent.() -> Unit = {}) {
        try { startService(Intent(this,WaveLinkService::class.java).setAction(action).apply(extras)) }
        catch (_: Exception) { notice = "WaveLink service is unavailable." }
    }

    @SuppressLint("MissingPermission")
    private fun makeDiscoverable() {
        try {
            val adapter = getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) {
                notice = "Enable Bluetooth in system settings first."
                return
            }
            discoverability.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120)
            })
        } catch (_: Exception) { notice = "Android discoverability is unavailable." }
    }
    @SuppressLint("MissingPermission")
    private fun refreshDevices() {
        hasNearby = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        computers = if (!hasNearby) emptyList() else try {
            getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().map {
                BondedComputer(it.name?.filter { c -> !c.isISOControl() }?.take(64)?.ifBlank { "Paired device" } ?: "Paired device",it.address.takeLast(5))
            }.sortedBy { it.name }
        } catch (_: SecurityException) { emptyList() }
    }

    private fun copyDiagnostics() {
        val state = BridgeRuntime.state
        val stats = state.stats
        val report = buildString {
            appendLine("WaveLink ${BuildConfig.VERSION_NAME}")
            appendLine("Android API ${Build.VERSION.SDK_INT}")
            appendLine("Stage: ${state.host.stage}")
            appendLine("Nearby Devices: $hasNearby")
            appendLine("Local test mode: ${BuildConfig.DEBUG}")
            appendLine("Buffer: ${stats?.bufferedMs ?: "unavailable"} ms")
            appendLine("Underruns: ${stats?.underruns ?: "unavailable"}")
            appendLine("Dropped frames: ${stats?.droppedFrames ?: "unavailable"}")
            appendLine("Rendered samples/channel: ${stats?.renderedSamples ?: "unavailable"}")
            appendLine("Route: ${stats?.route ?: "unknown"}")
            appendLine("Focus: ${stats?.focusState ?: "unavailable"}")
            appendLine("Negotiated bitrate (bit/s): ${state.config?.bitrateBps ?: "unavailable"}")
            appendLine("Frame duration (ms): ${state.config?.frameMs ?: "unavailable"}")
            appendLine("Round trip (ms): ${stats?.roundTripMs ?: "unavailable"}")
            appendLine("Last error: ${state.lastError ?: "none"}")
            appendLine("No device names, addresses, audio or credentials included.")
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("WaveLink diagnostics",report))
        notice = "Sanitized diagnostics copied."
    }
}
