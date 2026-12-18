package com.jarvis.quest

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/**
 * Relance Jarvis après un redémarrage du casque (ou une mise à jour de l'APK).
 *
 * Limite Android : depuis Android 11, un service lancé au démarrage n'a pas le
 * droit d'utiliser le micro, et Android 14 refuse même de le lancer. Dans ces
 * cas, Jarvis affiche une notification « Touchez pour réactiver » : un seul
 * geste suffit, sans repasser par l'écran de configuration.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Config.isSetupDone(context) || !Config.isServiceEnabled(context)) return

        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Notifier.showPermissionMissing(context)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11+ : le micro serait coupé (11-13) ou le service refusé (14).
            Log.i(TAG, "Android ${Build.VERSION.SDK_INT} : réactivation par notification")
            Notifier.showTapToStart(context)
            return
        }

        try {
            context.startForegroundService(
                Intent(context, AssistantService::class.java).setAction(Config.ACTION_START)
            )
            Log.i(TAG, "Service relancé après $action")
        } catch (e: Exception) {
            Log.w(TAG, "Relance automatique refusée par le système", e)
            Notifier.showTapToStart(context)
        }
    }

    companion object {
        private const val TAG = "JarvisBoot"
    }
}
