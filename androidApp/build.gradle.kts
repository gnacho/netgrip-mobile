import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties

plugins {
    // AGP 9 incluye Kotlin integrado: no se aplica org.jetbrains.kotlin.android
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val releaseSigningPropertiesFile = System.getenv("NETGRIP_SIGNING_PROPERTIES")
    ?.takeIf { it.isNotBlank() }
    ?.let { File(it) }
    ?: rootProject.file("keystore.properties")
val releaseSigningProperties = Properties()
if (releaseSigningPropertiesFile.exists()) {
    releaseSigningPropertiesFile.inputStream().use { releaseSigningProperties.load(it) }
    // Un fichero a medias rompia la configuracion con un NPE que no decia
    // que clave faltaba. Mejor fallar aqui con el nombre.
    val missing = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        .filter { releaseSigningProperties.getProperty(it).isNullOrBlank() }
    if (missing.isNotEmpty()) {
        throw GradleException("${releaseSigningPropertiesFile.path}: faltan $missing")
    }
}

// Una ruta relativa en storeFile se resolvia contra el directorio del daemon
// de Gradle; se resuelve contra el propio fichero de propiedades.
fun releaseStoreFile(): File {
    val raw = File(releaseSigningProperties.getProperty("storeFile"))
    return if (raw.isAbsolute) raw else File(releaseSigningPropertiesFile.absoluteFile.parentFile, raw.path)
}

android {
    namespace = "dev.gnacho.netgrip"
    // Compose 1.13 exige compilar contra 37.1 (nivel menor de la API).
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "dev.gnacho.netgrip"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 17
        versionName = "0.9.0"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        create("release") {
            if (releaseSigningPropertiesFile.exists()) {
                storeFile = releaseStoreFile()
                storePassword = releaseSigningProperties.getProperty("storePassword")
                keyAlias = releaseSigningProperties.getProperty("keyAlias")
                keyPassword = releaseSigningProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 recorta el APK (11 MB sin el). kotlinx.serialization, Ktor y
            // Compose traen sus propias reglas de consumo; las del proyecto
            // estan en proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseSigningPropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

kotlin {
    target {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    dependencies {
        implementation(project(":shared"))
        implementation(libs.androidx.activity.compose)
        // BiometricPrompt: huella, cara o PIN del movil antes de cada cambio.
        implementation(libs.androidx.biometric)
    }
}
