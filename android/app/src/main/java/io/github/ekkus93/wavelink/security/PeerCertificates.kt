package io.github.ekkus93.wavelink.security

import java.security.MessageDigest
import java.security.PublicKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.AlgorithmParameters
import java.security.spec.ECParameterSpec
import javax.net.ssl.X509TrustManager

/**
 * Candidate application identity for a future mutually authenticated TLS channel.
 * Pin the SHA-256 of DER SubjectPublicKeyInfo, not a mutable display name.
 * This is not a first-use trust mechanism: pin acquisition must be authenticated
 * out of band, and the TLS handshake must verify proof of possession.
 */
object PeerCertificates {
    private val p256 by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
    }
    fun fingerprint(key: PublicKey): String {
        require(key.format == "X.509")
        val der=key.encoded
        require(der.size in 1..1024)
        return MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    fun validateIdentityKey(key: PublicKey) {
        val ec=key as? ECPublicKey ?: throw CertificateException("Expected EC identity key")
        val actual=ec.params
        if(actual.curve!=p256.curve || actual.generator!=p256.generator ||
            actual.order!=p256.order || actual.cofactor!=p256.cofactor)
            throw CertificateException("Unsupported identity curve")
    }
}

/**
 * Strict, already-enrolled pin check for a single self-signed identity cert.
 * Use only as a TLS trust manager after independently authenticated enrollment.
 * No trust-on-first-use or permissive fallback. TLS must require peer auth.
 * Checking this manager alone does not establish an authenticated connection.
 */
class PinnedPeerTrustManager(private val expectedPin: String) : X509TrustManager {
    init { require(expectedPin.matches(Regex("[0-9a-f]{64}"))) }
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain,authType)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain,authType)
    private fun check(chain: Array<out X509Certificate>?, authType:String?) {
        if(chain==null || chain.size!=1 || authType.isNullOrBlank())
            throw CertificateException("Missing or unexpected peer certificate chain")
        val cert=chain[0]
        cert.checkValidity()
        PeerCertificates.validateIdentityKey(cert.publicKey)
        if(cert.subjectX500Principal!=cert.issuerX500Principal) throw CertificateException("Expected self-signed identity")
        if(cert.basicConstraints>=0) throw CertificateException("CA certificate cannot be an endpoint identity")
        if(cert.keyUsage?.getOrNull(0)==false) throw CertificateException("Certificate cannot sign")
        try { cert.verify(cert.publicKey) } catch(e:Exception) { throw CertificateException("Invalid self-signature",e) }
        val actual=PeerCertificates.fingerprint(cert.publicKey)
        if(!MessageDigest.isEqual(expectedPin.toByteArray(Charsets.US_ASCII),actual.toByteArray(Charsets.US_ASCII)))
            throw CertificateException("Peer identity pin mismatch")
    }
}
