package com.terminuke.app.ssh

import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.ChallengeResponseProvider
import net.schmizz.sshj.userauth.password.Resource
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.PublicKey
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class HostKeyInfo(val hostname: String, val port: Int, val keyType: String, val fingerprint: String)

class RemoteShell(
    private val shell: Session.Shell,
    private val sshClient: SSHClient,
    private val sshSession: Session,
) {
    val input: InputStream = PipedInputStream(64 * 1024)
    val output: OutputStream = shell.outputStream
    private val mergedOutput = PipedOutputStream(input as PipedInputStream)
    private val resizeExecutor = Executors.newSingleThreadExecutor()
    private val streamExecutor = Executors.newFixedThreadPool(2)
    private val streamsRemaining = AtomicInteger(2)

    init {
        pump(shell.inputStream)
        pump(shell.errorStream)
    }

    private fun pump(source: InputStream) {
        streamExecutor.execute {
            try {
                source.use { stream ->
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        synchronized(mergedOutput) { mergedOutput.write(buffer, 0, count); mergedOutput.flush() }
                    }
                }
            } catch (_: Exception) {
                // Session closure ends both stream pumps.
            } finally {
                if (streamsRemaining.decrementAndGet() == 0) runCatching { mergedOutput.close() }
            }
        }
    }

    fun resize(columns: Int, rows: Int) {
        resizeExecutor.execute { runCatching { shell.changeWindowDimensions(columns, rows, 0, 0) } }
    }

    fun close() {
        resizeExecutor.shutdownNow()
        streamExecutor.shutdownNow()
        runCatching { input.close() }
        runCatching { sshSession.close() }
        runCatching { sshClient.disconnect() }
    }
}

class SshClient {
    fun connect(
        host: String,
        port: Int,
        username: String,
        password: CharArray?,
        privateKeyPem: ByteArray?,
        keyPassphrase: CharArray?,
        interactiveAuth: Boolean,
        trustVerifier: (HostKeyInfo) -> Boolean,
        interactiveResponse: (String, Boolean) -> CharArray,
    ): RemoteShell {
        val client = SSHClient()
        client.connectTimeout = 15_000
        client.timeout = 0
        client.addHostKeyVerifier(object : HostKeyVerifier {
            override fun verify(hostname: String, remotePort: Int, publicKey: PublicKey): Boolean =
                trustVerifier(HostKeyInfo(hostname, remotePort, SshPublicKeyFormat.keyType(publicKey), SshPublicKeyFormat.fingerprintSha256(publicKey)))

            override fun findExistingAlgorithms(hostname: String, remotePort: Int): List<String> = emptyList()
        })
        try {
            client.connect(host, port)
            when {
                privateKeyPem != null -> {
                    val provider = SshPrivateKeyLoader.load(client, privateKeyPem, keyPassphrase)
                    client.authPublickey(username, provider)
                }
                interactiveAuth -> {
                    val responses = mutableListOf<CharArray>()
                    val provider = object : ChallengeResponseProvider {
                        override fun getSubmethods(): List<String> = emptyList()
                        override fun init(resource: Resource<*>?, name: String?, instruction: String?) = Unit
                        override fun getResponse(prompt: String, echo: Boolean): CharArray =
                            interactiveResponse(prompt, echo).also(responses::add)
                        override fun shouldRetry(): Boolean = false
                    }
                    try {
                        client.auth(username, AuthKeyboardInteractive(provider))
                    } finally {
                        responses.forEach { it.fill('\u0000') }
                    }
                }
                password != null -> client.authPassword(username, password)
                else -> error("Choose a password or private key to authenticate.")
            }
            val session = client.startSession()
            session.allocatePTY("xterm-256color", 80, 24, 0, 0, emptyMap())
            val shell = session.startShell()
            return RemoteShell(shell, client, session)
        } catch (error: Exception) {
            runCatching { client.disconnect() }
            throw error
        }
    }

}
