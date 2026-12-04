package com.bydbtnotify.shared

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class QrPairingPayload(
    val mac: String,
    val keyBase64: String,
    val name: String
)

object SecureSession {
    private const val AES_ALGO = "AES"
    private const val GCM_TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ENC_PREFIX = "ENC1:"
    private val rng = SecureRandom()

    fun generateKeyBase64(): String {
        val bytes = ByteArray(32)
        rng.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun decodeKey(keyBase64: String): ByteArray? {
        return try {
            val raw = Base64.getUrlDecoder().decode(keyBase64.trim())
            if (raw.size == 32) raw else null
        } catch (_: Exception) {
            null
        }
    }

    fun fingerprint6(keyBase64: String): String {
        val raw = decodeKey(keyBase64) ?: return "------"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw)
        return digest.take(3).joinToString("") { "%02X".format(it) }
    }

    fun encodeQrUri(mac: String, keyBase64: String, name: String): String {
        val safeName = name.replace("&", " ").replace("=", " ").take(40)
        return "bydbt://pair?mac=${mac.trim()}&key=${keyBase64.trim()}&name=$safeName"
    }

    fun parseQrUri(uri: String): QrPairingPayload? {
        val trimmed = uri.trim()
        if (!trimmed.startsWith("bydbt://pair?")) return null
        val query = trimmed.removePrefix("bydbt://pair?")
        val params = HashMap<String, String>()
        for (part in query.split("&")) {
            val idx = part.indexOf('=')
            if (idx > 0) {
                params[part.substring(0, idx)] = part.substring(idx + 1)
            }
        }
        val mac = params["mac"]?.trim().orEmpty()
        val key = params["key"]?.trim().orEmpty()
        val name = params["name"]?.trim().orEmpty().ifBlank { "BYD Car" }
        if (mac.isBlank() || decodeKey(key) == null) return null
        return QrPairingPayload(mac = mac, keyBase64 = key, name = name)
    }

    /**
     * Encrypts a UTF-8 JSON line using AES-256-GCM (authenticated encryption).
     * Returns "ENC1:<base64url(iv || ciphertext+tag)>\n".
     */
    fun encryptLine(plainJsonLine: String, keyBase64: String): String? {
        val keyBytes = decodeKey(keyBase64) ?: return null
        return try {
            val iv = ByteArray(IV_BYTES)
            rng.nextBytes(iv)
            val cipher = Cipher.getInstance(GCM_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, AES_ALGO), GCMParameterSpec(TAG_BITS, iv))
            val ct = cipher.doFinal(plainJsonLine.trim().toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            ENC_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(combined) + "\n"
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decrypts an "ENC1:..." line and verifies the GCM authentication tag.
     * Returns null if tampered, wrong key, or malformed.
     */
    fun decryptLine(wireLine: String, keyBase64: String): String? {
        val trimmed = wireLine.trim()
        if (!trimmed.startsWith(ENC_PREFIX)) return null
        val keyBytes = decodeKey(keyBase64) ?: return null
        return try {
            val combined = Base64.getUrlDecoder().decode(trimmed.removePrefix(ENC_PREFIX))
            if (combined.size <= IV_BYTES + 16) return null
            val iv = combined.copyOfRange(0, IV_BYTES)
            val ct = combined.copyOfRange(IV_BYTES, combined.size)
            val cipher = Cipher.getInstance(GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, AES_ALGO), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun isEncryptedFrame(line: String): Boolean = line.trim().startsWith(ENC_PREFIX)
}

object LanguageDetector {
    private val TAGALOG_WORDS = setOf(
        "ako", "ikaw", "siya", "tayo", "kami", "kayo", "sila",
        "nasa", "saan", "papunta", "kumain", "ingat", "salamat",
        "maya", "mamaya", "ngayon", "bukas", "kahapon", "dito", "doon",
        "po", "opo", "na", "pa", "lang", "naman", "talaga", "pandesal",
        "tawag", "bahay", "trabaho", "kuya", "ate", "nanay", "tatay"
    )

    fun looksTagalogOrTaglish(text: String): Boolean {
        val tokens = text.lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.length >= 2 }
        var hits = 0
        for (t in tokens) {
            if (t in TAGALOG_WORDS) {
                hits++
                if (hits >= 2) return true
            }
        }
        return false
    }
}
