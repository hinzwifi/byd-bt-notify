package com.bydbtnotify.shared

import java.util.UUID

object BtProtocol {
    const val SERVICE_NAME = "BydBtNotify"
    val SERVICE_UUID: UUID = UUID.fromString("8b4f2c10-6e9a-4d3b-9a71-5e2c8f4a1d09")

    const val PROTOCOL_VERSION = 1

    const val TYPE_HELLO = "hello"
    const val TYPE_HELLO_ACK = "hello_ack"
    const val TYPE_NOTIFICATION = "notif"
    const val TYPE_PING = "ping"
    const val TYPE_PONG = "pong"

    const val MAX_LINE_BYTES = 8192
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
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toJsonLine(): String {
        val sb = StringBuilder(320)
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
        sb.append("\"ts\":").append(timestamp)
        sb.append("}\n")
        return sb.toString()
    }

    companion object {
        fun hello(deviceName: String, appCount: Int): NotifPacket = NotifPacket(
            id = "hello-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_HELLO,
            deviceName = deviceName,
            appCount = appCount
        )

        fun helloAck(deviceName: String): NotifPacket = NotifPacket(
            id = "ack-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_HELLO_ACK,
            deviceName = deviceName
        )

        fun ping(now: Long = System.currentTimeMillis()): NotifPacket = NotifPacket(
            id = "ping-$now",
            type = BtProtocol.TYPE_PING,
            timestamp = now
        )

        fun pong(originalTimestamp: Long): NotifPacket = NotifPacket(
            id = "pong-$originalTimestamp",
            type = BtProtocol.TYPE_PONG,
            timestamp = originalTimestamp
        )

        fun fromJsonLine(line: String): NotifPacket? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
            if (trimmed.length > BtProtocol.MAX_LINE_BYTES) return null

            val map = parseFlatJsonObject(trimmed) ?: return null
            val type = map["type"] ?: BtProtocol.TYPE_NOTIFICATION
            val id = map["id"] ?: System.currentTimeMillis().toString()
            val pkg = map["pkg"] ?: ""
            val app = map["app"] ?: ""
            val sender = map["sender"] ?: ""
            val title = map["title"] ?: ""
            val text = map["text"] ?: ""
            val dev = map["dev"] ?: ""
            val apps = map["apps"]?.toIntOrNull() ?: 0
            val ts = map["ts"]?.toLongOrNull() ?: System.currentTimeMillis()
            return NotifPacket(
                id = id,
                type = type,
                packageName = pkg,
                appName = app,
                sender = sender,
                title = title,
                text = text,
                deviceName = dev,
                appCount = apps,
                timestamp = ts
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
                    else -> if (ch.code < 0x20) {
                        out.append(' ')
                    } else {
                        out.append(ch)
                    }
                }
            }
            return out.toString()
        }

        private fun parseFlatJsonObject(json: String): Map<String, String>? {
            val result = HashMap<String, String>(12)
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
                                val hex = json.substring(i, i + 4)
                                val code = hex.toIntOrNull(16) ?: return null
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
