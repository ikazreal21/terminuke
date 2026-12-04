package com.terminuke.app.ssh

import com.terminuke.app.crypto.AndroidCryptoProvider
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.util.Base64
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.SSHClient
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SshPublicKeyFormatTest {
    @Test
    fun ed25519LineContainsExpectedBlobAndSanitizedComment() {
        AndroidCryptoProvider.install()
        val publicKey = KeyPairGenerator.getInstance("Ed25519", "BC").generateKeyPair().public

        val line = SshPublicKeyFormat.authorizedKeysLine(publicKey, "laptop host")
        val columns = line.split(' ')

        assertEquals("ssh-ed25519", columns[0])
        assertEquals("laptop_host", columns[2])
        assertTrue(Base64.getDecoder().decode(columns[1]).contentEquals(SshPublicKeyFormat.encode(publicKey)))
        assertTrue(SshPublicKeyFormat.fingerprintSha256(publicKey).startsWith("SHA256:"))
    }

    @Test
    fun rsaLineUsesSshRsaAlgorithm() {
        AndroidCryptoProvider.install()
        val publicKey = KeyPairGenerator.getInstance("RSA", "BC").apply { initialize(2048) }.generateKeyPair().public

        assertTrue(SshPublicKeyFormat.authorizedKeysLine(publicKey).startsWith("ssh-rsa "))
    }

    @Test
    fun sshjLoadsGeneratedEd25519Pkcs8AndProducesTheSamePublicLine() {
        AndroidCryptoProvider.install()
        val pair = KeyPairGenerator.getInstance("Ed25519", "BC").generateKeyPair()
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(pair.private.encoded)
        val pem = "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n"
        val loadedPair = SshPrivateKeyLoader.loadKeyPair(pem.toByteArray(Charsets.US_ASCII), null)
        assertEquals(
            SshPublicKeyFormat.authorizedKeysLine(pair.public),
            SshPublicKeyFormat.authorizedKeysLine(loadedPair.public),
        )
        val client = SSHClient()
        try {
            val provider = client.loadKeys(loadedPair)
            assertEquals(SshPublicKeyFormat.authorizedKeysLine(pair.public), SshPublicKeyFormat.authorizedKeysLine(provider.public))
        } finally {
            runCatching { client.close() }
        }
    }

    @Test
    fun loaderDerivesRsaPublicKeyFromPkcs8Pem() {
        AndroidCryptoProvider.install()
        val pair = KeyPairGenerator.getInstance("RSA", "BC").apply { initialize(2048) }.generateKeyPair()
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(pair.private.encoded)
        val pem = "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n"

        val loadedPair = SshPrivateKeyLoader.loadKeyPair(pem.toByteArray(Charsets.US_ASCII), null)

        assertEquals(
            SshPublicKeyFormat.authorizedKeysLine(pair.public),
            SshPublicKeyFormat.authorizedKeysLine(loadedPair.public),
        )
    }

    @Test
    fun generatedEd25519KeyAuthenticatesAgainstSshServer() {
        AndroidCryptoProvider.install()
        val pair = KeyPairGenerator.getInstance("Ed25519", "BC").generateKeyPair()
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(pair.private.encoded)
        val privatePem = "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n".toByteArray(Charsets.US_ASCII)
        val expectedPublicLine = SshPublicKeyFormat.authorizedKeysLine(pair.public)
        val temporaryDirectory = Files.createTempDirectory("terminuke-sshd-test")
        val server = SshServer.setUpDefaultServer().apply {
            host = "127.0.0.1"
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(temporaryDirectory.resolve("hostkey.ser"))
            publickeyAuthenticator = PublickeyAuthenticator { username, publicKey, _ ->
                username == "tester" && SshPublicKeyFormat.authorizedKeysLine(publicKey) == expectedPublicLine
            }
        }
        val client = SSHClient()

        try {
            server.start()
            val port = (server.boundAddresses.first() as java.net.InetSocketAddress).port
            client.addHostKeyVerifier(object : HostKeyVerifier {
                override fun verify(hostname: String, port: Int, key: PublicKey): Boolean = true
                override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
            })
            client.connect("127.0.0.1", port)
            client.authPublickey("tester", SshPrivateKeyLoader.load(client, privatePem, null))

            assertTrue(client.isConnected)
        } finally {
            runCatching { client.disconnect() }
            runCatching { server.stop(true) }
            privatePem.fill(0)
            Files.deleteIfExists(temporaryDirectory.resolve("hostkey.ser"))
            Files.deleteIfExists(temporaryDirectory)
        }
    }
}
