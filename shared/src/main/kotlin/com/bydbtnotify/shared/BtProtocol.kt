package com.bydbtnotify.shared

import java.util.UUID

object BtProtocol {
    const val SERVICE_NAME = "BydBtNotify"
    val SERVICE_UUID: UUID = UUID.fromString("8b4f2c10-6e9a-4d3b-9a71-5e2c8f4a1d09")

    const val PROTOCOL_VERSION = 2

    const val TYPE_HELLO = "hello"
    const val TYPE_HELLO_ACK = "hello_ack"
    const val TYPE_NOTIFICATION = "notif"
    const val TYPE_PING = "ping"
    const val TYPE_PONG = "pong"
    const val TYPE_REPLY = "reply"
    const val TYPE_DISMISS = "dismiss"
    const val TYPE_DND = "dnd"
    const val TYPE_CAR_ALERT = "car_alert"

    const val CAT_CHAT = "chat"
    const val CAT_BANK = "bank"
    const val CAT_DELIVERY = "delivery"
    const val CAT_CALL = "call"
    const val CAT_GENERAL = "general"

    const val MAX_LINE_BYTES = 12288
    const val MAX_TEXT_LENGTH = 500
    const val MAX_TITLE_LENGTH = 160
}

data class NotifPacket(
    val id: String,
    val type: String = BtProtocol.TYPE_NOTIFICATION,
    val packageName: String = "",
    val appName: String = "",
    val sender: String = "",
    val title: String = "",
    val text: String = "",
    val deviceName: String = "",
    val appCount: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    // v2.0 fields
    val notifKey: String = "",
    val canReply: Boolean = false,
    val forcePrivate: Boolean = false,
    val allowTts: Boolean = true,
    val category: String = BtProtocol.CAT_GENERAL,
    val accentHex: String = "#38BDF8",
    val isCall: Boolean = false,
    val batteryPct: Int = -1,
    val isCharging: Boolean = false,
    val dndUntilMs: Long = 0L
) {
    fun toJsonLine(): String {
        val sb = StringBuilder(440)
        sb.append('{')
        sb.append("\"id\":\"").append(escapeJson(id)).append("\",")
        sb.append("\"type\":\"").append(escapeJson(type)).append("\",")
        sb.append("\"pkg\":\"").append(escapeJson(packageName)).append("\",")
        sb.append("\"app\":\"").append(escapeJson(appName.take(80))).append("\",")
        sb.append("\"sender\":\"").append(escapeJson(sender.take(100))).append("\",")
        sb.append("\"title\":\"").append(escapeJson(title.take(BtProtocol.MAX_TITLE_LENGTH))).append("\",")
        sb.append("\"text\":\"").append(escapeJson(text.take(BtProtocol.MAX_TEXT_LENGTH))).append("\",")
        sb.append("\"dev\":\"").append(escapeJson(deviceName.take(80))).append("\",")
        sb.append("\"apps\":").append(appCount).append(',')
        sb.append("\"ts\":").append(timestamp).append(',')
        sb.append("\"nkey\":\"").append(escapeJson(notifKey.take(200))).append("\",")
        sb.append("\"reply\":").append(if (canReply) 1 else 0).append(',')
        sb.append("\"priv\":").append(if (forcePrivate) 1 else 0).append(',')
        sb.append("\"tts\":").append(if (allowTts) 1 else 0).append(',')
        sb.append("\"cat\":\"").append(escapeJson(category)).append("\",")
        sb.append("\"color\":\"").append(escapeJson(accentHex)).append("\",")
        sb.append("\"call\":").append(if (isCall) 1 else 0).append(',')
        sb.append("\"bat\":").append(batteryPct).append(',')
        sb.append("\"chg\":").append(if (isCharging) 1 else 0).append(',')
        sb.append("\"dnd\":").append(dndUntilMs)
        sb.append("}\n")
        return sb.toString()
    }

    companion object {
        fun hello(deviceName: String, appCount: Int, batteryPct: Int = -1, isCharging: Boolean = false): NotifPacket =
            NotifPacket(
                id = "hello-${System.currentTimeMillis()}",
                type = BtProtocol.TYPE_HELLO,
                deviceName = deviceName,
                appCount = appCount,
                batteryPct = batteryPct,
                isCharging = isCharging
            )

        fun helloAck(deviceName: String): NotifPacket = NotifPacket(
            id = "ack-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_HELLO_ACK,
            deviceName = deviceName
        )

        fun ping(now: Long = System.currentTimeMillis(), batteryPct: Int = -1, isCharging: Boolean = false): NotifPacket =
            NotifPacket(
                id = "ping-$now",
                type = BtProtocol.TYPE_PING,
                timestamp = now,
                batteryPct = batteryPct,
                isCharging = isCharging
            )

        fun pong(originalTimestamp: Long): NotifPacket = NotifPacket(
            id = "pong-$originalTimestamp",
            type = BtProtocol.TYPE_PONG,
            timestamp = originalTimestamp
        )

        fun reply(notifKey: String, replyText: String): NotifPacket = NotifPacket(
            id = "reply-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_REPLY,
            notifKey = notifKey,
            text = replyText
        )

        fun dismiss(notifKey: String): NotifPacket = NotifPacket(
            id = "dismiss-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_DISMISS,
            notifKey = notifKey
        )

        fun dnd(dndUntilMs: Long): NotifPacket = NotifPacket(
            id = "dnd-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_DND,
            dndUntilMs = dndUntilMs
        )

        fun carAlert(title: String, text: String): NotifPacket = NotifPacket(
            id = "car-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_CAR_ALERT,
            appName = "BYD OverDrive",
            title = title,
            text = text
        )

        fun fromJsonLine(line: String): NotifPacket? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
            if (trimmed.length > BtProtocol.MAX_LINE_BYTES) return null

            val map = parseFlatJsonObject(trimmed) ?: return null
            return NotifPacket(
                id = map["id"] ?: System.currentTimeMillis().toString(),
                type = map["type"] ?: BtProtocol.TYPE_NOTIFICATION,
                packageName = map["pkg"] ?: "",
                appName = map["app"] ?: "",
                sender = map["sender"] ?: "",
                title = map["title"] ?: "",
                text = map["text"] ?: "",
                deviceName = map["dev"] ?: "",
                appCount = map["apps"]?.toIntOrNull() ?: 0,
                timestamp = map["ts"]?.toLongOrNull() ?: System.currentTimeMillis(),
                notifKey = map["nkey"] ?: "",
                canReply = (map["reply"] == "1" || map["reply"] == "true"),
                forcePrivate = (map["priv"] == "1" || map["priv"] == "true"),
                allowTts = (map["tts"] != "0" && map["tts"] != "false"),
                category = map["cat"] ?: BtProtocol.CAT_GENERAL,
                accentHex = map["color"]?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) } ?: "#38BDF8",
                isCall = (map["call"] == "1" || map["call"] == "true"),
                batteryPct = map["bat"]?.toIntOrNull() ?: -1,
                isCharging = (map["chg"] == "1" || map["chg"] == "true"),
                dndUntilMs = map["dnd"]?.toLongOrNull() ?: 0L
            )
        }

        private fun escapeJson(value: String): String {
            val out = StringBuilder(value.length + 16)
            for (ch in value) {
                when (ch) {
                    '\\' -> out.append("\\\\")
                    '"' -> out.append("\\\"")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> if (ch.code < 0x20) out.append(' ') else out.append(ch)
                }
            }
            return out.toString()
        }

        private fun parseFlatJsonObject(json: String): Map<String, String>? {
            val result = HashMap<String, String>(24)
            var i = 1
            val n = json.length - 1

            fun skipWs() {
                while (i < n && json[i].isWhitespace()) i++
            }

            fun readString(): String? {
                if (i >= n || json[i] != '"') return null
                i++
                val sb = StringBuilder()
                while (i < n) {
                    val c = json[i++]
                    if (c == '"') return sb.toString()
                    if (c == '\\') {
                        if (i >= n) return null
                        when (val esc = json[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > n) return null
                                val code = json.substring(i, i + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(c)
                    }
                }
                return null
            }

            while (i < n) {
                skipWs()
                if (i >= n) break
                val key = readString() ?: return null
                skipWs()
                if (i >= n || json[i] != ':') return null
                i++
                skipWs()
                if (i >= n) return null
                val value = if (json[i] == '"') {
                    readString() ?: return null
                } else {
                    val start = i
                    while (i < n && json[i] != ',' && !json[i].isWhitespace()) i++
                    json.substring(start, i)
                }
                result[key] = value
                skipWs()
                if (i < n && json[i] == ',') i++
            }
            return result
        }
    }
}
