package com.bydbtnotify.car

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagLog {
    private const val MAX_LINES = 200
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun i(tag: String, msg: String) {
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast("${fmt.format(Date())} [$tag] $msg")
        }
    }

    fun dump(): String = synchronized(lock) {
        if (lines.isEmpty()) "No diagnostic events yet." else lines.joinToString("\n")
    }

    fun clear() = synchronized(lock) { lines.clear() }
}
