package com.jarvis.quest

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent

/**
 * Contrôle de Spotify sans OAuth : intents Android + touches multimédia système.
 *
 * - Les touches multimédia (lecture, pause, suivant, précédent) passent par
 *   AudioManager.dispatchMediaKeyEvent et fonctionnent depuis l'arrière-plan.
 * - L'ouverture de l'application Spotify est une ouverture d'activité : depuis
 *   l'arrière-plan, Android 10+ l'autorise seulement si l'autorisation
 *   « ouverture en arrière-plan » (SYSTEM_ALERT_WINDOW) est accordée. Sinon, une
 *   notification à toucher est proposée en secours.
 */
class SpotifyController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isSpotifyInstalled(): Boolean =
        context.packageManager.getLaunchIntentForPackage(Config.SPOTIFY_PACKAGE) != null

    /** "joue de la musique" : ouvre Spotify puis lance la lecture. Renvoie la phrase à dire. */
    fun playMusic(): String {
        if (!isSpotifyInstalled()) {
            // On tente quand même la touche lecture : un autre lecteur peut répondre.
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            openInBrowser("https://open.spotify.com/")
            return "Spotify n'est pas installé sur le casque. J'ouvre le lecteur web de Spotify."
        }
        val launch = context.packageManager.getLaunchIntentForPackage(Config.SPOTIFY_PACKAGE)!!
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityOrNotify(launch, "Ouvrir Spotify")
        mainHandler.postDelayed({ sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY) }, Config.SPOTIFY_PLAY_DELAY_MS)
        return "Je lance la musique."
    }

    fun pause(): String {
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
        return ""
    }

    fun next(): String {
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
        return ""
    }

    fun previous(): String {
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        return ""
    }

    /** "joue [titre]" : ouvre la recherche spotify:search:[titre]. */
    fun search(query: String): String {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return playMusic()
        if (!isSpotifyInstalled()) {
            openInBrowser("https://open.spotify.com/search/" + Uri.encode(cleaned))
            return "Spotify n'est pas installé. Je cherche $cleaned sur le lecteur web."
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(cleaned)))
            .setPackage(Config.SPOTIFY_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityOrNotify(intent, "Rechercher « $cleaned » dans Spotify")
        return "Je cherche $cleaned sur Spotify."
    }

    private fun sendMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        Log.i(TAG, "Touche multimédia envoyée : $keyCode")
    }

    private fun openInBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityOrNotify(intent, "Ouvrir Spotify dans le navigateur")
    }

    /**
     * Android bloque silencieusement les ouvertures d'activité depuis l'arrière-plan
     * (aucune exception). Si l'autorisation n'est pas accordée, on publie donc aussi
     * une notification : la toucher ouvre Spotify, ce qui est toujours autorisé.
     */
    private fun startActivityOrNotify(intent: Intent, label: String) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Aucune application pour $intent", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Ouverture refusée pour $intent", e)
        }
        if (!Settings.canDrawOverlays(context)) {
            postTapNotification(intent, label)
        }
    }

    private fun postTapNotification(intent: Intent, label: String) {
        val pending = PendingIntent.getActivity(
            context,
            Config.NOTIF_ID_SPOTIFY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, Config.CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Spotify")
            .setContentText("Touchez pour : $label")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000L)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify(Config.NOTIF_ID_SPOTIFY, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications non autorisées", e)
        }
    }

    companion object {
        private const val TAG = "JarvisSpotify"
    }
}
