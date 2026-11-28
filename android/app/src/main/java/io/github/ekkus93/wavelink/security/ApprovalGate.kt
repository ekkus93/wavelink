package io.github.ekkus93.wavelink.security

/**
 * One decision per connection, scoped to an unpredictable UI challenge.
 * A stale activity action cannot approve the next connection. Clear and
 * consume are serialized with approval, avoiding split-atomic races.
 */
class ApprovalGate {
    private var challenge: Long? = null
    private var result: Boolean? = null
    @Synchronized fun open(id: Long) {
        require(id > 0)
        check(challenge == null && result == null)
        challenge = id
    }
    @Synchronized fun pending(): Long? = challenge
    @Synchronized fun decide(id: Long, approved: Boolean): Boolean {
        if (challenge != id || result != null) return false
        challenge = null
        result = approved
        return true
    }
    @Synchronized fun consume(): Boolean? = result.also { result = null }
    @Synchronized fun clear() { challenge = null; result = null }
}
