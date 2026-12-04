package com.terminuke.app.data

import com.terminuke.app.crypto.EncryptedBlobStore
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets

/** Optional saved host passwords, encrypted by CryptoManager and keyed by the local Room host id. */
class PasswordVault(private val crypto: EncryptedBlobStore) {
    fun hasSavedPassword(hostId: Long): Boolean = crypto.hasEncryptedFile(alias(hostId))

    fun save(hostId: Long, password: CharArray) {
        val encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(password))
        val bytes = ByteArray(encoded.remaining())
        encoded.get(bytes)
        try {
            crypto.store(alias(hostId), bytes)
        } finally {
            bytes.fill(0)
            if (encoded.hasArray()) encoded.array().fill(0)
        }
    }

    fun load(hostId: Long): CharArray? {
        if (!hasSavedPassword(hostId)) return null
        val bytes = crypto.load(alias(hostId))
        try {
            val decoded = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
            return CharArray(decoded.remaining()).also(decoded::get).also {
                if (decoded.hasArray()) decoded.array().fill('\u0000')
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun delete(hostId: Long) = crypto.delete(alias(hostId))

    private fun alias(hostId: Long) = "host-$hostId-password"
}
