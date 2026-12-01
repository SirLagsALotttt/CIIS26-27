package com.example.ciis2627.feature.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import java.util.Locale

/** One engine per active run; all methods are called on the main thread. */
class VoiceAssistant(context: Context) {
    private data class Cue(val id: String, val text: String, val priority: Int, val expires: Long)
    private val handler = Handler(Looper.getMainLooper())
    private val pending = mutableListOf<Cue>()
    private var active: Cue? = null
    private var token = 0L
    private var engine: TextToSpeech? = null
    private var closed = false
    var ready by mutableStateOf(false); private set
    var initialized by mutableStateOf(false); private set
    var status by mutableStateOf("Initializing voice"); private set
    var muted by mutableStateOf(false); private set
    private var blocked = false
    private var paused = false
    init {
        engine = TextToSpeech(context.applicationContext) { result -> handler.post {
            if (!closed) {
                ready = result == TextToSpeech.SUCCESS && (engine?.setLanguage(Locale.US) ?: -2) >= 0
                initialized = true
                status = if (ready) "JoyRun voice ready" else "Voice unavailable — check English TTS"
                engine?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) { complete(id) }
                    override fun onError(id: String?) { complete(id) }
                })
                pump()
            }
        } }
    }
    private fun complete(id: String?) { handler.post { if (id == token.toString()) { active = null; pump() } } }
    fun mute(value: Boolean) { muted = value; if(value) clear() else pump() }
    fun pause(value: Boolean) { paused = value; if(value) clear() else pump() }
    fun navigationBusy(value: Boolean) {
        blocked = value
        if (value && (active?.priority ?: 100) < 90) {
            active?.let { if(it.expires > SystemClock.elapsedRealtime()) pending.add(it) }
            interrupt()
        }
        pump()
    }
    fun clearNavigation() {
        pending.removeAll { it.priority >= 90 }
        if ((active?.priority ?: 0) >= 90) interrupt()
    }
    fun announce(id: String, text: String, priority: Int = 40, ttlMs: Long = 60000) {
        if (closed || muted || paused || text.isBlank()) return
        if (active?.id == id || pending.any { it.id == id }) return
        val cue = Cue(id, text, priority, SystemClock.elapsedRealtime() + ttlMs)
        if (priority >= 90) {
            pending.removeAll { it.priority >= 90 }
            if (active != null && priority > active!!.priority) {
                active?.let { if(it.priority < 90 && it.expires > SystemClock.elapsedRealtime()) pending.add(it) }
                interrupt()
            }
        }
        pending.add(cue); pump()
    }
    private fun interrupt() { token++; engine?.stop(); active = null }
    private fun clear() { pending.clear(); interrupt() }
    private fun pump() {
        if (closed || !ready || muted || paused || active != null) return
        pending.removeAll { it.expires <= SystemClock.elapsedRealtime() }
        val cue = pending.filter { !blocked || it.priority >= 90 }.maxByOrNull { it.priority } ?: return
        pending.remove(cue); active = cue; token++
        if (engine?.speak(cue.text, TextToSpeech.QUEUE_FLUSH, null, token.toString()) != TextToSpeech.SUCCESS) {
            active = null; status = "Voice playback failed"
        }
    }
    fun close() { closed = true; clear(); engine?.shutdown(); engine = null }
}
