package com.bydbtnotify.car

import android.media.AudioManager
import android.media.ToneGenerator
import com.bydbtnotify.shared.BtProtocol

class ChimePlayer {
    private var generator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
    }.getOrNull()

    fun playForCategory(category: String) {
        val tone = when (category) {
            BtProtocol.CAT_CALL -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
            BtProtocol.CAT_BANK -> ToneGenerator.TONE_PROP_ACK
            BtProtocol.CAT_DELIVERY -> ToneGenerator.TONE_PROP_BEEP2
            else -> ToneGenerator.TONE_PROP_BEEP
        }
        runCatching { generator?.startTone(tone, 180) }
    }

    fun release() {
        runCatching { generator?.release() }
        generator = null
    }
}
