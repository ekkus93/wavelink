package io.github.ekkus93.wavelink.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.Locale

/**
 * Durable registry infrastructure, NOT an authentication mechanism.
 * A future authenticated onboarding adapter must supply proof of possession
 * of a stable identity key, bound to the current session and bonded peer.
 * The debug bench never invokes rememberVerified and cannot create trust.
 */
data class VerifiedPeerIdentity(val address: String, val keySha256: String) {
    init {
        require(address.matches(Regex("[0-9A-F]{2}(:[0-9A-F]{2}){5}")))
        require(keySha256.matches(Regex("[0-9a-f]{64}")))
    }
}
data class TrustedPeer(val identity: VerifiedPeerIdentity, val label: String)

interface PeerStorage {
    fun read(): ByteArray?
    /** Must replace atomically or throw, leaving previous data intact. */
    fun replace(bytes: ByteArray)
}

class TrustedPeers(private val storage: PeerStorage) {
    private var peers = storage.read()?.let { decode(it) } ?: emptyList()
    private var healthy = true
    @Synchronized fun isHealthy(): Boolean = healthy

    @Synchronized fun list(): List<TrustedPeer> = peers.toList()

    /** Both key proof and live OS bond are required, independently of display name. */
    @Synchronized fun containsVerified(identity: VerifiedPeerIdentity, bonded: Boolean): Boolean =
        healthy && bonded && peers.any { it.identity == identity }

    /** Call only after independent identity verification and explicit local consent. */
    @Synchronized fun rememberVerified(identity: VerifiedPeerIdentity, label: String, bonded: Boolean, consent: Boolean) {
        require(bonded && consent)
        val existing = peers.firstOrNull { it.identity.address == identity.address }
        // Key replacement requires explicit forget followed by re-enrollment.
        require(existing == null || existing.identity == identity)
        val next = peers.filterNot { it.identity == identity } + TrustedPeer(identity, cleanLabel(label))
        require(next.size <= MAX_PEERS)
        save(next)
    }

    @Synchronized fun rename(identity: VerifiedPeerIdentity, label: String): Boolean {
        if (peers.none { it.identity == identity }) return false
        save(peers.map { if (it.identity == identity) it.copy(label = cleanLabel(label)) else it })
        return true
    }

    @Synchronized fun forget(address: String): Boolean {
        val canonical = address.uppercase(Locale.ROOT)
        val next = peers.filterNot { it.identity.address == canonical }
        if (next.size == peers.size) return false
        save(next)
        return true
    }

    /** OS bond enumeration must be authoritative; do not call after a permission/read failure. */
    @Synchronized fun reconcileBonds(addresses: Set<String>) {
        val canonical = addresses.map { it.uppercase(Locale.ROOT) }.toSet()
        val next = peers.filter { it.identity.address in canonical }
        if (next.size != peers.size) save(next)
    }

    private fun save(next: List<TrustedPeer>) {
        if (!healthy) throw IOException("Peer registry unavailable; reopen only after explicit recovery")
        val bytes = encode(next)
        try { storage.replace(bytes) } catch (e: Exception) {
            // A failed revocation or ambiguous write must never leave an active
            // session relying on the old in-memory authorization.
            healthy = false
            throw IOException("Peer registry write failed; trust disabled", e)
        }
        peers = next
    }

    companion object {
        private const val MAGIC = 0x574C5031 // WLP1
        private const val VERSION = 1
        private const val MAX_PEERS = 32
        const val MAX_BYTES = 32768
        private fun cleanLabel(label: String): String {
            val clean = label.filterNot { it.isISOControl() }.trim()
            require(clean.isNotEmpty() && clean.toByteArray(Charsets.UTF_8).size <= 128)
            return clean
        }
        private fun encode(peers: List<TrustedPeer>): ByteArray {
            val buffer = ByteArrayOutputStream()
            DataOutputStream(buffer).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeInt(peers.size)
                peers.forEach {
                    out.writeUTF(it.identity.address)
                    out.writeUTF(it.identity.keySha256)
                    out.writeUTF(it.label)
                }
            }
            return buffer.toByteArray().also { require(it.size <= MAX_BYTES) }
        }
        private fun decode(bytes: ByteArray): List<TrustedPeer> {
            try {
                require(bytes.size <= MAX_BYTES)
                return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                    require(input.readInt() == MAGIC && input.readInt() == VERSION)
                    val count = input.readInt()
                    require(count in 0..MAX_PEERS)
                    val result = List(count) {
                        val identity = VerifiedPeerIdentity(input.readUTF(), input.readUTF())
                        val label = input.readUTF()
                        require(label == cleanLabel(label))
                        TrustedPeer(identity, label)
                    }
                    require(result.map { it.identity.address }.distinct().size == count)
                    require(input.read() == -1)
                    result
                }
            } catch (e: Exception) {
                // Caller must surface the error and fail closed; never silently trust or overwrite corruption.
                throw IOException("Trusted peer registry invalid or unsupported", e)
            }
        }
    }
}
