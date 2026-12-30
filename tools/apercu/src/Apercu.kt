// SPDX-License-Identifier: MIT
@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.*
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*
import java.io.File

fun font(n: String, w: FontWeight) = Font(n, object {}.javaClass.getResourceAsStream("/$n.ttf")!!.readBytes(), w)
val fonts = Fonts(FontFamily(font("archivo_regular", FontWeight.Normal), font("archivo_medium", FontWeight.Medium), font("archivo_bold", FontWeight.Bold), font("archivo_black", FontWeight.ExtraBold)), FontFamily(font("archivo_narrow", FontWeight.Bold)))

/** Dessine un écran dans un fichier. Tailles en dp ; 412 × 915 est un téléphone courant. */
fun picture(name: String, w: Int = 412, h: Int = 915, scale: Float = 2f, skin: Skin = Day, big: Float = 1f, wait: Long = 900, content: @Composable () -> Unit) {
    val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) { Theme(skin, fonts, big) { Box(Modifier.fillMaxSize().background(Ui.c.bg)) { content() } } }
    // Les attentes de l'application passent en temps réel : on leur en laisse.
    var t = 0L; while (t < wait) { scene.render(t * 1_000_000); t += 100; Thread.sleep(14) }
    val img = scene.render(wait * 1_000_000); File(out, "$name.png").apply { parentFile.mkdirs() }.writeBytes(img.encodeToData()!!.bytes); scene.close(); println("$name.png")
}
val out = File(System.getenv("SORTIE") ?: "build/apercu")

fun main(a: Array<String>) {
    Lang.forced = System.getenv("LANGUE") ?: "fr"; Lang.read = { c -> res("langues/$c.tsv") }; io.github.joynix28.idfmium.net.Http.carrier = curl; Book.load(res("donnees/lignes.tsv"))
    for ((n, f) in pages + witnesses) if (a.isEmpty() || a.any { it in n }) f(n)
    kotlin.system.exitProcess(0)
}
