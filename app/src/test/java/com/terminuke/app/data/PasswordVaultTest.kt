package com.terminuke.app.data

import com.terminuke.app.crypto.EncryptedBlobStore
import com.terminuke.app.data.db.HostDao
import com.terminuke.app.data.db.HostEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordVaultTest {
    @Test
    fun savesLoadsAndDeletesUtf8Password() {
        val vault = PasswordVault(MemoryEncryptedBlobStore())
        val password = "pāssword 🔐".toCharArray()

        vault.save(12L, password)

        assertTrue(vault.hasSavedPassword(12L))
        assertArrayEquals(password, vault.load(12L))
        vault.delete(12L)
        assertFalse(vault.hasSavedPassword(12L))
        assertNull(vault.load(12L))
    }

    @Test
    fun selectingKeyAuthenticationUpdatesHostAndRemovesSavedPassword() = runBlocking {
        val originalHost = HostEntity(
            id = 12L,
            label = "Test server",
            hostname = "server.example",
            username = "tester",
        )
        val dao = MemoryHostDao(originalHost)
        val vault = PasswordVault(MemoryEncryptedBlobStore())
        vault.save(originalHost.id, "old-password".toCharArray())
        val repository = HostRepository(dao, vault)

        repository.useKeyAuthentication(originalHost.id, "generated-key")

        assertEquals("key", dao.host?.authType)
        assertEquals("generated-key", dao.host?.keyAlias)
        assertEquals(originalHost.label, dao.host?.label)
        assertFalse(vault.hasSavedPassword(originalHost.id))
    }

    private class MemoryEncryptedBlobStore : EncryptedBlobStore {
        private val values = mutableMapOf<String, ByteArray>()

        override fun store(alias: String, value: ByteArray) {
            values[alias] = value.copyOf()
        }

        override fun load(alias: String): ByteArray =
            values[alias]?.copyOf() ?: error("No encrypted value stored.")

        override fun delete(alias: String) {
            values.remove(alias)?.fill(0)
        }

        override fun hasEncryptedFile(alias: String): Boolean = alias in values
    }

    private class MemoryHostDao(var host: HostEntity?) : HostDao {
        override fun observeHosts(query: String): Flow<List<HostEntity>> = flowOf(listOfNotNull(host))

        override suspend fun get(id: Long): HostEntity? = host?.takeIf { it.id == id }

        override suspend fun upsert(host: HostEntity): Long {
            this.host = host
            return host.id
        }

        override suspend fun delete(id: Long) {
            if (host?.id == id) host = null
        }

        override suspend fun touchConnected(id: Long, time: Long) {
            if (host?.id == id) host = host?.copy(lastConnectedAt = time)
        }
    }
}
