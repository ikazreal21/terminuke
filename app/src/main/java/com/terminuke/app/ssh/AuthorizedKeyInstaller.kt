package com.terminuke.app.ssh

import com.terminuke.app.data.db.HostEntity
import com.terminuke.app.data.db.KnownHostDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.PublicKey
import java.util.concurrent.TimeUnit

class AuthorizedKeyInstaller(private val knownHostDao: KnownHostDao) {
    suspend fun install(host: HostEntity, password: CharArray, authorizedKeyLine: String): String = withContext(Dispatchers.IO) {
        try {
        require(authorizedKeyLine.isNotBlank() && authorizedKeyLine.none { it == '\n' || it == '\r' }) {
            "The selected key has an invalid public-key line."
        }
        val trusted = knownHostDao.get(host.hostname, host.port)
            ?: error("Connect to this host and choose Trust always before installing a key.")

        val client = SSHClient()
        var session: Session? = null
        var hostKeyChanged = false
        client.connectTimeout = 15_000
        client.timeout = 30_000
        client.addHostKeyVerifier(object : HostKeyVerifier {
            override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
                val matches = hostname == trusted.hostname && port == trusted.port &&
                    SshPublicKeyFormat.fingerprintSha256(key) == trusted.fingerprintSha256
                if (!matches) hostKeyChanged = true
                return matches
            }

            override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
        })

        try {
            client.connect(host.hostname, host.port)
            client.authPassword(host.username, password)
            session = client.startSession()
            val command = session.exec(INSTALL_COMMAND)
            command.outputStream.use { stdin ->
                stdin.write(authorizedKeyLine.toByteArray(Charsets.UTF_8))
                stdin.write('\n'.code)
                stdin.flush()
            }
            command.join(30, TimeUnit.SECONDS)
            val exitStatus = command.exitStatus
            if (exitStatus == null || exitStatus != 0) {
                val errorText = runCatching { command.errorStream.bufferedReader().use { it.readText() } }.getOrDefault("")
                error("Remote key installation failed${if (errorText.isBlank()) "." else ": $errorText"}")
            }
            val output = command.inputStream.bufferedReader().use { it.readText() }
            if (output.contains("already-installed")) "This public key was already installed."
            else "Public key installed on ${host.label}."
        } catch (error: Exception) {
            if (hostKeyChanged) throw IllegalStateException("The server's pinned host key changed. Key installation was refused.", error)
            throw error
        } finally {
            runCatching { session?.close() }
            runCatching { client.disconnect() }
        }
        } finally {
            password.fill('\u0000')
        }
    }

    private companion object {
        val INSTALL_COMMAND = """
            set -e
            umask 077
            mkdir -p "${'$'}HOME/.ssh"
            chmod 700 "${'$'}HOME/.ssh"
            touch "${'$'}HOME/.ssh/authorized_keys"
            chmod 600 "${'$'}HOME/.ssh/authorized_keys"
            IFS= read -r key
            if grep -qxF -- "${'$'}key" "${'$'}HOME/.ssh/authorized_keys"; then
                printf 'already-installed\n'
            else
                printf '%s\n' "${'$'}key" >> "${'$'}HOME/.ssh/authorized_keys"
                printf 'installed\n'
            fi
        """.trimIndent()
    }
}
