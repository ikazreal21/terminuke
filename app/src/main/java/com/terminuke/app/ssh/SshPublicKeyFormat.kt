package com.terminuke.app.ssh

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64

object SshPublicKeyFormat {
    fun keyType(key: PublicKey): String = when (key) {
        is RSAPublicKey -> "ssh-rsa"
        is ECPublicKey -> "ecdsa-sha2-nistp${key.params.curve.field.fieldSize}"
        else -> if (key.algorithm.equals("EdDSA", ignoreCase = true) || key.algorithm.equals("Ed25519", ignoreCase = true)) {
            "ssh-ed25519"
        } else {
            throw IllegalArgumentException("Unsupported SSH public-key algorithm: ${key.algorithm}")
        }
    }

    fun fingerprintSha256(key: PublicKey): String = "SHA256:" + Base64.getEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(encode(key)))

    fun authorizedKeysLine(key: PublicKey, comment: String = "terminuke"): String {
        val safeComment = comment.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64).ifBlank { "terminuke" }
        return "${keyType(key)} ${Base64.getEncoder().withoutPadding().encodeToString(encode(key))} $safeComment"
    }

    fun encode(key: PublicKey): ByteArray {
        val output = ByteArrayOutputStream()
        val data = DataOutputStream(output)
        fun putString(value: ByteArray) { data.writeInt(value.size); data.write(value) }
        fun putMpint(value: BigInteger) = putString(value.toByteArray())
        when (key) {
            is RSAPublicKey -> {
                putString("ssh-rsa".toByteArray(Charsets.US_ASCII))
                putMpint(key.publicExponent)
                putMpint(key.modulus)
            }
            is ECPublicKey -> {
                val curve = "nistp${key.params.curve.field.fieldSize}"
                putString("ecdsa-sha2-$curve".toByteArray(Charsets.US_ASCII))
                putString(curve.toByteArray(Charsets.US_ASCII))
                val size = (key.params.curve.field.fieldSize + 7) / 8
                putString(byteArrayOf(4) + key.w.affineX.toFixedBytes(size) + key.w.affineY.toFixedBytes(size))
            }
            else -> {
                require(keyType(key) == "ssh-ed25519")
                val rawKey = key.encoded.takeLast(32).toByteArray()
                require(rawKey.size == 32) { "Invalid Ed25519 public key encoding." }
                putString("ssh-ed25519".toByteArray(Charsets.US_ASCII))
                putString(rawKey)
            }
        }
        return output.toByteArray()
    }

    private fun BigInteger.toFixedBytes(size: Int): ByteArray {
        val bytes = toByteArray().let { if (it.size > size) it.copyOfRange(it.size - size, it.size) else it }
        return ByteArray(size - bytes.size) + bytes
    }
}
