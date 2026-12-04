package com.bydbtnotify.car

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.bydbtnotify.shared.NotifPacket
import java.util.Locale

class TtsSpeaker(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var ready = false
    private var focusRequest: AudioFocusRequest? = null

    private val navAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            tts?.setAudioAttributes(navAudioAttributes)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    abandonAudioFocus()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    abandonAudioFocus()
                }
            })
            ready = true
        }
    }

    fun speakNotification(packet: NotifPacket, privacyMode: Boolean, forceFull: Boolean = false) {
        val spoken = if (privacyMode && !forceFull) {
            val sender = packet.title.ifBlank { packet.appName }
            "New notification from ${packet.appName}. $sender."
        } else {
            buildString {
                if (packet.appName.isNotBlank()) append(packet.appName).append(". ")
                if (packet.title.isNotBlank() && !packet.title.equals(packet.appName, ignoreCase = true)) {
                    append(packet.title).append(". ")
                }
                if (packet.text.isNotBlank()) append(packet.text)
            }
        }
        speakText(spoken.trim())
    }

    fun speakText(text: String) {
        if (!ready || text.isBlank()) return
        requestAudioFocus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "byd-notif-${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        tts?.stop()
        abandonAudioFocus()
    }

    fun shutdown() {
        ready = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        abandonAudioFocus()
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(navAudioAttributes)
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = req
        am.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        am.abandonAudioFocusRequest(req)
        focusRequest = null
    }
}
