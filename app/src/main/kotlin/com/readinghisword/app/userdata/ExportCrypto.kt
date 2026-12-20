package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * "Protect with a passphrase" (docs/export-format.md): the export JSON, encrypted with AES-256-GCM under a key
 * derived from the passphrase with PBKDF2-HMAC-SHA256 (310,000 iterations, 16-byte random salt), in a small
 * JSON envelope. Standard algorithms only, so a file can be opened without the app (the doc shows how).
 * There is no recovery: without the passphrase the file can't be read.
 */
object ExportCrypto {
    const val ENC = "AES-256-GCM"
    const val KDF = "PBKDF2-HMAC-SHA256"
    const val ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 32
    /** Envelopes asking for more work than this are refused rather than tying up the phone. */
    private const val MAX_ITERATIONS = 10_000_000

    class WrongPassphrase : Exception("wrong passphrase or damaged file")

    fun isEnvelope(o: JsonObject) = o["enc"] != null && o["data"] != null

    fun encrypt(plain: String, passphrase: String, random: SecureRandom = SecureRandom()): JsonObject {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val key = pbkdf2(passphrase, salt, ITERATIONS)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        val data = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return buildJsonObject {
            put("app", ExportFormat.APP)
            put("enc", ENC)
            put("kdf", KDF)
            put("iter", ITERATIONS)
            put("salt", b64.encodeToString(salt))
            put("iv", b64.encodeToString(iv))
            put("data", b64.encodeToString(data))
        }
    }

    /** The plain JSON text inside an envelope. Throws [WrongPassphrase] when the passphrase (or the file) is wrong. */
    fun decrypt(envelope: JsonObject, passphrase: String): String {
        fun s(k: String) = (envelope[k] as? JsonPrimitive)?.content ?: throw ExportFormat.NotAnExport("envelope lacks $k")
        if (s("enc") != ENC || s("kdf") != KDF) throw ExportFormat.NotAnExport("unknown encryption")
        val iter = (envelope["iter"] as? JsonPrimitive)?.longOrNull?.toInt() ?: throw ExportFormat.NotAnExport("envelope lacks iter")
        if (iter !in 1..MAX_ITERATIONS) throw ExportFormat.NotAnExport("bad iteration count")
        val b64 = Base64.getDecoder()
        val (salt, iv, data) = try {
            Triple(b64.decode(s("salt")), b64.decode(s("iv")), b64.decode(s("data")))
        } catch (_: IllegalArgumentException) {
            throw ExportFormat.NotAnExport("bad base64")
        }
        val key = pbkdf2(passphrase, salt, iter)
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            c.doFinal(data).toString(Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw WrongPassphrase()
        } catch (_: java.security.GeneralSecurityException) {
            throw WrongPassphrase()
        }
    }

    /**
     * PBKDF2 with HMAC-SHA256 (RFC 8018), written out because Android before 8.0 (API 26) has no
     * "PBKDF2WithHmacSHA256" key factory. The passphrase is UTF-8 encoded, as in WebCrypto and OpenSSL.
     */
    fun pbkdf2(passphrase: String, salt: ByteArray, iterations: Int, keyBytes: Int = KEY_BYTES): ByteArray {
        // HMAC with an empty key equals HMAC with one zero byte; SecretKeySpec refuses an empty array. (The UI asks for a passphrase.)
        val pw = passphrase.toByteArray(Charsets.UTF_8).let { if (it.isEmpty()) ByteArray(1) else it }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(pw, "HmacSHA256"))
        val hLen = mac.macLength
        val out = ByteArray(keyBytes)
        var block = 1
        var pos = 0
        val u = ByteArray(hLen)
        val t = ByteArray(hLen)
        while (pos < keyBytes) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            mac.doFinal(u, 0)
            u.copyInto(t)
            repeat(iterations - 1) {
                mac.update(u)
                mac.doFinal(u, 0)
                for (i in 0 until hLen) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            val n = minOf(hLen, keyBytes - pos)
            t.copyInto(out, pos, 0, n)
            pos += n
            block++
        }
        return out
    }
}
