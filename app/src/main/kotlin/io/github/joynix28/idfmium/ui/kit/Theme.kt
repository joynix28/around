// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import io.github.joynix28.idfmium.core.Tint

/**
 * Les couleurs de l'application. Du blanc, de l'encre et un seul bleu, celui des plaques émaillées des
 * stations : les couleurs vives sont réservées aux lignes, qui doivent se voir en premier.
 */
@Immutable
data class Skin(
    val dark: Boolean, val bg: Color, val card: Color, val sunk: Color, val ink: Color, val ink2: Color, val ink3: Color, val rule: Color,
    val accent: Color, val onAccent: Color, val soft: Color, val onSoft: Color, val live: Color, val late: Color, val bad: Color, val badSoft: Color, val lateSoft: Color, val liveSoft: Color, val walk: Color,
)

/** La couleur d'une ligne, toujours visible sur les cartes de ce thème. */
fun Skin.line(c: Int): Int = Tint.on(c, card.toArgb())

val Day = Skin(
    false, bg = Color(0xFFF1F4F8), card = Color(0xFFFFFFFF), sunk = Color(0xFFE8EDF3), ink = Color(0xFF0C1A2B), ink2 = Color(0xFF46566B), ink3 = Color(0xFF5B6A7F), rule = Color(0xFFE2E7EE),
    accent = Color(0xFF12429B), onAccent = Color.White, soft = Color(0xFFDFE9FB), onSoft = Color(0xFF0F3782), live = Color(0xFF0A7842), late = Color(0xFFAB4D00), bad = Color(0xFFC61F2D), badSoft = Color(0xFFFCE7E8), lateSoft = Color(0xFFFDEEDC), liveSoft = Color(0xFFDDF3E7), walk = Color(0xFF7E8DA1),
)
val Night = Skin(
    true, bg = Color(0xFF0B1017), card = Color(0xFF151C26), sunk = Color(0xFF202A37), ink = Color(0xFFF0F4FA), ink2 = Color(0xFFAFBCCD), ink3 = Color(0xFF8695A9), rule = Color(0xFF263140),
    accent = Color(0xFF8DB4FF), onAccent = Color(0xFF06193B), soft = Color(0xFF1B2F55), onSoft = Color(0xFFCFE0FF), live = Color(0xFF45D98C), late = Color(0xFFFFB45C), bad = Color(0xFFFF7A80), badSoft = Color(0xFF3B1A1E), lateSoft = Color(0xFF38270F), liveSoft = Color(0xFF103323), walk = Color(0xFF8A99AE),
)

/** Contraste renforcé : plus aucun gris moyen. */
fun Skin.strong() = if (dark) copy(bg = Color.Black, card = Color(0xFF0D131B), ink = Color.White, ink2 = Color(0xFFE3EAF3), ink3 = Color(0xFFCBD5E2), rule = Color(0xFF5B6B80), walk = Color(0xFFD0D9E5)) else copy(ink = Color.Black, ink2 = Color(0xFF1E2A39), ink3 = Color(0xFF35445A), rule = Color(0xFF8A98AB), live = Color(0xFF00612F), late = Color(0xFF863B00), bad = Color(0xFFA30014), walk = Color(0xFF35445A))
fun Skin.black() = if (dark) copy(bg = Color.Black, card = Color(0xFF10161E)) else this

@Immutable
class Fonts(val text: FontFamily, val narrow: FontFamily)

