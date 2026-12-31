import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Facultatif, jamais versionné : la signature de qui compile.
val keystore = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "io.github.joynix28.around"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.joynix28.around"
        minSdk = 26
        targetSdk = 36
        versionCode = 282
        versionName = "1.8.2"
        // Pour essayer la mise à jour depuis l'application : la même, qui se croit ancienne.
        if (providers.gradleProperty("ancienne").isPresent) { versionCode = 1; versionName = "1.0.0" }
        ndk { abiFilters += (providers.gradleProperty("abi").orNull?.split(',') ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")) }
    }

    signingConfigs {
        if (keystore.containsKey("storeFile")) create("own") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
            // Android 8 et plus lit la deuxième signature ; certains installateurs de fabricants cherchent encore la première.
            enableV1Signing = true; enableV2Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
    // La carte pèse lourd : comprimée, l'application se télécharge deux fois plus vite.
    packaging { jniLibs.useLegacyPackaging = true; resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-opt-in=androidx.compose.foundation.ExperimentalFoundationApi", "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi", "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi", "-opt-in=kotlinx.coroutines.FlowPreview")
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.maplibre)
    testImplementation(libs.junit)
}

// Les essais lisent les vraies tables : quand l'une change, ils se refont, au lieu de rendre leur dernier résultat.
tasks.withType<Test>().configureEach { inputs.dir("src/main/assets").withPropertyName("tables"); inputs.dir("../donnees/carnets").withPropertyName("carnets"); inputs.dir("src/test/reponses").withPropertyName("reponses") }

// FUTUR=+45d : les mêmes essais, comme s'ils passaient dans quarante-cinq jours. Une date écrite en dur se trahit avant d'arriver.
System.getenv("FUTUR")?.let { jour -> tasks.withType<Test>().configureEach { outputs.upToDateWhen { false }; environment("LD_PRELOAD", System.getenv("FAKETIME_LIB") ?: "/usr/lib/x86_64-linux-gnu/faketime/libfaketimeMT.so.1"); environment("FAKETIME", jour); environment("FAKETIME_DONT_FAKE_MONOTONIC", "1"); environment("DONT_FAKE_MONOTONIC", "1") } }
