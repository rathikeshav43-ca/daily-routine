package com.dayroutine.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Emergency-vault encryption. Byte-for-byte the same as the contacts' web page (firebase/web/crypto.js):
 *
 *   salt     = SHA-256("lm-vault:" + vaultId + ":" + email)[0..16]
 *   master   = PBKDF2-HMAC-SHA256(code, salt, 200 000) → 32 bytes
 *   wrapKey  = HKDF-SHA256(master, info "lm-vault-wrap")   — unwraps the vault key, never leaves a device
 *   authKey  = HKDF-SHA256(master, info "lm-vault-auth")   — proof sent to the server
 *   verifier = hex(SHA-256(authKey))                       — the only thing the server stores
 *   sealed   = iv(12) ‖ AES-256-GCM(ciphertext ‖ tag)
 *
 * Pure JVM (no Android or Firebase classes), so LogicTest can pin it against the web page's vectors.
 */
object VCrypto {
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // no I, O, 0, 1: easy to read aloud and copy
    const val ITER = 200_000
    private val rnd = SecureRandom()

    fun newCode(): String = String(CharArray(12) { ALPHABET[rnd.nextInt(ALPHABET.length)] })
    fun norm(code: String) = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
    fun pretty(code: String) = norm(code).chunked(4).joinToString("-")

    fun salt(vaultId: String, email: String): ByteArray =
        sha256("lm-vault:$vaultId:${email.trim().lowercase()}".toByteArray()).copyOf(16)

    class Keys(val wrap: ByteArray, val auth: ByteArray) {
        val verifier: String get() = hex(sha256(auth))
    }

    fun derive(code: String, salt: ByteArray, iter: Int = ITER): Keys {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val master = f.generateSecret(PBEKeySpec(norm(code).toCharArray(), salt, iter, 256)).encoded
        return Keys(hkdf(master, "lm-vault-wrap"), hkdf(master, "lm-vault-auth"))
    }

    /** RFC 5869 with no salt (= 32 zero bytes) and one 32-byte block of output. */
    fun hkdf(ikm: ByteArray, info: String): ByteArray {
        val prk = hmac(ByteArray(32), ikm)
        return hmac(prk, info.toByteArray() + byteArrayOf(1))
    }

    fun newKey(): ByteArray = ByteArray(32).also { rnd.nextBytes(it) }

    fun seal(key: ByteArray, data: ByteArray, iv: ByteArray = ByteArray(12).also { rnd.nextBytes(it) }): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return iv + c.doFinal(data)
    }

    fun open(key: ByteArray, sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        return c.doFinal(sealed, 12, sealed.size - 12)
    }

    fun gzip(b: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }

    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)
}
