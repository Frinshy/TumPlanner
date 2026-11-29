package app.tumplanner.server

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM for connector credentials. Layout: version byte, 12-byte nonce, ciphertext with tag.
 * [aad] binds a ciphertext to its owner and source, so a row copied to another user does not decrypt.
 */
class SecretBox(
    base64Key: String,
) {
    private val key: SecretKeySpec
    private val random = SecureRandom()

    init {
        val raw = Base64.getDecoder().decode(base64Key.trim())
        require(raw.size == KEY_BYTES) { "SECRETS_ENCRYPTION_KEY must be 32 bytes, base64 (openssl rand -base64 32)" }
        key = SecretKeySpec(raw, "AES")
    }

    fun seal(
        plain: String,
        aad: String,
    ): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val c = Cipher.getInstance(ALGO)
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad.toByteArray())
        return byteArrayOf(VERSION) + nonce + c.doFinal(plain.toByteArray())
    }

    fun open(
        sealed: ByteArray,
        aad: String,
    ): String {
        require(sealed.size > 1 + NONCE_BYTES && sealed[0] == VERSION) { "unknown secret format" }
        val c = Cipher.getInstance(ALGO)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 1, NONCE_BYTES))
        c.updateAAD(aad.toByteArray())
        return String(c.doFinal(sealed, 1 + NONCE_BYTES, sealed.size - 1 - NONCE_BYTES))
    }

    private companion object {
        const val ALGO = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }
}
