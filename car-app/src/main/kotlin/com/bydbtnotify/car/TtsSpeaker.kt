package com.bydbtnotify.car

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.bydbtnotify.shared.LanguageDetector
import com.bydbtnotify.shared.NotifPacket
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class TtsSpeaker(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var ready = false
    private var focusRequest: AudioFocusRequest? = null
    private val pendingCount = AtomicInteger(0)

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
                    if (pendingCount.decrementAndGet() <= 0) {
                        pendingCount.set(0)
                        abandonAudioFocus()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (pendingCount.decrementAndGet() <= 0) {
                        pendingCount.set(0)
                        abandonAudioFocus()
                    }
                }
            })
            ready = true
        }
    }

    fun speakNotification(packet: NotifPacket, privacyMode: Boolean, forceFull: Boolean = false, speed: Float = 1.0f) {
        val sender = packet.sender.ifBlank { packet.title.ifBlank { packet.appName } }
        val spoken = if (privacyMode && !forceFull) {
            "New ${packet.appName} message from $sender."
        } else {
            buildString {
                if (packet.appName.isNotBlank()) append(packet.appName).append(". ")
                if (sender.isNotBlank() && !sender.equals(packet.appName, ignoreCase = true)) {
                    append(sender).append(" says: ")
                }
                if (packet.text.isNotBlank()) append(packet.text)
            }
        }
        // Smart English vs Tagalog/Filipino locale selection
        runCatching {
            val targetLocale = if (LanguageDetector.looksTagalogOrTaglish(spoken)) {
                Locale("fil", "PH")
            } else {
                Locale.US
            }
            if (tts?.isLanguageAvailable(targetLocale) ?: -1 >= TextToSpeech.LANG_AVAILABLE) {
                tts?.language = targetLocale
            }
            tts?.setSpeechRate(speed.coerceIn(0.8f, 1.4f))
        }
        speakText(spoken.trim(), interrupt = forceFull)
    }

    fun speakText(text: String, interrupt: Boolean = false) {
        if (!ready || text.isBlank()) return
        requestAudioFocus()
        val mode = if (interrupt || pendingCount.get() >= MAX_QUEUED_UTTERANCES) {
            pendingCount.set(1)
            TextToSpeech.QUEUE_FLUSH
        } else {
            pendingCount.incrementAndGet()
            TextToSpeech.QUEUE_ADD
        }
        tts?.speak(text, mode, null, "byd-notif-${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        pendingCount.set(0)
        tts?.stop()
        abandonAudioFocus()
    }

    fun shutdown() {
        ready = false
        pendingCount.set(0)
        try {
            tts?.setOnUtteranceProgressListener(null)
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        abandonAudioFocus()
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (focusRequest != null) return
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

    companion object {
        private const val MAX_QUEUED_UTTERANCES = 3
    }
}
