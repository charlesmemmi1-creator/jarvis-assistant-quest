package com.jarvis.quest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log

/**
 * Notifications : la notification persistante du service et les alertes discrètes.
 */
object Notifier {

    private const val TAG = "JarvisNotifier"

    fun ensureChannels(context: Context) {
        val manager = manager(context)
        val service = NotificationChannel(
            Config.CHANNEL_SERVICE,
            "Jarvis à l'écoute",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Indique que l'assistant écoute le mot-clé « Jarvis »."
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        val alerts = NotificationChannel(
            Config.CHANNEL_ALERTS,
            "Alertes discrètes",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Micro temporairement indisponible."
            setSound(null, null)
            enableVibration(false)
        }
        val actions = NotificationChannel(
            Config.CHANNEL_ACTIONS,
            "Actions Jarvis",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Autorisation manquante, réactivation de l'écoute, ouverture de Spotify."
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannels(listOf(service, alerts, actions))
    }

    /** Notification persistante affichée tant que le service tourne. */
    fun buildServiceNotification(context: Context, status: String): Notification {
        ensureChannels(context)
        val stopIntent = PendingIntent.getService(
            context, 10,
            Intent(context, AssistantService::class.java).setAction(Config.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(context, Config.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(settingsIntent(context))
            .addAction(Notification.Action.Builder(null as Icon?, "Arrêter", stopIntent).build())
            .addAction(Notification.Action.Builder(null as Icon?, "Réglages", settingsIntent(context)).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    fun updateServiceNotification(context: Context, status: String) {
        safeNotify(context, Config.NOTIF_ID_SERVICE, buildServiceNotification(context, status))
    }

    /** Micro coupé par le système : alerte discrète + bouton de relance. */
    fun showMicUnavailable(context: Context, reason: String) {
        val restart = quickStartIntent(context, requestCode = 11, restartMic = true)
        val notification = Notification.Builder(context, Config.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Micro indisponible")
            .setContentText("$reason Nouvel essai automatique dans 10 s.")
            .setOnlyAlertOnce(true)
            .setContentIntent(restart)
            .addAction(Notification.Action.Builder(null as Icon?, "Réessayer maintenant", restart).build())
            .build()
        safeNotify(context, Config.NOTIF_ID_ALERT, notification)
    }

    /** Autorisation micro manquante : on attend que l'utilisateur la donne. */
    fun showPermissionMissing(context: Context) {
        ensureChannels(context)
        val notification = Notification.Builder(context, Config.CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis a besoin du micro")
            .setContentText("Touchez pour autoriser le micro. Jarvis attend.")
            .setContentIntent(settingsIntent(context))
            .setAutoCancel(true)
            .build()
        safeNotify(context, Config.NOTIF_ID_ALERT, notification)
    }

    /**
     * Le système a refusé de démarrer l'écoute en arrière-plan (cas typique au
     * démarrage du casque sous Android 14). Toucher la notification la démarre :
     * une action de l'utilisateur est toujours autorisée.
     */
    fun showTapToStart(context: Context) {
        ensureChannels(context)
        val start = quickStartIntent(context, requestCode = 12, restartMic = false)
        val notification = Notification.Builder(context, Config.CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis est en veille")
            .setContentText("Touchez pour réactiver l'écoute de « Jarvis ».")
            .setContentIntent(start)
            .setAutoCancel(true)
            .build()
        safeNotify(context, Config.NOTIF_ID_ALERT, notification)
    }

    fun showInfo(context: Context, title: String, text: String) {
        ensureChannels(context)
        val notification = Notification.Builder(context, Config.CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(settingsIntent(context))
            .setAutoCancel(true)
            .build()
        safeNotify(context, Config.NOTIF_ID_ALERT, notification)
    }

    fun clearAlert(context: Context) {
        manager(context).cancel(Config.NOTIF_ID_ALERT)
    }

    /**
     * Ouvre brièvement l'application (qui se referme aussitôt) pour (re)démarrer
     * l'écoute : passer par une activité visible est la seule façon fiable
     * d'obtenir l'accès au micro sous Android 11+ / 14.
     */
    private fun quickStartIntent(context: Context, requestCode: Int, restartMic: Boolean): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java)
                .putExtra(Config.EXTRA_QUICK_START, true)
                .putExtra(Config.EXTRA_RESTART_MIC, restartMic)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun settingsIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 20,
            Intent(context, MainActivity::class.java)
                .putExtra(Config.EXTRA_SHOW_SETUP, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun safeNotify(context: Context, id: Int, notification: Notification) {
        try {
            manager(context).notify(id, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications non autorisées", e)
        }
    }

    private fun manager(context: Context): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
}
