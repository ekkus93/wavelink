package io.github.ekkus93.wavelink.security

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.Executors

data class RegistryView(val peers: List<TrustedPeer> = emptyList(), val busy:Boolean=false, val error:String?=null)

/**
 * Process-wide, serial registry owner for Android UI. All disk access on a worker.
 * No automatic reopen after storage failure. A future production session owner
 * must use this same serialized registry and observe revocation before playout.
 * This version has no production authenticated transport and cannot enroll.
 */
object PeerRegistryRuntime {
    private val main=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor { task -> Thread(task,"WaveLink-peer-store") }
    private var registry:TrustedPeers?=null
    private var failed=false
    var state by mutableStateOf(RegistryView())
        private set

    fun refresh(context:Context)=submit(context){ }
    fun rename(context:Context,identity:VerifiedPeerIdentity,label:String)=submit(context){
        check(it.rename(identity,label)) { "Peer no longer present" }
    }
    fun forget(context:Context,identity:VerifiedPeerIdentity)=submit(context){
        // Forget by exact current identity, not a stale address-only UI action.
        check(it.list().any { peer -> peer.identity==identity }) { "Peer no longer present" }
        check(it.forget(identity.address))
    }

    private fun submit(context:Context,action:(TrustedPeers)->Unit) {
        check(Looper.myLooper()==Looper.getMainLooper())
        if(state.busy) return
        state=state.copy(busy=true,error=null)
        val app=context.applicationContext
        worker.execute {
            val next=try {
                check(!failed)
                val current=registry ?: TrustedPeers(AndroidPeerStorage(app)).also { registry=it }
                check(current.isHealthy())
                action(current)
                RegistryView(current.list())
            } catch(_:Exception) {
                // Registry construction/mutation failure is not an empty trusted list.
                if(registry?.isHealthy()!=true) failed=true
                RegistryView(registry?.list().orEmpty(),error=if(failed)
                    "Trusted device storage unavailable. Trust is disabled; explicit recovery required."
                    else "Device change could not be applied.")
            }
            main.post { state=next }
        }
    }
}
