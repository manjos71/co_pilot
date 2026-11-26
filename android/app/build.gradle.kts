import java.util.Properties

plugins {
    id("com.android.application")
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("key.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "ai.gcodeflow"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }

    defaultConfig {
        // Application ID do Co-Pilot (diferente de send_adress para poderem coexistir no tablet)
        applicationId = "ai.gcodeflow.copilot"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    testOptions {
        // android.util.Log etc. retornam valores padrão nos testes de JVM
        unitTests.isReturnDefaultValues = true
    }

    signingConfigs {
        create("upload") {
            if (keystoreProps.containsKey("storeFile")) {
                keyAlias = keystoreProps["keyAlias"] as String
                keyPassword = keystoreProps["keyPassword"] as String
                storeFile = file(keystoreProps["storeFile"] as String)
                storePassword = keystoreProps["storePassword"] as String
            }
        }
    }

    buildTypes {
        release {
            // TODO: Add your own signing config for the release build.
            // Signing with the debug keys for now, so `flutter run --release` works.
            // Play Store: assinado com a chave de envio (android/key.properties); sem o arquivo, cai na debug
            signingConfig = if (keystoreProps.containsKey("storeFile")) signingConfigs.getByName("upload") else signingConfigs.getByName("debug")
            // ATENÇÃO: não marcar release como debuggable — o plugin do Flutter passa a gerar o Dart em modo debug
            // e o APK sai sem o libapp.so (app abortava: "Precompiled runtime requires a precompiled snapshot").
            // Instalação nos aparelhos: `flutter build apk --profile` (Dart AOT, abre rápido, e continua debuggable
            // para o adb ler o diário).
        }
    }
}

flutter {
    source = "../.."
}

dependencies {
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    // Login com a conta Google e backup na pasta oculta do Drive (appDataFolder)
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
