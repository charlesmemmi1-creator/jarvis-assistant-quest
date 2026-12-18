package com.jarvis.quest

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Copie le modèle Vosk des assets de l'APK vers le stockage interne (Vosk a besoin
 * de vrais fichiers), une seule fois par version de l'application.
 */
object ModelInstaller {

    private const val TAG = "JarvisModel"
    private const val TARGET_DIR = "vosk-model-fr"
    private const val MARKER = ".installed"

    /** Renvoie le dossier du modèle prêt à l'emploi, ou null si le modèle est absent de l'APK. */
    fun install(context: Context): File? {
        val target = File(context.filesDir, TARGET_DIR)
        val marker = File(target, MARKER)
        val version = BuildConfig.VERSION_CODE.toString()
        if (marker.exists() && marker.readText() == version) return target

        val assets = context.assets
        val content = assets.list(Config.MODEL_ASSET_DIR)
        if (content.isNullOrEmpty()) {
            Log.e(TAG, "Modèle absent des assets (${Config.MODEL_ASSET_DIR})")
            return null
        }

        Log.i(TAG, "Installation du modèle vocal…")
        target.deleteRecursively()
        copyRecursively(assets, Config.MODEL_ASSET_DIR, target)
        marker.writeText(version)
        Log.i(TAG, "Modèle installé dans $target")
        return target
    }

    private fun copyRecursively(assets: AssetManager, assetPath: String, dest: File) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output, 64 * 1024) }
            }
        } else {
            dest.mkdirs()
            for (child in children) {
                copyRecursively(assets, "$assetPath/$child", File(dest, child))
            }
        }
    }
}
