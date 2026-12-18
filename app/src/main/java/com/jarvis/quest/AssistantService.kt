package com.jarvis.quest

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Service de premier plan (type "microphone") qui tourne en arrière-plan :
 *  1. écoute en continu le mot-clé « Jarvis » (grammaire Vosk réduite) ;
 *  2. enregistre la question jusqu'au silence (Vosk, français, hors ligne) ;
 *  3. exécute une commande Spotify ou interroge Claude ;
 *  4. lit la réponse avec la synthèse vocale Android.
 */
class AssistantService : Service() {

    private lateinit var speaker: Speaker
    private lateinit var spotify: SpotifyController
    private lateinit var claude: ClaudeClient
    private lateinit var audioManager: AudioManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private val history = ArrayDeque<ClaudeClient.Turn>()
    private var lastExchangeAt = 0L

    @Volatile private var running = false
    @Volatile private var restartMicRequested = false
    @Volatile private var micSilenced = false
    @Volatile private var currentSessionId = -1
    @Volatile private var lastStatus = ""
    @Volatile private var sleeping = false
    private var worker: Thread? = null
    private var micAlertShown = false

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val session = currentSessionId
            if (session == -1) return
            val mine = configs.firstOrNull { it.clientAudioSessionId == session } ?: return
            if (mine.isClientSilenced != micSilenced) {
                micSilenced = mine.isClientSilenced
                Log.i(TAG, "Micro coupé par le système : $micSilenced")
            }
        }
    }

    private sealed class SessionOutcome {
        data class Question(val text: String) : SessionOutcome()
        data class MicLost(val reason: String) : SessionOutcome()
        object Restart : SessionOutcome()
        object Stopped : SessionOutcome()
    }

    private enum class Mode { WAKE, QUESTION }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        spotify = SpotifyController(this)
        claude = ClaudeClient { Config.apiKey(this) }
        speaker = Speaker(this) { status ->
            when (status) {
                Speaker.Status.NO_ENGINE -> Notifier.showInfo(
                    this, "Synthèse vocale absente",
                    "Aucun moteur de synthèse vocale n'est installé sur le casque. Installez par exemple " +
                        "RHVoice ou eSpeak NG (APK), puis relancez Jarvis."
                )
                Speaker.Status.NO_FRENCH_VOICE -> Notifier.showInfo(
                    this, "Voix française absente",
                    "Le moteur de synthèse vocale n'a pas de voix française. Installez une voix française " +
                        "(par exemple dans RHVoice)."
                )
                Speaker.Status.READY -> Unit
            }
        }
        audioManager.registerAudioRecordingCallback(recordingCallback, mainHandler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: Config.ACTION_START

        if (action == Config.ACTION_STOP) {
            Config.setServiceEnabled(this, false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!hasMicPermission()) {
            // Pas de micro : on ne plante pas, on prévient et on attend l'utilisateur.
            Log.w(TAG, "Permission micro manquante")
            Notifier.showPermissionMissing(this)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!startAsForeground()) return START_NOT_STICKY

        Config.setServiceEnabled(this, true)
        Notifier.clearAlert(this)
        if (action == Config.ACTION_RESTART_MIC) {
            restartMicRequested = true
            // On ne réveille le fil que s'il attend avant un nouvel essai.
            if (sleeping) worker?.interrupt()
        }
        startWorkerIfNeeded()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        worker = null
        audioManager.unregisterAudioRecordingCallback(recordingCallback)
        speaker.shutdown()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Démarrage
    // ------------------------------------------------------------------

    private fun startAsForeground(): Boolean {
        return try {
            startForeground(
                Config.NOTIF_ID_SERVICE,
                Notifier.buildServiceNotification(this, lastStatus.ifEmpty { "Démarrage…" }),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            true
        } catch (e: Exception) {
            // Android 14 refuse l'accès micro à un service lancé depuis l'arrière-plan
            // (ex. redémarrage automatique). L'utilisateur peut le relancer d'un geste.
            Log.w(TAG, "Démarrage au premier plan refusé par le système", e)
            Notifier.showTapToStart(this)
            stopSelf()
            false
        }
    }

    private fun startWorkerIfNeeded() {
        if (worker?.isAlive == true) return
        running = true
        worker = Thread({ runSafely() }, "jarvis-listener").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    private fun runSafely() {
        try {
            listenLoop()
        } catch (e: Throwable) {
            Log.e(TAG, "Erreur fatale de la boucle d'écoute", e)
            Notifier.showInfo(this, "Jarvis s'est arrêté", "Erreur : ${e.message ?: e.javaClass.simpleName}")
        } finally {
            if (running) {
                running = false
                mainHandler.post { stopSelf() }
            }
        }
    }

    // ------------------------------------------------------------------
    // Boucle principale
    // ------------------------------------------------------------------

    private fun listenLoop() {
        updateStatus("Préparation du modèle vocal…")
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val modelDir = ModelInstaller.install(this)
        if (modelDir == null) {
            Notifier.showInfo(
                this, "Modèle vocal manquant",
                "Le modèle Vosk français n'est pas dans l'APK. Relancez le workflow GitHub Actions."
            )
            return
        }

        val wakePhrases = listOf(Config.WAKE_WORD)
        // Grammaire limitée à ["jarvis", "[unk]"] : reconnaissance du mot-clé très légère.
        val grammar = JSONArray().put(Config.WAKE_WORD).put("[unk]").toString()
        Log.i(TAG, "Grammaire du mot-clé : $grammar")

        Model(modelDir.absolutePath).use { model ->
            Recognizer(model, Config.SAMPLE_RATE.toFloat(), grammar).use { wakeRecognizer ->
                Recognizer(model, Config.SAMPLE_RATE.toFloat()).use { questionRecognizer ->
                    while (running) {
                        if (!hasMicPermission()) {
                            Notifier.showPermissionMissing(this)
                            updateStatus("En attente de l'autorisation micro")
                            sleepQuietly(Config.MIC_RETRY_DELAY_MS)
                            continue
                        }
                        val record = openRecorder()
                        if (record == null) {
                            onMicUnavailable("Le micro n'a pas pu être ouvert.")
                            continue
                        }
                        val outcome = try {
                            captureSession(record, wakeRecognizer, questionRecognizer, wakePhrases)
                        } finally {
                            closeRecorder(record)
                        }
                        when (outcome) {
                            is SessionOutcome.Question -> handleQuestion(outcome.text)
                            is SessionOutcome.MicLost -> onMicUnavailable(outcome.reason)
                            SessionOutcome.Restart -> Unit
                            SessionOutcome.Stopped -> return
                        }
                    }
                }
            }
        }
    }

    /**
     * Lit le micro jusqu'à obtenir une question complète, ou jusqu'à un problème
     * de micro. Le micro est libéré pendant que Jarvis réfléchit et parle.
     */
    private fun captureSession(
        record: AudioRecord,
        wakeRecognizer: Recognizer,
        questionRecognizer: Recognizer,
        wakePhrases: List<String>
    ): SessionOutcome {
        val buffer = ShortArray(Config.SAMPLE_RATE / 10) // 100 ms
        micSilenced = false
        currentSessionId = record.audioSessionId
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            return SessionOutcome.MicLost("Le micro est occupé.")
        }

        var mode = Mode.WAKE
        var questionStartedAt = 0L
        var heardSpeech = false
        var zeroAudioMs = 0L
        var healthyAudioMs = 0L
        wakeRecognizer.reset()
        updateStatus(listeningStatus())

        while (running) {
            if (restartMicRequested) {
                restartMicRequested = false
                return SessionOutcome.Restart
            }

            val read = record.read(buffer, 0, buffer.size)
            if (read < 0) return SessionOutcome.MicLost("Erreur de lecture du micro ($read).")
            if (read == 0) continue
            val chunkMs = read * 1000L / Config.SAMPLE_RATE

            // Micro coupé : signalé par le système, ou flux de zéros absolus.
            if (micSilenced) return SessionOutcome.MicLost("Le micro est utilisé par une autre application.")
            if (isDigitalSilence(buffer, read)) {
                zeroAudioMs += chunkMs
                if (zeroAudioMs >= ZERO_AUDIO_LIMIT_MS) {
                    return SessionOutcome.MicLost("Le micro est coupé par le système.")
                }
            } else {
                zeroAudioMs = 0
                healthyAudioMs += chunkMs
                if (micAlertShown && healthyAudioMs > 2_000) {
                    micAlertShown = false
                    Notifier.clearAlert(this)
                }
            }

            when (mode) {
                Mode.WAKE -> {
                    val isFinal = wakeRecognizer.acceptWaveForm(buffer, read)
                    val text = if (isFinal) {
                        field(wakeRecognizer.result, "text")
                    } else {
                        field(wakeRecognizer.partialResult, "partial")
                    }
                    if (containsWakeWord(text, wakePhrases)) {
                        Log.i(TAG, "Mot-clé détecté : $text")
                        wakeRecognizer.reset()
                        questionRecognizer.reset()
                        mode = Mode.QUESTION
                        questionStartedAt = SystemClock.elapsedRealtime()
                        heardSpeech = false
                        playListeningBeep()
                        updateStatus("Je vous écoute…")
                    }
                }

                Mode.QUESTION -> {
                    val isFinal = questionRecognizer.acceptWaveForm(buffer, read)
                    val elapsed = SystemClock.elapsedRealtime() - questionStartedAt
                    if (isFinal) {
                        val text = cleanQuestion(field(questionRecognizer.result, "text"), wakePhrases)
                        if (text.isNotEmpty()) return SessionOutcome.Question(text)
                    } else if (field(questionRecognizer.partialResult, "partial").isNotBlank()) {
                        heardSpeech = true
                    }

                    if (!heardSpeech && elapsed > Config.QUESTION_START_TIMEOUT_MS) {
                        // Rien entendu après "Jarvis" : retour à l'écoute du mot-clé.
                        mode = Mode.WAKE
                        wakeRecognizer.reset()
                        updateStatus(listeningStatus())
                    } else if (elapsed > Config.QUESTION_MAX_DURATION_MS) {
                        val text = cleanQuestion(field(questionRecognizer.finalResult, "text"), wakePhrases)
                        if (text.isNotEmpty()) return SessionOutcome.Question(text)
                        mode = Mode.WAKE
                        wakeRecognizer.reset()
                        updateStatus(listeningStatus())
                    }
                }
            }
        }
        return SessionOutcome.Stopped
    }

    // ------------------------------------------------------------------
    // Traitement d'une question
    // ------------------------------------------------------------------

    private fun handleQuestion(text: String) {
        Log.i(TAG, "Question : $text")
        when (val command = CommandParser.parse(text)) {
            CommandParser.Command.PlayMusic -> {
                updateStatus("Spotify : lecture")
                speaker.speakBlocking(spotify.playMusic())
            }
            CommandParser.Command.Pause -> {
                updateStatus("Spotify : pause")
                spotify.pause()
            }
            CommandParser.Command.Next -> {
                updateStatus("Spotify : suivant")
                spotify.next()
            }
            CommandParser.Command.Previous -> {
                updateStatus("Spotify : précédent")
                spotify.previous()
            }
            is CommandParser.Command.Search -> {
                updateStatus("Spotify : recherche « ${command.query} »")
                speaker.speakBlocking(spotify.search(command.query))
            }
            is CommandParser.Command.Ask -> askClaude(command.question)
        }
    }

    private fun askClaude(question: String) {
        updateStatus("Je réfléchis…")
        val now = SystemClock.elapsedRealtime()
        if (now - lastExchangeAt > Config.HISTORY_TTL_MS) history.clear()

        when (val result = claude.ask(question, history.toList())) {
            is ClaudeClient.Result.Success -> {
                history.addLast(ClaudeClient.Turn(question, result.text))
                while (history.size > Config.HISTORY_TURNS) history.removeFirst()
                lastExchangeAt = SystemClock.elapsedRealtime()
                updateStatus("Réponse en cours…")
                speaker.speakBlocking(result.text)
            }
            is ClaudeClient.Result.Failure -> {
                Log.w(TAG, "Échec Claude : ${result.detail}")
                speaker.speakBlocking(result.spokenMessage)
            }
        }
    }

    // ------------------------------------------------------------------
    // Micro
    // ------------------------------------------------------------------

    private fun openRecorder(): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(
            Config.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return null
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                Config.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, Config.SAMPLE_RATE * 2)
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Accès micro refusé", e)
            return null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Configuration micro refusée", e)
            return null
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        return record
    }

    private fun closeRecorder(record: AudioRecord) {
        currentSessionId = -1
        try {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Arrêt du micro", e)
        }
        record.release()
    }

    private fun onMicUnavailable(reason: String) {
        Log.w(TAG, "Micro indisponible : $reason")
        micAlertShown = true
        Notifier.showMicUnavailable(this, reason)
        updateStatus("Micro indisponible, nouvel essai dans 10 s")
        sleepQuietly(Config.MIC_RETRY_DELAY_MS)
    }

    private fun isDigitalSilence(buffer: ShortArray, length: Int): Boolean {
        for (i in 0 until length) if (buffer[i].toInt() != 0) return false
        return true
    }

    private fun playListeningBeep() {
        if (!Config.PLAY_LISTENING_BEEP) return
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            mainHandler.postDelayed({ tone.release() }, 400)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Bip impossible", e)
        }
    }

    // ------------------------------------------------------------------
    // Utilitaires
    // ------------------------------------------------------------------

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun listeningStatus(): String = "À l'écoute — dites « Jarvis »"

    private fun updateStatus(status: String) {
        if (status == lastStatus) return
        lastStatus = status
        if (running) Notifier.updateServiceNotification(this, status)
    }

    private fun sleepQuietly(ms: Long) {
        sleeping = true
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
            // Réveil anticipé (relance du micro demandée ou arrêt du service).
        } finally {
            sleeping = false
        }
    }

    private fun field(json: String, name: String): String =
        try {
            JSONObject(json).optString(name).trim()
        } catch (e: Exception) {
            ""
        }

    private fun containsWakeWord(text: String, wakePhrases: List<String>): Boolean {
        if (text.isEmpty()) return false
        val padded = " ${text.lowercase()} "
        return wakePhrases.any { padded.contains(" $it ") }
    }

    /** Retire "[unk]" et le mot-clé éventuellement capté au début de la question. */
    private fun cleanQuestion(text: String, wakePhrases: List<String>): String {
        var result = text.replace("[unk]", " ").replace(Regex("\\s+"), " ").trim()
        for (phrase in wakePhrases) {
            if (result.startsWith("$phrase ")) result = result.removePrefix(phrase).trim()
        }
        return if (result == "" || wakePhrases.contains(result)) "" else result
    }

    companion object {
        private const val TAG = "JarvisService"

        /** 15 s de zéros absolus = micro coupé (un vrai micro n'est jamais parfaitement muet). */
        private const val ZERO_AUDIO_LIMIT_MS = 15_000L
    }
}
