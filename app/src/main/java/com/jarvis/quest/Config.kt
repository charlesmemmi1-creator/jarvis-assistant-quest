package com.jarvis.quest

import android.content.Context
import android.content.SharedPreferences

/**
 * Constantes de l'application et accès aux réglages persistants.
 */
object Config {

    // ---------- API Anthropic ----------
    const val API_URL = "https://api.anthropic.com/v1/messages"
    const val API_VERSION = "2023-06-01"
    const val MODEL = "claude-opus-5-5"

    /**
     * Repli côté serveur si le modèle refuse une demande (stop_reason "refusal") :
     * l'API relance la même requête sur un modèle de repli dans le même appel.
     * Si l'API rejette ce paramètre, ClaudeClient réessaie automatiquement sans.
     */
    const val FALLBACK_BETA = "server-side-fallback-2026-07-01"

    /** Effort de réflexion : "low" = réponses rapides, adaptées à la voix. */
    const val EFFORT = "low"

    /** Plafond de jetons de sortie (inclut la réflexion interne du modèle). */
    const val MAX_TOKENS = 8000

    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 60_000

    const val SYSTEM_PROMPT =
        "Tu es Jarvis, un assistant vocal francophone concis. Réponds en deux phrases maximum, " +
            "sauf si l'utilisateur demande plus de détails. Tu n'as pas accès à la caméra ni à l'écran du jeu."

    /** Nombre d'échanges (question + réponse) gardés en mémoire pour les relances. */
    const val HISTORY_TURNS = 4

    /** Au-delà de cette durée sans question, la conversation repart de zéro. */
    const val HISTORY_TTL_MS = 5 * 60_000L

    // ---------- Reconnaissance vocale (Vosk) ----------
    const val SAMPLE_RATE = 16_000

    /** Dossier du modèle dans les assets (rempli par GitHub Actions). */
    const val MODEL_ASSET_DIR = "model-fr"

    /**
     * Mot-clé, utilisé dans la grammaire Vosk ["jarvis", "[unk]"].
     * (Vérifié : "jarvis" fait partie du vocabulaire de vosk-model-small-fr-0.22.)
     */
    const val WAKE_WORD = "jarvis"

    /** Délai max pour commencer à parler après "Jarvis". */
    const val QUESTION_START_TIMEOUT_MS = 7_000L

    /** Durée max d'une question. */
    const val QUESTION_MAX_DURATION_MS = 15_000L

    /** Délai avant nouvel essai quand le micro est indisponible. */
    const val MIC_RETRY_DELAY_MS = 10_000L

    /** Petit bip après "Jarvis" pour indiquer que l'assistant écoute. */
    const val PLAY_LISTENING_BEEP = true

    // ---------- Spotify ----------
    const val SPOTIFY_PACKAGE = "com.spotify.music"

    /** Délai entre l'ouverture de Spotify et l'envoi de la touche "lecture". */
    const val SPOTIFY_PLAY_DELAY_MS = 2_500L

    // ---------- Notifications ----------
    const val CHANNEL_SERVICE = "jarvis_service"
    const val CHANNEL_ALERTS = "jarvis_alerts"
    const val CHANNEL_ACTIONS = "jarvis_actions"
    const val NOTIF_ID_SERVICE = 1
    const val NOTIF_ID_ALERT = 2
    const val NOTIF_ID_SPOTIFY = 3

    // ---------- Actions du service ----------
    const val ACTION_START = "com.jarvis.quest.START"
    const val ACTION_STOP = "com.jarvis.quest.STOP"
    const val ACTION_RESTART_MIC = "com.jarvis.quest.RESTART_MIC"

    /** Extra pour forcer l'affichage de l'écran de configuration. */
    const val EXTRA_SHOW_SETUP = "show_setup"

    /** Extras pour (re)démarrer l'écoute depuis une notification puis se refermer. */
    const val EXTRA_QUICK_START = "quick_start"
    const val EXTRA_RESTART_MIC = "restart_mic"

    // ---------- Réglages persistants ----------
    private const val PREFS = "jarvis_prefs"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_SETUP_DONE = "setup_done"
    private const val KEY_SERVICE_ENABLED = "service_enabled"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Clé saisie dans l'écran de configuration, sinon clé injectée au build. */
    fun apiKey(context: Context): String {
        val saved = prefs(context).getString(KEY_API_KEY, "").orEmpty().trim()
        return saved.ifEmpty { BuildConfig.ANTHROPIC_API_KEY.trim() }
    }

    fun hasBuildKey(): Boolean = BuildConfig.ANTHROPIC_API_KEY.isNotBlank()

    fun hasSavedKey(context: Context): Boolean =
        prefs(context).getString(KEY_API_KEY, "").orEmpty().isNotBlank()

    fun saveApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_API_KEY, key.trim()).apply()
    }

    fun isSetupDone(context: Context): Boolean = prefs(context).getBoolean(KEY_SETUP_DONE, false)

    fun setSetupDone(context: Context, done: Boolean) {
        prefs(context).edit().putBoolean(KEY_SETUP_DONE, done).apply()
    }

    fun isServiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SERVICE_ENABLED, false)

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }
}
