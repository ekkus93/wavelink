package io.github.ekkus93.wavelink.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ekkus93.wavelink.protocol.PlaybackStats
import io.github.ekkus93.wavelink.protocol.ControlSchemas
import io.github.ekkus93.wavelink.transport.HostStatus

data class BridgeState(
    val host: HostStatus = HostStatus(false, "disconnected", "Ready to connect"),
    val stats: PlaybackStats? = null,
    val level: Float = 0f,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val config: ControlSchemas.Select? = null,
    val lastError: String? = null
)

/** UI observes immutable state; only service/main thread writes it. No audio/socket ownership. */
object BridgeRuntime {
    var state by mutableStateOf(BridgeState())
        private set
    internal fun update(value: BridgeState) { state = value }
}
