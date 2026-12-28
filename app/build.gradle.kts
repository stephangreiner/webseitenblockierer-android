import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Fester Signaturschlüssel (siehe signatur/ANLEITUNG.md). Der Build auf GitHub
// legt ihn aus den Repository-Secrets ab und nennt Pfad und Passwort über diese
// Umgebungsvariablen. Fehlen sie, gilt der übliche Debug-Schlüssel.
val signingFile = System.getenv("SIGNING_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let { File(it) }
val signingPassword: String? = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.webseitenblockierer.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.webseitenblockierer.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 17
        versionName = "2.4.0"
        // Face detection brings native code: only for phones, not for emulators.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (signingFile != null && signingPassword != null) {
            create("fest") {
                storeFile = signingFile
                storeType = "PKCS12"
                storePassword = signingPassword
                keyPassword = signingPassword
                // Windows vergibt den Namen des Eintrags selbst, daher auslesen.
                keyAlias = KeyStore.getInstance("PKCS12").run {
                    signingFile.inputStream().use { load(it, signingPassword.toCharArray()) }
                    aliases().toList().first { isKeyEntry(it) }
                }
            }
        }
    }

    buildTypes {
        debug {
            // Veröffentlicht wird die Debug-APK, deshalb bekommt sie den festen Schlüssel.
            signingConfigs.findByName("fest")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = true
    }
    // Compressed native code keeps the download small.
    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    // Training photos with the front camera.
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    // Face size in the front camera (stretched arms); the model is part of the app.
    implementation("com.google.mlkit:face-detection:16.1.7")
}
