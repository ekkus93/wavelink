package io.github.ekkus93.wavelink.security

enum class TrustDecision { APPROVED, ENROLLMENT_REQUIRED, KEY_CHANGED, DENIED }

/**
 * Future production service policy. Call ONLY after a mutually authenticated
 * transport has proved possession of the peer key; a claimed pin from HELLO
 * must never be supplied. A new pin still needs independently authenticated
 * enrollment, local consent and a live bond. No automatic trust-on-first-use.
 */
class PeerTrustPolicy(private val registry: TrustedPeers) {
    fun evaluate(identity:VerifiedPeerIdentity,bonded:Boolean,authenticatedChannel:Boolean):TrustDecision {
        if(!bonded || !authenticatedChannel || !registry.isHealthy()) return TrustDecision.DENIED
        val previous=registry.list().firstOrNull{it.identity.address==identity.address}
        return when {
            previous==null -> TrustDecision.ENROLLMENT_REQUIRED
            previous.identity!=identity -> TrustDecision.KEY_CHANGED
            registry.containsVerified(identity,true) -> TrustDecision.APPROVED
            else -> TrustDecision.DENIED
        }
    }
    fun enroll(identity:VerifiedPeerIdentity,label:String,bonded:Boolean,authenticatedChannel:Boolean,
               independentlyVerifiedPin:Boolean,userConsent:Boolean) {
        require(independentlyVerifiedPin && userConsent)
        require(evaluate(identity,bonded,authenticatedChannel)==TrustDecision.ENROLLMENT_REQUIRED)
        registry.rememberVerified(identity,label,bonded,true)
    }
}
