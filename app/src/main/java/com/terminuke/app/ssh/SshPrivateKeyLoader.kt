package com.terminuke.app.ssh

import com.terminuke.app.crypto.AndroidCryptoProvider
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.userauth.keyprovider.OpenSSHKeyFile
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.RSAPrivateCrtKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory
import org.bouncycastle.openssl.PEMEncryptedKeyPair
import org.bouncycastle.openssl.PEMKeyPair
import org.bouncycastle.openssl.PEMParser
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter
import org.bouncycastle.openssl.jcajce.JceOpenSSLPKCS8DecryptorProviderBuilder
import org.bouncycastle.openssl.jcajce.JcePEMDecryptorProviderBuilder
import org.bouncycastle.pkcs.PKCS8EncryptedPrivateKeyInfo
import java.io.StringReader
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.RSAPublicKeySpec

object SshPrivateKeyLoader {
    fun load(sshClient: SSHClient, privatePem: ByteArray, passphrase: CharArray?) =
        if (privatePem.toString(Charsets.US_ASCII).contains("-----BEGIN OPENSSH PRIVATE KEY-----")) {
            openSshProvider(privatePem, passphrase)
        } else {
            sshClient.loadKeys(loadKeyPair(privatePem, passphrase))
        }

    fun loadKeyPair(privatePem: ByteArray, passphrase: CharArray?): KeyPair {
        AndroidCryptoProvider.install()
        val pemText = privatePem.toString(Charsets.US_ASCII)
        require(pemText.contains("-----BEGIN ") && pemText.contains("PRIVATE KEY-----")) {
            "Choose a supported PEM or OpenSSH private key."
        }
        if (pemText.contains("-----BEGIN OPENSSH PRIVATE KEY-----")) {
            val provider = openSshProvider(privatePem, passphrase)
            return KeyPair(provider.public, provider.private)
        }

        val converter = JcaPEMKeyConverter().setProvider("BC")
        val objectFromPem = PEMParser(StringReader(pemText)).use { it.readObject() }
        return when (objectFromPem) {
            is PEMKeyPair -> converter.getKeyPair(objectFromPem)
            is PEMEncryptedKeyPair -> {
                val secret = requirePassphrase(passphrase)
                try {
                    converter.getKeyPair(objectFromPem.decryptKeyPair(JcePEMDecryptorProviderBuilder().setProvider("BC").build(secret)))
                } finally {
                    secret.fill('\u0000')
                }
            }
            is PKCS8EncryptedPrivateKeyInfo -> {
                val secret = requirePassphrase(passphrase)
                try {
                    val privateInfo = objectFromPem.decryptPrivateKeyInfo(
                        JceOpenSSLPKCS8DecryptorProviderBuilder().setProvider("BC").build(secret),
                    )
                    keyPairFromPrivateInfo(privateInfo, converter)
                } finally {
                    secret.fill('\u0000')
                }
            }
            is PrivateKeyInfo -> keyPairFromPrivateInfo(objectFromPem, converter)
            else -> throw IllegalArgumentException("Unsupported private-key PEM format.")
        }
    }

    private fun keyPairFromPrivateInfo(privateInfo: PrivateKeyInfo, converter: JcaPEMKeyConverter): KeyPair {
        val privateParams = PrivateKeyFactory.createKey(privateInfo)
        return when (privateParams) {
            is Ed25519PrivateKeyParameters -> {
                val curve = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)
                val seed = privateParams.encoded
                try {
                    val public = EdDSAPublicKey(
                        EdDSAPublicKeySpec(privateParams.generatePublicKey().encoded, curve),
                    )
                    val private = EdDSAPrivateKey(EdDSAPrivateKeySpec(seed, curve))
                    KeyPair(public, private)
                } finally {
                    seed.fill(0)
                }
            }
            is RSAPrivateCrtKeyParameters -> {
                val privateKey = converter.getPrivateKey(privateInfo)
                val public = KeyFactory.getInstance("RSA", "BC").generatePublic(
                    RSAPublicKeySpec(privateParams.modulus, privateParams.publicExponent),
                )
                KeyPair(public, privateKey)
            }
            is ECPrivateKeyParameters -> {
                val privateKey = converter.getPrivateKey(privateInfo)
                val public = converter.getPublicKey(
                    SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(
                        ECPublicKeyParameters(privateParams.parameters.g.multiply(privateParams.d).normalize(), privateParams.parameters),
                    ),
                )
                KeyPair(public, privateKey)
            }
            else -> throw IllegalArgumentException("Unsupported private-key algorithm: ${privateParams::class.java.simpleName}")
        }
    }

    private fun openSshProvider(privatePem: ByteArray, passphrase: CharArray?): OpenSSHKeyFile {
        val text = privatePem.toString(Charsets.US_ASCII)
        val secret = passphrase?.copyOf()
        val finder = passwordFinder(secret)
        return try {
            OpenSSHKeyFile().apply { init(StringReader(text), null, finder) }
        } finally {
            secret?.fill('\u0000')
        }
    }

    private fun passwordFinder(passphrase: CharArray?): PasswordFinder = object : PasswordFinder {
        override fun reqPassword(resource: Resource<*>): CharArray = passphrase?.copyOf() ?: charArrayOf()
        override fun shouldRetry(resource: Resource<*>): Boolean = false
    }

    private fun requirePassphrase(passphrase: CharArray?): CharArray =
        passphrase?.copyOf() ?: throw IllegalArgumentException("This private key is encrypted; enter its passphrase.")
}