/** Tailles et graisses. Les chiffres ont tous la même largeur : une minute qui change ne fait rien bouger. */
@Immutable
class Type(f: Fonts, val big: Float = 1f) {
    private val line = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    /** Les grands titres grandissent moins vite que le texte : sinon plus rien ne tient. */
    private fun s(size: Int, height: Int, w: FontWeight, family: FontFamily, track: Double = 0.0, k: Float = if (size >= 20) 1 + (big - 1) * 0.45f else big) = TextStyle(fontFamily = family, fontWeight = w, fontSize = (size * k).sp, lineHeight = (height * k).sp, letterSpacing = track.sp, fontFeatureSettings = "tnum", lineHeightStyle = line)
    val hero = s(31, 36, FontWeight.ExtraBold, f.text, -0.4)
    val title = s(23, 28, FontWeight.ExtraBold, f.text, -0.2)
    val head = s(18, 23, FontWeight.Bold, f.text)
    val item = s(16, 21, FontWeight.Bold, f.text)
    val body = s(15, 21, FontWeight.Normal, f.text)
    val strong = s(15, 21, FontWeight.Medium, f.text)
    val label = s(13, 17, FontWeight.Medium, f.text)
    val small = s(12, 16, FontWeight.Normal, f.text)
    val clock = s(27, 31, FontWeight.ExtraBold, f.text, -0.4)
    val giant = s(46, 50, FontWeight.ExtraBold, f.text, -1.2)
    val badge = s(15, 18, FontWeight.Bold, f.narrow)
}

@Immutable data class Feel(val calm: Boolean = false, val simple: Boolean = false, val glass: Boolean = true)

val LocalSkin = staticCompositionLocalOf { Day }
val LocalType = staticCompositionLocalOf<Type> { error("pas de police") }
val LocalFeel = staticCompositionLocalOf { Feel() }
/** On est déjà sur une surface claire, carte ou feuille : ce qui s'y pose doit s'en détacher. */
val LocalPaper = androidx.compose.runtime.compositionLocalOf { false }
/** L'écran est large : tablette, pliant ouvert, téléphone couché. Les panneaux se rangent alors sur le côté. */
val LocalWide = androidx.compose.runtime.compositionLocalOf { false }
/** La largeur d'un panneau rangé sur le côté. */
val SIDE = 420

object Ui {
    val c @Composable get() = LocalSkin.current
    val t @Composable get() = LocalType.current
    val feel @Composable get() = LocalFeel.current
    val wide @Composable get() = LocalWide.current
    /** Une ligne ; trois en grand texte, où une destination coupée ne dit plus où l'on va. */
    val line @Composable get() = if (LocalType.current.big * androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 3 else 1
}

@Composable
fun Theme(skin: Skin, fonts: Fonts, big: Float = 1f, feel: Feel = Feel(), content: @Composable () -> Unit) {
    val type = remember(fonts, big) { Type(fonts, big) }
    val scheme = remember(skin) {
        val b = if (skin.dark) darkColorScheme() else lightColorScheme()
        b.copy(primary = skin.accent, onPrimary = skin.onAccent, primaryContainer = skin.soft, onPrimaryContainer = skin.onSoft, secondary = skin.accent, secondaryContainer = skin.soft, onSecondaryContainer = skin.onSoft, tertiary = skin.accent, tertiaryContainer = skin.soft, onTertiaryContainer = skin.onSoft, background = skin.bg, onBackground = skin.ink, surface = skin.card, onSurface = skin.ink, surfaceVariant = skin.sunk, onSurfaceVariant = skin.ink2, surfaceContainer = skin.card, surfaceContainerHigh = skin.card, surfaceContainerHighest = skin.sunk, surfaceContainerLow = skin.card, surfaceContainerLowest = skin.card, outline = skin.ink3, outlineVariant = skin.rule, error = skin.bad)
    }
    val typography = remember(type) { Typography(bodyLarge = type.body, bodyMedium = type.body, bodySmall = type.small, titleLarge = type.title, titleMedium = type.item, titleSmall = type.strong, labelLarge = type.strong, labelMedium = type.label, labelSmall = type.small, headlineSmall = type.title, headlineMedium = type.title, headlineLarge = type.hero, displayLarge = type.giant, displayMedium = type.giant, displaySmall = type.hero) }
    MaterialTheme(scheme, typography = typography) { CompositionLocalProvider(LocalSkin provides skin, LocalType provides type, LocalFeel provides feel, content = content) }
}
