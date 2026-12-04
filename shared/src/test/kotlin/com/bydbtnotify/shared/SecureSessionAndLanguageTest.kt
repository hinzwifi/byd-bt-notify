package com.bydbtnotify.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureSessionAndLanguageTest {

    @Test
    fun aesGcmEncryptDecryptAndTamperRejection() {
        val key = SecureSession.generateKeyBase64()
        val wrongKey = SecureSession.generateKeyBase64()
        val packet = NotifPacket(
            id = "sec-1",
            appName = "GCash",
            sender = "GCash",
            title = "Payment",
            text = "Received PHP 2,000.00"
        )
        val wire = SecureSession.encryptLine(packet.toJsonLine(), key)
        assertNotNull(wire)
        assertTrue(SecureSession.isEncryptedFrame(wire!!))

        val decrypted = SecureSession.decryptLine(wire, key)
        assertNotNull(decrypted)
        val parsed = NotifPacket.fromJsonLine(decrypted!!)
        assertEquals("Received PHP 2,000.00", parsed?.text)

        // Wrong key must fail authentication
        assertNull(SecureSession.decryptLine(wire, wrongKey))

        // Tampered payload must fail authentication
        val tampered = wire.dropLast(3) + "XX\n"
        assertNull(SecureSession.decryptLine(tampered, key))
    }

    @Test
    fun qrPairingUriRoundTripAndValidation() {
        val key = SecureSession.generateKeyBase64()
        val uri = SecureSession.encodeQrUri("AA:BB:CC:DD:EE:FF", key, "BYD Seal 5 DM-i")
        val parsed = SecureSession.parseQrUri(uri)
        assertNotNull(parsed)
        assertEquals("AA:BB:CC:DD:EE:FF", parsed!!.mac)
        assertEquals(key, parsed.keyBase64)
        assertEquals("BYD Seal 5 DM-i", parsed.name)

        assertNull(SecureSession.parseQrUri("https://evil.example/pair"))
        assertNull(SecureSession.parseQrUri("bydbt://pair?mac=AA:BB&key=short"))
    }

    @Test
    fun tagalogAndEnglishDetection() {
        assertTrue(LanguageDetector.looksTagalogOrTaglish("Saan ka na? Papunta na ako sa bahay po."))
        assertTrue(LanguageDetector.looksTagalogOrTaglish("Ingat ka, tawag ako mamaya"))
        assertFalse(LanguageDetector.looksTagalogOrTaglish("Your GrabFood order is 5 minutes away."))
    }
}
