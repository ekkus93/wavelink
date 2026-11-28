package io.github.ekkus93.wavelink.transport

/** Bounded exponential retry. Only the owning worker mutates it. */
internal class RetrySchedule {
    private var attempts=0
    fun nextDelayMs(): Long {
        val delay=(500L shl attempts.coerceAtMost(5)).coerceAtMost(15000L)
        attempts=(attempts+1).coerceAtMost(5)
        return delay
    }
    fun reset() { attempts=0 }
}

/**
 * In-memory per-listening-session admission. A user denial stays blocked until
 * explicit Stop/Start. Cooldowns apply to the individual peer, not other peers.
 * Never evict a denial or grow without bound; excess identities fail closed.
 */
internal class PeerAdmission(private val maxPeers:Int=32) {
    private data class Entry(var until:Long=0L,var denied:Boolean=false,val retry:RetrySchedule=RetrySchedule())
    private val peers=linkedMapOf<String,Entry>()
    init { require(maxPeers>0) }

    fun allow(address:String,now:Long):Boolean {
        val known=peers[address]
        if(known!=null) return !known.denied && now>=known.until
        if(peers.size>=maxPeers) return false
        peers[address]=Entry()
        return true
    }
    fun deny(address:String) {
        peers[address]?.denied=true
    }
    fun closed(address:String,now:Long,stable:Boolean) {
        val entry=peers[address] ?: return
        if(entry.denied) return
        if(stable) entry.retry.reset()
        entry.until=now+entry.retry.nextDelayMs()
    }
}
