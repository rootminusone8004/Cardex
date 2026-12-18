package com.rootminusone8004.cardex.sync

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption for everything Cardex puts in a repository. A 256-bit key is derived from the
 * user's passphrase with PBKDF2-HMAC-SHA256; each file is sealed with AES-256-GCM under a fresh
 * random nonce, with the file's path bound in as associated data so files can't be swapped.
 */
object SyncCrypto {

    const val KDF = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS = 310_000
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'D'.code.toByte(), 'X'.code.toByte(), '1'.code.toByte())
    private const val NONCE = 12
    private const val TAG_BITS = 128

    private val random = SecureRandom()

    fun newSalt(): ByteArray = ByteArray(16).also(random::nextBytes)

    fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(key: ByteArray, plain: ByteArray, path: String): ByteArray {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(path.toByteArray())
        return MAGIC + nonce + cipher.doFinal(plain)
    }

    /** The plain bytes, or null if [sealed] was not made with this key for this path (or was altered). */
    fun decrypt(key: ByteArray, sealed: ByteArray, path: String): ByteArray? {
        if (sealed.size < MAGIC.size + NONCE + TAG_BITS / 8 || !sealed.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            return null
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BITS, sealed, MAGIC.size, NONCE),
        )
        cipher.updateAAD(path.toByteArray())
        return try {
            cipher.doFinal(sealed, MAGIC.size + NONCE, sealed.size - MAGIC.size - NONCE)
        } catch (e: AEADBadTagException) {
            null
        }
    }

    /** A keyed fingerprint of [data]: names image files without revealing anything about them. */
    fun fingerprint(key: ByteArray, data: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data).joinToString("") { "%02x".format(it) }.take(40)
    }
}
