package com.jarvis.quest

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Écran minimal de configuration, affiché uniquement au premier lancement
 * (ou via « Réglages » dans la notification). Ensuite, ouvrir l'application
 * démarre simplement l'écoute et referme l'écran.
 */
class MainActivity : Activity() {

    private lateinit var permissionStatus: TextView
    private lateinit var permissionButton: Button
    private lateinit var keyStatus: TextView
    private lateinit var apiKeyInput: EditText
    private lateinit var overlayStatus: TextView
    private lateinit var overlayButton: Button
    private lateinit var startButton: Button
    private lateinit var ttsStatus: TextView

    private var ttsProbe: TextToSpeech? = null
    private var permissionAsked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (handleQuickLaunch(intent)) return
        showSetupScreen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQuickLaunch(intent)
    }

    /**
     * Configuration déjà faite : on (re)démarre le service et on referme l'écran.
     * Renvoie true si l'activité se ferme.
     */
    private fun handleQuickLaunch(intent: Intent): Boolean {
        val forceSetup = intent.getBooleanExtra(Config.EXTRA_SHOW_SETUP, false)
        if (forceSetup || !Config.isSetupDone(this) || !hasMicPermission()) return false
        val restartMic = intent.getBooleanExtra(Config.EXTRA_RESTART_MIC, false)
        startAssistant(restartMic)
        Toast.makeText(this, "Jarvis écoute en arrière-plan", Toast.LENGTH_SHORT).show()
        finish()
        return true
    }

    private fun showSetupScreen() {
        setContentView(R.layout.activity_main)
        permissionStatus = findViewById(R.id.permissionStatus)
        permissionButton = findViewById(R.id.permissionButton)
        keyStatus = findViewById(R.id.keyStatus)
        apiKeyInput = findViewById(R.id.apiKeyInput)
        overlayStatus = findViewById(R.id.overlayStatus)
        overlayButton = findViewById(R.id.overlayButton)
        startButton = findViewById(R.id.startButton)
        ttsStatus = findViewById(R.id.ttsStatus)

        permissionButton.setOnClickListener { requestNeededPermissions() }
        overlayButton.setOnClickListener { openOverlaySettings() }
        startButton.setOnClickListener { saveAndStart() }

        probeTextToSpeech()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::permissionStatus.isInitialized) refresh()
    }

    override fun onDestroy() {
        ttsProbe?.shutdown()
        ttsProbe = null
        super.onDestroy()
    }

    private fun refresh() {
        val mic = hasMicPermission()
        val notif = hasNotificationPermission()
        permissionStatus.text = buildString {
            append(if (mic) "✓ Micro autorisé" else "✗ Micro non autorisé")
            append("\n")
            append(if (notif) "✓ Notifications autorisées" else "✗ Notifications non autorisées")
        }
        permissionButton.isEnabled = !(mic && notif)

        keyStatus.text = when {
            Config.hasSavedKey(this) -> "✓ Clé enregistrée sur le casque. Saisissez-en une autre pour la remplacer."
            Config.hasBuildKey() -> "✓ Clé intégrée lors de la compilation GitHub. Rien à saisir."
            else -> "✗ Aucune clé : collez votre clé API Anthropic ci-dessous."
        }

        if (Settings.canDrawOverlays(this)) {
            overlayStatus.text = "✓ Jarvis peut ouvrir Spotify même pendant un jeu."
            overlayButton.isEnabled = false
        } else {
            overlayStatus.text = "Sans cette autorisation, « joue [titre] » affiche une notification " +
                "à toucher au lieu d'ouvrir Spotify directement. Aucune fenêtre n'est jamais affichée par-dessus vos jeux."
            overlayButton.isEnabled = true
        }
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (!hasMicPermission()) needed += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isEmpty()) return

        // Refus définitif précédent : seul l'écran des paramètres peut encore l'accorder.
        val blocked = permissionAsked && needed.none { shouldShowRequestPermissionRationale(it) }
        if (blocked) {
            openAppSettings()
            return
        }
        permissionAsked = true
        requestPermissions(needed.toTypedArray(), REQUEST_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) refresh()
    }

    private fun saveAndStart() {
        val typedKey = apiKeyInput.text.toString().trim()
        if (typedKey.isNotEmpty()) {
            if (!typedKey.startsWith("sk-ant-")) {
                Toast.makeText(this, "Cette clé ne ressemble pas à une clé Anthropic (sk-ant-…).", Toast.LENGTH_LONG).show()
                return
            }
            Config.saveApiKey(this, typedKey)
            apiKeyInput.setText("")
        }
        if (Config.apiKey(this).isBlank()) {
            Toast.makeText(this, "Saisissez d'abord votre clé API Claude.", Toast.LENGTH_LONG).show()
            refresh()
            return
        }
        if (!hasMicPermission()) {
            Toast.makeText(this, "Autorisez d'abord le micro.", Toast.LENGTH_LONG).show()
            requestNeededPermissions()
            return
        }
        Config.setSetupDone(this, true)
        startAssistant(restartMic = false)
        Toast.makeText(this, "Jarvis est prêt. Dites « Jarvis » !", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun startAssistant(restartMic: Boolean) {
        Config.setServiceEnabled(this, true)
        val action = if (restartMic) Config.ACTION_RESTART_MIC else Config.ACTION_START
        val serviceIntent = Intent(this, AssistantService::class.java).setAction(action)
        try {
            startForegroundService(serviceIntent)
        } catch (e: Exception) {
            Toast.makeText(this, "Impossible de démarrer Jarvis : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openOverlaySettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "Ce réglage n'est pas disponible sur ce casque. Jarvis utilisera une notification à toucher.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        try {
            startActivity(intent)
            Toast.makeText(this, "Activez le micro dans Autorisations, puis revenez ici.", Toast.LENGTH_LONG).show()
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Ouvrez Paramètres > Applications > Jarvis > Autorisations.", Toast.LENGTH_LONG).show()
        }
    }

    /** Vérifie qu'un moteur de synthèse vocale français existe sur le casque. */
    private fun probeTextToSpeech() {
        ttsStatus.text = "Synthèse vocale : vérification…"
        ttsProbe = TextToSpeech(this) { status ->
            val probe = ttsProbe
            val message = if (status != TextToSpeech.SUCCESS || probe == null) {
                "✗ Aucun moteur de synthèse vocale. Installez RHVoice ou eSpeak NG (voir le README)."
            } else {
                when (probe.isLanguageAvailable(Locale.FRANCE)) {
                    TextToSpeech.LANG_MISSING_DATA, TextToSpeech.LANG_NOT_SUPPORTED ->
                        "⚠ Moteur trouvé, mais sans voix française (voir le README)."
                    else -> "✓ Synthèse vocale française disponible."
                }
            }
            runOnUiThread { ttsStatus.text = message }
        }
    }

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val REQUEST_PERMISSIONS = 42
    }
}
