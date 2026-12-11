import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Assinatura do APK de release:
// - Se existir `keystore.properties` na raiz do projeto (ou as variáveis de ambiente
//   BAIXADOR_KEYSTORE / _PASSWORD / _ALIAS / _KEY_PASSWORD), usa essa chave.
// - Caso contrário, assina com a chave de debug, o que basta para instalar no celular.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
    keystoreProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.dzps.baixador"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dzps.baixador"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        val storePath = signingValue("storeFile", "BAIXADOR_KEYSTORE")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = signingValue("storePassword", "BAIXADOR_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "BAIXADOR_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "BAIXADOR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // O yt-dlp/Python embutidos usam reflexão; minify desligado para não quebrar nada.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    // Um APK por arquitetura (bem menores) + um universal.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    packaging {
        // OBRIGATÓRIO: o Python, o ffmpeg e o QuickJS são executados a partir da pasta de
        // bibliotecas nativas, então elas precisam ser extraídas na instalação.
        jniLibs.useLegacyPackaging = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)

    // yt-dlp + Python + QuickJS (motor de download) e ffmpeg (juntar áudio/vídeo, converter MP3)
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
