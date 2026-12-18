plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// La clé API est lue au moment du build depuis la variable d'environnement
// ANTHROPIC_API_KEY (alimentée par le secret GitHub du même nom).
// Elle n'est jamais écrite dans le dépôt.
val anthropicApiKey: String = (System.getenv("ANTHROPIC_API_KEY") ?: "").trim()

// Numéro de version croissant à chaque build GitHub Actions, pour que
// chaque nouvel APK s'installe par-dessus le précédent.
val buildNumber: Int = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1

fun String.escapeForBuildConfig(): String =
    this.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.jarvis.quest"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jarvis.quest"
        minSdk = 29
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"

        buildConfigField("String", "ANTHROPIC_API_KEY", "\"${anthropicApiKey.escapeForBuildConfig()}\"")

        // Le Meta Quest 3S est un appareil ARM 64 bits : on n'embarque que cette
        // architecture pour réduire la taille de l'APK.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Keystore de debug fixe, commité volontairement (mot de passe public "android").
    // Sans lui, chaque build GitHub aurait une signature différente et il faudrait
    // désinstaller l'application avant chaque mise à jour.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    // Reconnaissance vocale hors ligne
    implementation("com.alphacephei:vosk-android:0.3.47")
    // Dépendance native requise par Vosk (format AAR pour Android)
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
