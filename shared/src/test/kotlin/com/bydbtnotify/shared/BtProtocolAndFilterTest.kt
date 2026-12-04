package com.bydbtnotify.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BtProtocolAndFilterTest {

    @Test
    fun roundTripNotificationPacketWithV2Fields() {
        val original = NotifPacket(
            id = "n-123",
            type = BtProtocol.TYPE_NOTIFICATION,
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            sender = "Mom",
            title = "Family GC",
            text = "Line 1\n\"Quoted\" text",
            notifKey = "0|com.whatsapp|42|null|10123",
            canReply = true,
            forcePrivate = true,
            allowTts = false,
            category = BtProtocol.CAT_CHAT,
            accentHex = "#25D366",
            isCall = false,
            batteryPct = 87,
            isCharging = true,
            timestamp = 1764830000000L
        )
        val line = original.toJsonLine()
        val parsed = NotifPacket.fromJsonLine(line)
        assertNotNull(parsed)
        assertEquals(original.id, parsed!!.id)
        assertEquals(original.sender, parsed.sender)
        assertEquals(original.text, parsed.text)
        assertEquals(original.notifKey, parsed.notifKey)
        assertTrue(parsed.canReply)
        assertTrue(parsed.forcePrivate)
        assertFalse(parsed.allowTts)
        assertEquals("#25D366", parsed.accentHex)
        assertEquals(87, parsed.batteryPct)
        assertTrue(parsed.isCharging)
    }

    @Test
    fun roundTripHandshakeReplyDismissAndDnd() {
        val hello = NotifPacket.fromJsonLine(NotifPacket.hello("Xiaomi 17 Pro Max", 14, 92, true).toJsonLine())!!
        assertEquals(BtProtocol.TYPE_HELLO, hello.type)
        assertEquals("Xiaomi 17 Pro Max", hello.deviceName)
        assertEquals(14, hello.appCount)
        assertEquals(92, hello.batteryPct)
        assertTrue(hello.isCharging)

        val reply = NotifPacket.fromJsonLine(NotifPacket.reply("k1", "On my way!").toJsonLine())!!
        assertEquals(BtProtocol.TYPE_REPLY, reply.type)
        assertEquals("k1", reply.notifKey)
        assertEquals("On my way!", reply.text)

        val dismiss = NotifPacket.fromJsonLine(NotifPacket.dismiss("k1").toJsonLine())!!
        assertEquals(BtProtocol.TYPE_DISMISS, dismiss.type)
        assertEquals("k1", dismiss.notifKey)

        val dnd = NotifPacket.fromJsonLine(NotifPacket.dnd(999999L).toJsonLine())!!
        assertEquals(BtProtocol.TYPE_DND, dnd.type)
        assertEquals(999999L, dnd.dndUntilMs)
    }

    @Test
    fun rejectsMalformedOrOversizedJson() {
        assertNull(NotifPacket.fromJsonLine("not json"))
        assertNull(NotifPacket.fromJsonLine("{" + "a".repeat(BtProtocol.MAX_LINE_BYTES + 10) + "}"))
    }

    @Test
    fun otpRedactionMasksCodesOnlyInOtpContext() {
        val redacted = NotificationFilterEngine.sanitizeText("Your GCash OTP code is 482910. Do not share.", true)
        assertEquals("Your GCash OTP code is ••••••. Do not share.", redacted)

        val normal = NotificationFilterEngine.sanitizeText("Meet me at 1430 on Floor 1200", true)
        assertEquals("Meet me at 1430 on Floor 1200", normal)
    }

    @Test
    fun noisePromoAndDndWithVipBypass() {
        val cfg = FilterConfig(
            redactOtp = true,
            blockPromos = true,
            vipSenders = setOf("Mom", "Wife"),
            dndUntilMs = 2000L
        )
        assertTrue(NotificationFilterEngine.shouldDrop("WhatsApp", "WhatsApp", "Checking for new messages...", cfg, 1000L))
        assertTrue(NotificationFilterEngine.shouldDrop("WhatsApp", "WhatsApp", "3 messages from 2 chats", cfg, 1000L))
        assertTrue(NotificationFilterEngine.shouldDrop("Shopee", "Promo", "50% OFF Flash Sale Voucher!", cfg, 3000L))
        // Non-VIP blocked during DND
        assertTrue(NotificationFilterEngine.shouldDrop("Marco", "Marco", "Hey bro", cfg, 1000L))
        // VIP bypasses DND!
        assertFalse(NotificationFilterEngine.shouldDrop("Mom", "Family GC", "Call me please", cfg, 1000L))
    }
}
