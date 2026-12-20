package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class ExportCryptoTest {
    @Test
    fun pbkdf2MatchesTheStandard() {
        // RFC 7914 §11 test vector for PBKDF2-HMAC-SHA256.
        val dk = ExportCrypto.pbkdf2("passwd", "salt".toByteArray(), 1, 64)
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            dk.joinToString("") { "%02x".format(it) },
        )
        // And the JVM's own implementation, with a non-ASCII passphrase and more iterations.
        val salt = ByteArray(16) { it.toByte() }
        val jvm = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("Psalm 119:105 — λόγος".toCharArray(), salt, 1000, 256)).encoded
        assertArrayEquals(jvm, ExportCrypto.pbkdf2("Psalm 119:105 — λόγος", salt, 1000))
    }

    @Test
    fun rightPassphraseOpensWrongOneFailsCleanly() {
        val plain = ExportFormat.toText(ExportFormat.encode(TestData.sample(), "dev-a", "2026-12-20T00:00:00Z"))
        val env = ExportCrypto.encrypt(plain, "correct horse battery")
        assertTrue(ExportCrypto.isEnvelope(env))
        assertEquals("AES-256-GCM", env["enc"]!!.jsonPrimitive.content)
        assertEquals("PBKDF2-HMAC-SHA256", env["kdf"]!!.jsonPrimitive.content)
        assertEquals(310000, env["iter"]!!.jsonPrimitive.content.toInt())
        assertEquals(16, Base64.getDecoder().decode(env["salt"]!!.jsonPrimitive.content).size)
        assertEquals(12, Base64.getDecoder().decode(env["iv"]!!.jsonPrimitive.content).size)
        assertFalse("no plain text in the envelope", env.toString().contains("Creator"))

        assertEquals(plain, ExportCrypto.decrypt(env, "correct horse battery"))
        try {
            ExportCrypto.decrypt(env, "correct horse batterY")
            fail("wrong passphrase must not open the file")
        } catch (_: ExportCrypto.WrongPassphrase) {
        }
        // A damaged file fails the same way (GCM checks integrity).
        val data = Base64.getDecoder().decode(env["data"]!!.jsonPrimitive.content)
        data[5] = (data[5].toInt() xor 1).toByte()
        val damaged = JsonObject(env + ("data" to JsonPrimitive(Base64.getEncoder().encodeToString(data))))
        try {
            ExportCrypto.decrypt(damaged, "correct horse battery")
            fail("damaged file must not open")
        } catch (_: ExportCrypto.WrongPassphrase) {
        }
        // The decrypted text is an ordinary export.
        assertEquals(TestData.sample(), ExportFormat.decode(ExportFormat.parse(ExportCrypto.decrypt(env, "correct horse battery"))).data)
    }

    @Test
    fun saltAndIvAreFreshEachTime() {
        val a = ExportCrypto.encrypt("{}", "passphrase1")
        val b = ExportCrypto.encrypt("{}", "passphrase1")
        assertFalse(a["salt"] == b["salt"])
        assertFalse(a["iv"] == b["iv"])
    }
}
