package io.github.ekkus93.wavelink.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.security.cert.X509Certificate
import java.math.BigInteger
import java.security.SecureRandom
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * Lazy, non-exportable P-256 identity in AndroidKeyStore. No generation or
 * replacement happens on the debug bench. Never silently regenerate an
 * unreadable existing key: that would break peer continuity.
 */
class AndroidIdentity internal constructor(private val alias: String) {
    constructor():this("wavelink.identity.p256.v1")
    init { require(alias.isNotBlank()) }
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun getOrCreate(): KeyStore.PrivateKeyEntry = synchronized(lock) {
        val ks=store()
        if(ks.containsAlias(alias)) {
            val entry=ks.getEntry(alias,null) as? KeyStore.PrivateKeyEntry
                ?: error("WaveLink identity unavailable; explicit recovery required")
            validate(entry)
            return@synchronized entry
        }
        val now=System.currentTimeMillis()
        val generator=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore")
        generator.initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
            .setCertificateSubject(X500Principal("CN=WaveLink device identity"))
            .setCertificateSerialNumber(BigInteger(128,SecureRandom()).add(BigInteger.ONE))
            .setCertificateNotBefore(Date(now-86400000L))
            .setCertificateNotAfter(Date(now+3650L*86400000L))
            .build())
        generator.generateKeyPair()
        val entry=store().getEntry(alias,null) as? KeyStore.PrivateKeyEntry ?: error("Identity creation failed")
        validate(entry)
        entry
    }

    private fun validate(entry:KeyStore.PrivateKeyEntry) {
        check(entry.privateKey.encoded==null) { "Identity private key unexpectedly exportable" }
        val cert=entry.certificate as? X509Certificate ?: error("Identity certificate unavailable")
        val pin=PeerCertificates.fingerprint(cert.publicKey)
        PinnedPeerTrustManager(pin).checkServerTrusted(arrayOf(cert),"EC")
    }

    companion object { private val lock=Any() }
}
