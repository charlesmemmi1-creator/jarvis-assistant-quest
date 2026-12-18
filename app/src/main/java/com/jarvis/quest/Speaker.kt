package com.jarvis.quest

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Synthèse vocale française avec gestion du focus audio.
 *
 * On demande un focus « transitoire avec atténuation » (MAY_DUCK) : le son du jeu
 * est seulement baissé pendant que Jarvis parle, jamais coupé ni mis en pause.
 * Si un autre son prend le focus (appel, autre app), Jarvis se tait.
 */
class Speaker(context: Context, private val onStatus: (Status) -> Unit) {

    enum class Status { READY, NO_FRENCH_VOICE, NO_ENGINE }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    @Volatile private var ready = false
    @Volatile private var currentLatch: CountDownLatch? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.i(TAG, "Perte du focus audio : Jarvis se tait")
                tts.stop()
                currentLatch?.countDown()
            }
            // LOSS_TRANSIENT_CAN_DUCK : on continue à parler doucement.
        }
    }

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(focusListener)
        .setWillPauseWhenDucked(false)
        .setAcceptsDelayedFocusGain(false)
        .build()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        onInit(status)
    }

    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "Aucun moteur de synthèse vocale disponible (status=$status)")
            onStatus(Status.NO_ENGINE)
            return
        }
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { currentLatch?.countDown() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { currentLatch?.countDown() }
            override fun onError(utteranceId: String?, errorCode: Int) { currentLatch?.countDown() }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { currentLatch?.countDown() }
        })
        val result = tts.setLanguage(Locale.FRANCE)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "Voix française indisponible (result=$result), voix par défaut utilisée")
            ready = true
            onStatus(Status.NO_FRENCH_VOICE)
        } else {
            ready = true
            onStatus(Status.READY)
        }
    }

    fun isReady(): Boolean = ready

    /**
     * Prononce [text] et bloque jusqu'à la fin (à appeler hors du thread principal),
     * pour que le micro ne réécoute qu'après la réponse.
     */
    fun speakBlocking(text: String) {
        val clean = cleanForSpeech(text)
        if (clean.isEmpty()) return
        if (!ready) {
            Log.w(TAG, "TTS non prêt, texte ignoré : $clean")
            return
        }
        val latch = CountDownLatch(1)
        currentLatch = latch
        val focusGranted = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        try {
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val id = "jarvis-" + System.nanoTime()
            val result = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, params, id)
            if (result == TextToSpeech.SUCCESS) {
                // Garde-fou : ~120 ms par caractère, au moins 10 s.
                val maxWait = (clean.length * 120L).coerceAtLeast(10_000L)
                latch.await(maxWait, TimeUnit.MILLISECONDS)
            }
        } catch (e: InterruptedException) {
            tts.stop()
            Thread.currentThread().interrupt()
        } finally {
            currentLatch = null
            if (focusGranted) audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    fun stop() {
        tts.stop()
        currentLatch?.countDown()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }

    /** Retire le formatage Markdown que la synthèse lirait à voix haute. */
    private fun cleanForSpeech(text: String): String =
        text.replace(Regex("```.*?```", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("[*_#`>|~]"), " ")
            .replace(Regex("\\[(.*?)]\\((.*?)\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()

    companion object {
        private const val TAG = "JarvisSpeaker"
    }
}
