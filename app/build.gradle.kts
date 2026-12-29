import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Facultatif, jamais versionné : la signature de qui compile.
val keystore = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

// « -Pprive=/chemin/cles.json » fabrique une version à soi, avec ses clés dedans, qui s'installe à côté de la publique.
// Le fichier vit hors du dépôt. Sans cette option, l'APK ne contient aucune clé, et la compilation automatique le vérifie.
val prive = providers.gradleProperty("prive").orNull

android {
    namespace = "io.github.joynix28.idfmium"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.joynix28.idfmium" + if (prive != null) ".prive" else ""
        minSdk = 28
        targetSdk = 36
        versionCode = 210
        versionName = "1.1.0"
        manifestPlaceholders["label"] = if (prive != null) "Idfmium privé" else "Idfmium"
        ndk { abiFilters += (providers.gradleProperty("abi").orNull?.split(',') ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")) }
    }

    signingConfigs {
        if (keystore.containsKey("storeFile")) create("own") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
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
    androidResources { noCompress += "tsv" }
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

abstract class Cles : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val source: RegularFileProperty
    @get:OutputDirectory abstract val sortie: DirectoryProperty
    @TaskAction fun copier() { source.get().asFile.copyTo(sortie.get().file("cles.json").asFile, overwrite = true) }
}
if (prive != null) {
    val cles = tasks.register<Cles>("cles") { source.set(File(prive)) }
    androidComponents.onVariants { v -> v.sources.assets?.addGeneratedSourceDirectory(cles, Cles::sortie) }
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
