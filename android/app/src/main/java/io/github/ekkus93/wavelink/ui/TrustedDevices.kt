package io.github.ekkus93.wavelink.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.ekkus93.wavelink.security.RegistryView
import io.github.ekkus93.wavelink.security.TrustedPeer
import io.github.ekkus93.wavelink.security.VerifiedPeerIdentity

@Composable
internal fun TrustedDevices(state:RegistryView,onRename:(VerifiedPeerIdentity,String)->Unit,onForget:(VerifiedPeerIdentity)->Unit) {
    var rename by remember { mutableStateOf<TrustedPeer?>(null) }
    var forget by remember { mutableStateOf<TrustedPeer?>(null) }
    var label by remember { mutableStateOf("") }
    Text("Trusted computers",style=MaterialTheme.typography.headlineSmall)
    Text("Only independently verified WaveLink identities belong here. Local debug approvals are never saved.")
    if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
    if(state.peers.isEmpty() && state.error==null && !state.busy) Text("No trusted computers enrolled.")
    state.peers.forEach { peer ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(peer.label,style=MaterialTheme.typography.titleMedium)
                Text("Address suffix: "+peer.identity.address.takeLast(5),style=MaterialTheme.typography.bodySmall)
                Text("Key fingerprint: "+peer.identity.keySha256.take(12)+"…",fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled=!state.busy && state.error==null,onClick={rename=peer;label=peer.label}) { Text("Rename") }
                    TextButton(enabled=!state.busy && state.error==null,onClick={forget=peer}) { Text("Forget") }
                }
            }
        }
    }
    rename?.let { peer ->
        val valid=label.trim().isNotEmpty() && label.toByteArray(Charsets.UTF_8).size<=128 && label.none { it.isISOControl() }
        AlertDialog(onDismissRequest={rename=null},title={Text("Rename trusted computer")},
            text={OutlinedTextField(value=label,onValueChange={label=it},label={Text("Computer label")},singleLine=true)},
            confirmButton={TextButton(enabled=valid && !state.busy,onClick={onRename(peer.identity,label.trim());rename=null}){Text("Save")}},
            dismissButton={TextButton(onClick={rename=null}){Text("Cancel")}})
    }
    forget?.let { peer ->
        AlertDialog(onDismissRequest={forget=null},title={Text("Forget trusted computer?")},
            text={Text("Remove WaveLink's saved authorization for "+peer.label+". This does not remove the Android Bluetooth bond.")},
            confirmButton={TextButton(enabled=!state.busy,onClick={onForget(peer.identity);forget=null}){Text("Forget computer")}},
            dismissButton={TextButton(onClick={forget=null}){Text("Cancel")}})
    }
}
