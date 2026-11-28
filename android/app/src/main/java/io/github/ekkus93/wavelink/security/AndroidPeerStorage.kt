package io.github.ekkus93.wavelink.security

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Private, excluded-from-backup registry. Use one instance from the future service owner. */
class AndroidPeerStorage internal constructor(base: File) : PeerStorage {
    constructor(context: Context) : this(File(context.applicationContext.noBackupFilesDir, "trusted-peers-v1.bin"))
    private val file = AtomicFile(base)
    override fun read(): ByteArray? {
        return try {
            file.openRead().use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(4096)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    if (buffer.size() + n > TrustedPeers.MAX_BYTES) throw IOException("Peer registry too large")
                    buffer.write(chunk, 0, n)
                }
                buffer.toByteArray()
            }
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw e
            null
        }
    }
    override fun replace(bytes: ByteArray) {
        require(bytes.size <= TrustedPeers.MAX_BYTES)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        // AtomicFile logs some rename errors instead of throwing. Verify exact persistence.
        if (read()?.contentEquals(bytes) != true) throw IOException("Peer registry write not verified")
    }
}
