package io.github.ekkus93.wavelink.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ekkus93.wavelink.service.BridgeState
import io.github.ekkus93.wavelink.security.RegistryView
import io.github.ekkus93.wavelink.security.VerifiedPeerIdentity
import kotlin.math.roundToInt

data class BondedComputer(val name: String, val suffix: String)

@Composable
fun WaveLinkScreen(
    state: BridgeState, benchAvailable: Boolean, notice: String,
    computers: List<BondedComputer>, nearbyGranted: Boolean, theme: String,
    onStart: () -> Unit, onStop: () -> Unit, onDiscover: () -> Unit,
    onBluetoothSettings: () -> Unit, onAppSettings: () -> Unit,
    onApprove: (Long, Boolean) -> Unit, onVolume: (Float) -> Unit, onMute: () -> Unit,
    onTheme: (String) -> Unit, onNotifications: () -> Unit, onRefreshDevices: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    trusted: RegistryView = RegistryView(),
    onRenameTrusted: (VerifiedPeerIdentity,String) -> Unit = { _,_ -> },
    onForgetTrusted: (VerifiedPeerIdentity) -> Unit = {}
) {
    var tab by rememberSaveable { mutableStateOf("Home") }
    var showBench by rememberSaveable { mutableStateOf(false) }
    val destinations = listOf("Home","Devices","Settings","Diagnostics")
    Scaffold(bottomBar={
        NavigationBar {
            destinations.forEach { name ->
                NavigationBarItem(selected=tab==name,onClick={tab=name},
                    icon={ NavMark(name) },label={ Text(name, maxLines=1) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=20.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                WaveMark(Modifier.size(52.dp))
                Column {
                    Text("WaveLink",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
                    Text("Your sound. Untethered.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (notice.isNotBlank()) Surface(color=MaterialTheme.colorScheme.secondaryContainer,shape=MaterialTheme.shapes.medium) {
                Text(notice,Modifier.fillMaxWidth().padding(12.dp),color=MaterialTheme.colorScheme.onSecondaryContainer)
            }
            when(tab) {
                "Home" -> {
                    HomeCard(state)
                    state.host.approvalId?.let { id ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                Text("Authorize test computer",style=MaterialTheme.typography.titleLarge)
                                Text("${state.host.peerName}  ·  ••:${state.host.peerSuffix}")
                                Text("Verify the intended computer and its Bluetooth pairing on both devices. This is a local test approval, not a verified production trust relationship.")
                                Button(onClick={onApprove(id,true)},modifier=Modifier.fillMaxWidth()) { Text("Approve this test session") }
                                OutlinedButton(onClick={onApprove(id,false)},modifier=Modifier.fillMaxWidth()) { Text("Deny") }
                            }
                        }
                    }
                    if (state.host.active) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("Local speaker volume",style=MaterialTheme.typography.titleMedium)
                                Text("${if(state.muted) 0 else (state.volume*100).roundToInt()}%",fontFamily=FontFamily.Monospace)
                                Slider(value=state.volume,onValueChange=onVolume,modifier=Modifier.semantics { contentDescription="Local speaker volume" })
                                OutlinedButton(onClick=onMute,modifier=Modifier.fillMaxWidth()) { Text(if(state.muted) "Unmute" else "Mute") }
                                Text("Independent of Linux and Android system media volume.",style=MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(onClick=onStop,enabled=state.host.stage!="stopping",modifier=Modifier.fillMaxWidth()) { Text("Disconnect and stop listening") }
                    } else {
                        Button(onClick={showBench=true},enabled=benchAvailable,modifier=Modifier.fillMaxWidth()) { Text("Start local test listener") }
                        Text(if(benchAvailable) "Development build · controlled hardware testing only." else "Verified production pairing is not ready.",
                            color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick=onDiscover,modifier=Modifier.fillMaxWidth()) { Text("Make discoverable · 2 minutes") }
                    TextButton(onClick=onBluetoothSettings,modifier=Modifier.fillMaxWidth()) { Text("Bluetooth settings") }
                }
                "Devices" -> {
                    TrustedDevices(trusted,onRenameTrusted,onForgetTrusted)
                    HorizontalDivider()
                    Text("Paired devices",style=MaterialTheme.typography.headlineSmall)
                    Text("These are Android Bluetooth bonds, not WaveLink authorization. Every local test session requires separate approval.")
                    if (!nearbyGranted) Button(onClick=onRefreshDevices,modifier=Modifier.fillMaxWidth()) { Text("Grant Nearby Devices") }
                    else if (computers.isEmpty()) Text("No paired devices found.")
                    computers.forEach { computer ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(computer.name,style=MaterialTheme.typography.titleMedium)
                                Text("Address suffix: ${computer.suffix}",fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Button(onClick=onDiscover,modifier=Modifier.fillMaxWidth()) { Text("Make discoverable") }
                    OutlinedButton(onClick=onRefreshDevices,modifier=Modifier.fillMaxWidth()) { Text("Refresh paired devices") }
                    TextButton(onClick=onBluetoothSettings) { Text("Pair or forget devices in Android settings") }
                }
                "Settings" -> {
                    Text("Appearance",style=MaterialTheme.typography.headlineSmall)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            listOf("System","Dark","Light").forEach { mode ->
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    RadioButton(selected=theme==mode,onClick={onTheme(mode)})
                                    Text(mode)
                                }
                            }
                        }
                    }
                    Text("Permissions and playback",style=MaterialTheme.typography.headlineSmall)
                    OutlinedButton(onClick=onNotifications,modifier=Modifier.fillMaxWidth()) { Text("Enable notification controls") }
                    OutlinedButton(onClick=onAppSettings,modifier=Modifier.fillMaxWidth()) { Text("Android app permissions") }
                    Text("The foreground listener keeps running after the screen is closed. Stop it from Home or the notification. Android force-stop ends the listener.")
                    Text("Audio profile is negotiated by the Linux host. Speaker-only Phase 1.")
                }
                else -> {
                    Text("Diagnostics",style=MaterialTheme.typography.headlineSmall)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Metric("Connection",state.host.stage)
                            Metric("Nearby Devices",if(nearbyGranted) "Granted" else "Not granted")
                            Metric("Receiver buffer",state.stats?.let{"${it.bufferedMs} ms"} ?: "Unavailable")
                            Metric("Underruns",state.stats?.underruns?.toString() ?: "Unavailable")
                            Metric("Dropped frames",state.stats?.droppedFrames?.toString() ?: "Unavailable")
                            Metric("Rendered samples / channel",state.stats?.renderedSamples?.toString() ?: "Unavailable")
                            Metric("Route",state.stats?.route ?: "Unknown")
                            Metric("Audio focus",state.stats?.focusState ?: "Unavailable")
                            Metric("Bluetooth round trip",state.stats?.roundTripMs?.let { "$it ms" } ?: "Unavailable")
                            Metric("Last error",state.lastError ?: "None")
                        }
                    }
                    Text("Receiver buffer is not end-to-end acoustic latency. No raw audio is recorded.")
                    Button(onClick=onCopyDiagnostics,modifier=Modifier.fillMaxWidth()) { Text("Copy sanitized diagnostics") }
                }
            }
        }
    }
    if(showBench) AlertDialog(
        onDismissRequest={showBench=false},
        title={Text("Start controlled Bluetooth test?")},
        text={Text("Use only your own trusted PC and phone in a controlled setting. The secure bonded RFCOMM path requires per-session approval, but authenticated first-use verification is not yet proven. Do not use this build as a production speaker in public.")},
        confirmButton={TextButton(onClick={showBench=false;onStart()}){Text("Start test")}},
        dismissButton={TextButton(onClick={showBench=false}){Text("Cancel")}}
    )
}

@Composable
private fun HomeCard(state: BridgeState) {
    val colors=MaterialTheme.colorScheme
    ElevatedCard(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Surface(shape=MaterialTheme.shapes.extraLarge,color=colors.primaryContainer) {
                Text(when(state.host.stage) {
                    "streaming" -> if(state.stats?.focusState in setOf("ducked","lost_transient","lost")) "Suspended" else "Streaming"; "connected" -> "Connected"; "approval" -> "Approval required"
                    "listening" -> "Listening"; "waiting_radio" -> "Bluetooth off"; "reconnecting" -> "Reconnecting"; "stopping" -> "Stopping"; "error" -> "Unavailable"; else -> if(state.host.active) "Connecting" else "Disconnected"
                },Modifier.padding(horizontal=14.dp,vertical=8.dp),color=colors.onPrimaryContainer,style=MaterialTheme.typography.labelLarge)
            }
            Text(if(state.host.peerName.isNotBlank()) state.host.peerName else "Your phone, your speaker",style=MaterialTheme.typography.headlineSmall)
            Text(if(state.stats?.focusState in setOf("ducked","lost_transient","lost")) "Playback paused by Android audio focus" else state.host.message,color=colors.onSurfaceVariant)
            Box(Modifier.fillMaxWidth().height(110.dp),contentAlignment=Alignment.Center) {
                WaveMark(Modifier.size(98.dp))
            }
            val progress=if(state.muted) 0f else state.level.coerceIn(0f,1f)
            LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth().height(8.dp)
                .semantics { contentDescription="Received PCM level" },color=colors.secondary,trackColor=colors.surfaceVariant)
            Text(if(state.muted) "Muted" else if(state.host.stage=="streaming") "Live PCM level" else "No audio playing",
                color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Metric("Format",if(state.config!=null || state.host.stage=="streaming") "Opus · 48 kHz · Stereo" else "Not negotiated")
            state.config?.let { c ->
                Metric("Bitrate","${c.bitrateBps/1000} kbps")
                Metric("Frame / target buffer","${c.frameMs} / ${c.bufferMs} ms")
            }
            Metric("Receiver buffer",state.stats?.let{"${it.bufferedMs} ms"} ?: "—")
            Metric("Output route",state.stats?.route?.replace('_',' ') ?: "—")
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,Modifier.weight(1f),fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WaveMark(modifier: Modifier) {
    val primary=MaterialTheme.colorScheme.primary
    val accent=MaterialTheme.colorScheme.secondary
    Canvas(modifier) {
        val path=Path().apply {
            moveTo(size.width*.12f,size.height*.33f)
            lineTo(size.width*.30f,size.height*.72f)
            lineTo(size.width*.46f,size.height*.33f)
            lineTo(size.width*.62f,size.height*.72f)
            lineTo(size.width*.79f,size.height*.33f)
            lineTo(size.width*.90f,size.height*.33f)
        }
        drawPath(path,Brush.linearGradient(listOf(primary,accent)),style=Stroke(width=size.width*.075f,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}

@Composable
private fun NavMark(name: String) {
    val color=LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w=size.width; val h=size.height; val stroke=2.dp.toPx()
        when(name) {
            "Home" -> {
                drawLine(color,Offset(w*.1f,h*.45f),Offset(w*.5f,h*.1f),stroke)
                drawLine(color,Offset(w*.5f,h*.1f),Offset(w*.9f,h*.45f),stroke)
                drawRect(color,Offset(w*.25f,h*.43f),androidx.compose.ui.geometry.Size(w*.5f,h*.45f),style=Stroke(stroke))
            }
            "Devices" -> drawRoundRect(color,Offset(w*.27f,h*.08f),androidx.compose.ui.geometry.Size(w*.46f,h*.84f),androidx.compose.ui.geometry.CornerRadius(stroke),style=Stroke(stroke))
            "Settings" -> {
                drawCircle(color,w*.35f,style=Stroke(stroke));drawCircle(color,w*.13f)
            }
            else -> {
                listOf(.35f,.65f,.9f).forEachIndexed { i,v -> drawLine(color,Offset(w*(.2f+i*.3f),h*.9f),Offset(w*(.2f+i*.3f),h*(1-v)),stroke,StrokeCap.Round) }
            }
        }
    }
}
