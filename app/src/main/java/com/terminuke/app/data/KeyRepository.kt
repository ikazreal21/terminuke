package com.terminuke.app.data

import android.util.Base64
import com.terminuke.app.crypto.AndroidCryptoProvider
import com.terminuke.app.crypto.CryptoManager
import com.terminuke.app.data.db.KeyDao
import com.terminuke.app.data.db.SshKeyEntity
import com.terminuke.app.ssh.SshPublicKeyFormat
import com.terminuke.app.ssh.SshPrivateKeyLoader
import kotlinx.coroutines.flow.Flow
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.util.UUID

class KeyRepository(private val dao: KeyDao, private val crypto: CryptoManager) {
    fun observe(): Flow<List<SshKeyEntity>> = dao.observeKeys()

    suspend fun generateEd25519(name: String): SshKeyEntity {
        AndroidCryptoProvider.install()
        val pair = KeyPairGenerator.getInstance("Ed25519", BouncyCastleProvider.PROVIDER_NAME).generateKeyPair()
        val alias = UUID.randomUUID().toString()
        val privatePem = pem("PRIVATE KEY", pair.private.encoded)
        try {
            crypto.store(alias, privatePem)
        } finally {
            privatePem.fill(0)
        }
        val publicKey = SshPublicKeyFormat.authorizedKeysLine(pair.public, name)
        return SshKeyEntity(alias, name.trim(), publicKey).also { dao.upsert(it) }
    }

    suspend fun generateRsa(name: String, bits: Int = 3072): SshKeyEntity {
        require(bits in setOf(2048, 3072, 4096)) { "Choose an RSA key size of 2048, 3072, or 4096 bits." }
        AndroidCryptoProvider.install()
        val pair = KeyPairGenerator.getInstance("RSA", BouncyCastleProvider.PROVIDER_NAME).apply { initialize(bits) }.generateKeyPair()
        val alias = UUID.randomUUID().toString()
        val privatePem = pem("PRIVATE KEY", pair.private.encoded)
        try {
            crypto.store(alias, privatePem)
        } finally {
            privatePem.fill(0)
        }
        val authorizedKey = SshPublicKeyFormat.authorizedKeysLine(pair.public, name)
        return SshKeyEntity(alias, name.trim(), authorizedKey, "rsa$bits").also { dao.upsert(it) }
    }

    suspend fun importPrivatePem(name: String, pem: ByteArray): SshKeyEntity {
        require(pem.size <= 64 * 1024) { "Key file is too large (64 KB max)." }
        val text = pem.toString(StandardCharsets.US_ASCII)
        require(text.contains("-----BEGIN ") && text.contains("PRIVATE KEY-----")) { "Choose an OpenSSH or PEM private key." }
        val alias = UUID.randomUUID().toString()
        crypto.store(alias, pem)
        val entity = SshKeyEntity(alias, name.trim().ifBlank { "Imported key" }, "", "unknown")
        dao.upsert(entity)
        return entity
    }

    suspend fun loadPrivatePem(alias: String): ByteArray = crypto.load(alias)

    fun publicKeyLine(privatePem: ByteArray, passphrase: CharArray?): String {
        AndroidCryptoProvider.install()
        val keyPair = SshPrivateKeyLoader.loadKeyPair(privatePem, passphrase)
        return SshPublicKeyFormat.authorizedKeysLine(keyPair.public, "terminuke")
    }

    suspend fun delete(alias: String) {
        crypto.delete(alias)
        dao.delete(alias)
    }

    private fun pem(type: String, bytes: ByteArray): ByteArray {
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(64).joinToString("\n")
        return "-----BEGIN $type-----\n$encoded\n-----END $type-----\n".toByteArray(StandardCharsets.US_ASCII)
    }
}
