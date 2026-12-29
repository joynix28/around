plugins {
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    id("org.jetbrains.compose") version "1.13.0"
}

val app = "../../app/src/main/kotlin/io/github/joynix28/idfmium"
sourceSets.main {
    kotlin.srcDirs("src", "$app/core", "$app/net", "$app/data", "$app/ui/kit", "$app/ui/view")
    kotlin.exclude("**/android/**")
    resources.srcDirs("../../app/src/main/assets", "../../app/src/main/res/font")
}

sourceSets.test { kotlin.srcDir("../../app/src/test/kotlin") }

dependencies {
    testImplementation(libs.junit)
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.animation)
    implementation(compose.material3)
    implementation(libs.kotlinx.serialization.json)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.get()}")
}
tasks.test { workingDir = file("../../app"); testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
kotlin {
    jvmToolchain(21)
    compilerOptions { freeCompilerArgs.addAll("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi", "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi", "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi", "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi", "-opt-in=kotlinx.coroutines.FlowPreview") }
}
for (t in listOf("apercu" to "ApercuKt", "essais" to "EssaisKt")) tasks.register<JavaExec>(t.first) { mainClass = t.second; classpath = sourceSets.main.get().runtimeClasspath; jvmArgs("-Djava.awt.headless=true", "-Xmx2g", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8"); args((findProperty("args") as String?).orEmpty().split(' ').filter { it.isNotEmpty() }); outputs.upToDateWhen { false } }
