package io.github.ekkus93.wavelink.security

import java.net.Socket
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.X509ExtendedKeyManager

/**
 * Candidate TLS 1.3 engine factory; NOT an RFCOMM transport implementation.
 * Both pins must be independently enrolled before the handshake. The caller
 * must implement bounded SSLEngine wrap/unwrap, authenticated handshake and
 * close-notify, and never send application bytes before authentication.
 * No permissive trust manager or fallback to the unencrypted wire protocol.
 */
object PinnedTlsEngine {
    fun create(identity:KeyStore.PrivateKeyEntry,peerPin:String,server:Boolean):SSLEngine {
        val cert=identity.certificate as? X509Certificate ?: error("Identity certificate unavailable")
        PeerCertificates.validateIdentityKey(cert.publicKey)
        val context=SSLContext.getInstance("TLSv1.3")
        context.init(arrayOf(IdentityKeyManager(identity)),arrayOf(PinnedPeerTrustManager(peerPin)),null)
        return context.createSSLEngine().apply {
            useClientMode=!server
            enabledProtocols=arrayOf("TLSv1.3")
            if(server) needClientAuth=true
        }
    }

    /**
     * Call only after the engine's initial handshake has completed successfully.
     * The pin must come from the authenticated local enrollment, not the peer.
     */
    fun verifiedIdentity(engine:SSLEngine,address:String,expectedPin:String):VerifiedPeerIdentity {
        check(engine.handshakeStatus==SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING)
        check(engine.session.protocol=="TLSv1.3" && engine.session.cipherSuite!="SSL_NULL_WITH_NULL_NULL")
        if(!engine.useClientMode) check(engine.needClientAuth)
        val cert=engine.session.peerCertificates.single() as X509Certificate
        PinnedPeerTrustManager(expectedPin).checkServerTrusted(arrayOf(cert),"EC")
        return VerifiedPeerIdentity(address,PeerCertificates.fingerprint(cert.publicKey))
    }

    private class IdentityKeyManager(private val identity:KeyStore.PrivateKeyEntry):X509ExtendedKeyManager() {
        private val alias="wavelink-identity"
        private val chain=arrayOf(identity.certificate as X509Certificate)
        private fun supported(keyType:String?)=keyType=="EC" || keyType=="EC_EC"
        private fun choose(keyTypes:Array<out String>?)=if(keyTypes?.any(::supported)==true) alias else null
        override fun getClientAliases(keyType:String?,issuers:Array<out Principal>?):Array<String>? =
            if(supported(keyType)) arrayOf(alias) else null
        override fun getServerAliases(keyType:String?,issuers:Array<out Principal>?):Array<String>? =
            if(supported(keyType)) arrayOf(alias) else null
        override fun chooseClientAlias(keyType:Array<out String>?,issuers:Array<out Principal>?,socket:Socket?):String? =
            choose(keyType)
        override fun chooseServerAlias(keyType:String?,issuers:Array<out Principal>?,socket:Socket?):String? =
            if(supported(keyType)) alias else null
        override fun chooseEngineClientAlias(keyType:Array<out String>?,issuers:Array<out Principal>?,engine:SSLEngine?):String? =
            choose(keyType)
        override fun chooseEngineServerAlias(keyType:String?,issuers:Array<out Principal>?,engine:SSLEngine?):String? =
            if(supported(keyType)) alias else null
        override fun getCertificateChain(alias:String?):Array<X509Certificate>? =
            if(alias==this.alias) chain.copyOf() else null
        override fun getPrivateKey(alias:String?):PrivateKey? =
            if(alias==this.alias) identity.privateKey else null
    }
}
