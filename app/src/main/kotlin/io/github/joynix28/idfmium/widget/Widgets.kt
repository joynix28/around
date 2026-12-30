// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.joynix28.idfmium.BuildConfig
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.R
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.Jx
import io.github.joynix28.idfmium.net.attempt
import io.github.joynix28.idfmium.net.say
import io.github.joynix28.idfmium.notify.Planner
import io.github.joynix28.idfmium.notify.Wake
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.system.Store
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.screen.Sample
import io.github.joynix28.idfmium.ui.view.groups
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

/** Ce que montre un widget. Huit familles, onze habillages, et autant d'exemplaires que l'on veut, chacun avec son trajet ou son arrêt. */
enum class Family(val needs: Need, val cls: Class<out AppWidgetProvider>, val w: Int, val h: Int) {
    TRIP(Need.TRIP, TripWidget::class.java, 320, 190), COUNT(Need.LINE, CountWidget::class.java, 158, 158), STOP(Need.STOP, StopWidget::class.java, 320, 190), BOARD(Need.STOP, BoardWidget::class.java, 320, 190),
    LINE(Need.LINE, LineWidget::class.java, 320, 110), TRAFFIC(Need.LINES, TrafficWidget::class.java, 320, 130), SEARCH(Need.NOTHING, SearchWidget::class.java, 320, 76), PLACES(Need.NOTHING, PlacesWidget::class.java, 320, 110);
    enum class Need { NOTHING, TRIP, STOP, LINE, LINES }
    fun label() = when (this) { TRIP -> tr("Mon trajet", "My trip"); COUNT -> tr("Compte à rebours", "Countdown"); STOP -> tr("Prochains passages", "Next departures"); BOARD -> tr("Écran de gare", "Station screen"); LINE -> tr("Une ligne, une direction", "One line, one direction"); TRAFFIC -> tr("Trafic", "Traffic"); SEARCH -> tr("Recherche", "Search"); PLACES -> tr("Mes lieux", "My places") }
    fun about() = when (this) { TRIP -> tr("Le prochain départ, le trajet dessiné, et les suivants", "The next departure, the trip drawn, and the following ones"); COUNT -> tr("Le prochain passage, seconde par seconde", "The next vehicle, second by second"); STOP -> tr("Tout ce qui part d'un arrêt, ligne par ligne", "Everything leaving a stop, line by line"); BOARD -> tr("Le tableau des départs, avec les voies", "The departure board, with platforms"); LINE -> tr("Les trois prochains, avec le véhicule", "The next three, with the vehicle"); TRAFFIC -> tr("Vos lignes d'un coup d'œil", "Your lines at a glance"); SEARCH -> tr("Un nouveau trajet en un geste", "A new trip in one touch"); PLACES -> tr("Rentrer, aller au travail, retrouver ses lieux", "Go home, go to work, find your places") }
}

enum class Dress { AUTO, DAY, NIGHT, BLACK, ENAMEL, WALLPAPER, CLEAR, SMOKE, BOARD, LINE, STRONG;
    fun label() = when (this) { AUTO -> tr("Comme le téléphone", "Same as the phone"); DAY -> tr("Blanc", "White"); NIGHT -> tr("Nuit", "Night"); BLACK -> tr("Noir", "Black"); ENAMEL -> tr("Bleu émaillé", "Enamel blue"); WALLPAPER -> tr("Fond d'écran", "Wallpaper colours"); CLEAR -> tr("Verre clair", "Clear glass"); SMOKE -> tr("Verre fumé", "Smoked glass"); BOARD -> tr("Panneau de gare", "Station board"); LINE -> tr("Couleur de la ligne", "Line colour"); STRONG -> tr("Contraste fort", "High contrast") } }

/** Les couleurs d'un widget. @param back opaque ou non. */
class Coat(val back: Int, val ink: Int, val ink2: Int, val live: Int, val late: Int, val button: Int, val buttonInk: Int, val skin: Skin) { val bad get() = skin.bad.toArgb() }

@Serializable class Shown(val at: Long, val journeys: List<Journey> = emptyList(), val departures: List<Departure> = emptyList(), val states: Map<String, Alert> = emptyMap(), val error: String? = null, val stale: Boolean = false)

object Widgets {
    fun coat(c: Context, d: Dress, line: Line?): Coat {
        val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        fun of(s: Skin, back: Color = s.card, ink: Color = s.ink, ink2: Color = s.ink2, live: Color = s.live, late: Color = s.late, button: Color = s.sunk, bi: Color = s.ink, bad: Color = s.bad) = Coat(back.toArgb(), ink.toArgb(), ink2.toArgb(), live.toArgb(), late.toArgb(), button.toArgb(), bi.toArgb(), s.copy(card = back.copy(alpha = 1f), ink = ink, ink2 = ink2, ink3 = ink2, walk = ink2, bad = bad))
        return when (d) {
            Dress.AUTO -> of(if (night) Night else Day); Dress.DAY -> of(Day); Dress.NIGHT -> of(Night); Dress.BLACK -> of(Night, Color.Black, button = Color(0xFF1C222B))
            Dress.ENAMEL -> of(Night, Color(0xFF12429B), Color.White, Color(0xFFC9D9F8), Color(0xFF7DF0B4), Color(0xFFFFC27A), Color(0x33FFFFFF), Color.White)
            Dress.WALLPAPER -> if (Build.VERSION.SDK_INT < 31) of(if (night) Night else Day, if (night) Color(0xFF1B2F55) else Color(0xFFDFE9FB)) else { val k = { x: Int -> Color(c.getColor(x)) }; if (night) of(Night, k(android.R.color.system_accent1_800), k(android.R.color.system_accent1_50), k(android.R.color.system_accent1_200), button = k(android.R.color.system_accent1_700), bi = k(android.R.color.system_accent1_50)) else of(Day, k(android.R.color.system_accent1_100), k(android.R.color.system_accent1_900), k(android.R.color.system_accent1_700), live = Color(0xFF00603A), button = k(android.R.color.system_accent1_200), bi = k(android.R.color.system_accent1_900)) }
            Dress.CLEAR -> of(Day, Color(0xB8FFFFFF), ink2 = Color(0xFF33445A), live = Color(0xFF00603A), button = Color(0x66FFFFFF)); Dress.SMOKE -> of(Night, Color(0x990A0F16), Color.White, Color(0xFFDCE5F0), button = Color(0x33FFFFFF), bi = Color.White)
            Dress.BOARD -> of(Night, Color(0xFF07152E), Color(0xFFFFFFFF), Color(0xFFA9BEE3), Color(0xFF6BF0AE), Color(0xFFFFD24A), Color(0xFF14305F), Color.White)
            Dress.LINE -> { val l = line ?: return coat(c, Dress.ENAMEL, null); val ink = Color(l.ink); of(if (Tint.light(l.color) > 0.35) Day else Night, Color(l.color), ink, ink.copy(alpha = 0.78f), ink, ink, ink.copy(alpha = 0.16f), ink, ink) }
            Dress.STRONG -> of(Night, Color.Black, Color.White, Color.White, Color(0xFFB6FF6A), Color(0xFFFFE14A), Color.White, Color.Black)
        }
    }

    // --- Construire

    private fun RemoteViews.txt(id: Int, t: CharSequence?, color: Int) { if (t.isNullOrEmpty()) setViewVisibility(id, View.GONE) else { setViewVisibility(id, View.VISIBLE); setTextViewText(id, t); setTextColor(id, color) } }
    private fun RemoteViews.art(id: Int, b: Bitmap?, words: String? = null) { if (b != null) { setImageViewBitmap(id, b); if (words != null) setContentDescription(id, words) }; setViewVisibility(id, if (b != null) View.VISIBLE else View.GONE) }
    /** Une heure. Celle d'un départ supprimé se barre : le mot, posé entre deux heures, ferait douter de laquelle il parle. */
    private fun RemoteViews.hour(id: Int, d: Departure?, color: Int, k: Coat) { val off = d?.cancelled == true; struck(id, d?.hm, if (off) k.bad else color, if (off) d!!.hm + ", " + tr("supprimé", "cancelled") else null) }
    /** @param words ce que dit le texte quand il est barré ; rien quand il ne l'est pas. */
    private fun RemoteViews.struck(id: Int, t: String?, color: Int, words: String?) { txt(id, t, color); setInt(id, "setPaintFlags", Paint.ANTI_ALIAS_FLAG or if (words != null) Paint.STRIKE_THRU_TEXT_FLAG else 0); if (words != null) setContentDescription(id, words) }
    private fun RemoteViews.icon(id: Int, res: Int, color: Int) { setImageViewResource(id, res); setInt(id, "setColorFilter", color) }

    /** @param id 0 : un simple aperçu, sans bouton. */
    fun build(c: Context, f: Family, look: Store.Look, s: Shown?, id: Int, w: Int, h: Int, busy: Boolean = false): RemoteViews {
        val dress = Dress.entries.firstOrNull { it.name == look.look } ?: Dress.AUTO; val line = look.watch?.line?.let { Book[it] } ?: look.trip?.let { s?.journeys?.firstOrNull()?.rides?.firstOrNull()?.line }
        val k = coat(c, if (f == Family.BOARD && dress == Dress.AUTO) Dress.BOARD else dress, line); val now = System.currentTimeMillis(); val root = RemoteViews(c.packageName, R.layout.w_frame)
        root.setInt(R.id.bg, "setColorFilter", k.back or 0xFF000000.toInt()); root.setInt(R.id.bg, "setImageAlpha", k.back ushr 24)
        val title = when (f) { Family.TRIP -> look.trip?.title; Family.STOP, Family.BOARD, Family.COUNT, Family.LINE -> look.watch?.let { it.stop.name + (it.platform?.takeIf { w > 230 }?.let { v -> tr(" · voie ", " · plat. ") + v } ?: "") }; Family.TRAFFIC -> tr("Trafic", "Traffic"); else -> null }
        val slim = h < 96 || w < 120; val head = title != null && !(f == Family.LINE && h < 90)
        root.setViewVisibility(R.id.head, if (head) View.VISIBLE else View.GONE); root.txt(R.id.title, title?.let { Words.brief(it, ((w - if (w > 190) 112 else 72) / 6.4f).toInt()) }, k.ink)
        root.txt(R.id.when_, if (busy) tr("actualisation", "refreshing") else s?.let { (if (it.stale) tr("dernier connu ", "last known ") else "") + Times.hm(it.at) }?.takeIf { w > 190 }, if (s?.stale == true) k.late else k.ink2); root.icon(R.id.refresh, R.drawable.ic_refresh, k.ink2)
        val empty = when { f.needs == Family.Need.TRIP && look.trip == null || (f.needs == Family.Need.STOP || f.needs == Family.Need.LINE) && look.watch == null -> tr("Touchez pour choisir quoi afficher", "Touch to choose what to show"); s == null && f.needs != Family.Need.NOTHING -> if (busy) tr("Recherche", "Searching") else tr("Touchez pour actualiser", "Touch to refresh"); s?.error != null && s.journeys.isEmpty() && s.departures.isEmpty() && f != Family.TRAFFIC -> s.error; else -> null }
        root.removeAllViews(R.id.content)
        val inner = if (empty != null) RemoteViews(c.packageName, R.layout.w_text).apply { txt(R.id.text, empty, k.ink2) } else when (f) {
            Family.TRAFFIC -> traffic(c, look, s, k, w, h); Family.SEARCH -> search(c, k, w, id); Family.PLACES -> places(c, k, w, h, id)
            else -> Frame(c, look, s!!, k, w, h, now).run { when (f) { Family.TRIP -> trip(); Family.COUNT -> count(); Family.STOP -> stop(); Family.BOARD -> board(); else -> line() } }
        }
        root.addView(R.id.content, inner)
        if (slim) root.setViewPadding(R.id.body, dp(c, 10), dp(c, 7), dp(c, 8), dp(c, 7))
        if (id > 0) {
            root.setOnClickPendingIntent(R.id.refresh, Touch.pending(c, id, Touch.REFRESH)); val open = when { empty != null && (look.trip == null && look.watch == null) && f.needs != Family.Need.LINES -> config(c, id); s?.error != null || s == null && f.needs != Family.Need.NOTHING -> Touch.pending(c, id, Touch.REFRESH); f == Family.TRIP -> Links.pending(c, Links.Go.TRIP, Jx.encodeToString(Trip.serializer(), look.trip!!)); f == Family.BOARD -> Links.pending(c, Links.Go.SCREEN, Links.of(look.watch!!)); look.watch != null -> Links.pending(c, Links.Go.STOP, Links.of(look.watch.stop)); f == Family.TRAFFIC -> Links.pending(c, Links.Go.TRAFFIC); else -> Links.pending(c, Links.Go.NEW) }
            root.setOnClickPendingIntent(R.id.root, open)
        }
        return root
    }
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun config(c: Context, id: Int) = PendingIntent.getActivity(c, id, Intent(c, ConfigActivity::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("idfmium://reglage/$id")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun color(d: Departure, k: Coat) = if (d.cancelled) k.bad else if (d.late >= 2) k.late else if (d.live) k.live else k.ink

    /** Ce qu'il faut pour remplir un widget : ce qu'il montre, ses couleurs, sa place en dp, l'heure qu'il est. */
    private class Frame(val c: Context, val look: Store.Look, val s: Shown, val k: Coat, val w: Int, val h: Int, val now: Long)

    private fun Frame.trip(): RemoteViews {
        val all = s.journeys.filter { it.start > now - 60_000 }; val j = all.firstOrNull { !it.cancelled && !it.broken } ?: all.firstOrNull() ?: return RemoteViews(c.packageName, R.layout.w_text).apply { txt(R.id.text, tr("Ce trajet est passé. Touchez pour actualiser.", "This trip has gone. Touch to refresh."), k.ink2) }
        return RemoteViews(c.packageName, R.layout.w_trip).apply {
            txt(R.id.big, if (j.cancelled) tr("Supprimé", "Cancelled") else tr("Partez à ", "Leave at ") + j.leaves, if (j.cancelled) k.bad else if (j.live) k.live else k.ink); txt(R.id.side, "→ " + j.reaches, k.ink)
            val room = w - 28; val tall = h >= 150
            art(R.id.strip, if (h >= 118 && room > 130) Ink.strip(c, j, room, k.skin, if (tall) 26 else 20) else null, say(j))
            // Sur le quai, sans ouvrir l'application : quelle voie, et où se mettre. Une perturbation passe devant, quand il n'y a pas la place des deux.
            val ride = j.rides.firstOrNull(); val lead = listOfNotNull(ride?.from?.platform?.let { quay(ride.line, it) }, ride?.board?.let { tr("montez ", "board ") + it.words() }).joinToString(" · ").let(Words::cap)
            val more = all.filter { it !== j && !it.cancelled }.map { it.leaves }.distinct().filter { it != j.leaves }; val bad = j.alerts().filter { it.level <= Level.DISTURBED }.minByOrNull { it.level }?.title
            val row = h < 118 || h >= 174; val under = h >= 196; val said = when { !row -> null; bad != null && !under -> bad; lead.isNotEmpty() -> lead; more.isNotEmpty() -> tr("Ensuite", "Then"); else -> null }; val alone = said != null && said != lead && said != bad
            txt(R.id.lead, said, if (alone) k.ink2 else if (said == bad) k.late else k.ink); txt(R.id.more, more.take(if (alone) 3 else if (room > 260) 2 else 1).takeIf { row && it.isNotEmpty() }?.let { l -> (if (alone) "" else tr("puis ", "then ")) + l.joinToString("  ") }, k.ink2); txt(R.id.note, bad.takeIf { under }, k.late)
        }
    }

    /** Les passages choisis. Un écran de gare suit les règles de celui de l'application : des trains, pas les bus de la place. */
    private fun Frame.mine() = Boards.pick(s.departures, look.watch, look.watch?.kind, now)
    private fun Frame.none() = RemoteViews(c.packageName, R.layout.w_text).apply { txt(R.id.text, tr("Aucun passage annoncé", "No departure announced"), k.ink2) }

    /** Le prochain départ en grand. @param rest ce qui l'entoure, d'après tous ceux qui roulent : il est le premier. */
    private fun Frame.next(layout: Int, badge: Int, rest: RemoteViews.(List<Departure>) -> Unit): RemoteViews { val l = mine().filter { !it.cancelled }; val d = l.firstOrNull() ?: return none()
        return RemoteViews(c.packageName, layout).apply { setImageViewBitmap(R.id.badge, Ink.badge(c, d.line, badge)); val row = layout == R.layout.w_line; val wide = w >= 230 && (row || h >= 130); txt(R.id.toward, Words.brief(d.toward, ((w - if (row && wide) 168 else 62) / 6.3f).toInt()), k.ink2); art(R.id.strip, if (wide) Ink.track(c, d.line, 92, 40, k.skin) else null); rest(l) } }
    /** Une rangée par départ, ou par ligne, autant qu'il en tient. */
    private fun <T> Frame.rows(l: List<T>, tall: Int, layout: Int, line: (T) -> Line, rest: RemoteViews.(T) -> Unit): RemoteViews { if (l.isEmpty()) return none(); val box = RemoteViews(c.packageName, R.layout.w_list)
        for (x in l.take(((h - 50) / tall).coerceIn(1, 9))) box.addView(R.id.list, RemoteViews(c.packageName, layout).apply { setImageViewBitmap(R.id.badge, Ink.badge(c, line(x), 22)); setContentDescription(R.id.badge, line(x).words()); rest(x) }); return box }

    private fun Frame.count() = next(R.layout.w_count, 26) { l -> val d = l[0]; val left = d.time - now
            if (left in 0..5_400_000) { setChronometer(R.id.clock, SystemClock.elapsedRealtime() + left, null, true); if (Build.VERSION.SDK_INT >= 24) setChronometerCountDown(R.id.clock, true); setTextColor(R.id.clock, color(d, k)); setViewVisibility(R.id.clock, View.VISIBLE); setViewVisibility(R.id.big, View.GONE) } else { setViewVisibility(R.id.clock, View.GONE); txt(R.id.big, d.hm, color(d, k)) }
            txt(R.id.more, (listOf(d) + l.drop(1).take(if (w > 150) 2 else 1)).joinToString(" · ") { it.hm }.takeIf { h > 118 }, k.ink2)
    }

    private fun Frame.stop() = rows(groups(mine(), now), 31, R.layout.w_row, { it.line }) { x -> txt(R.id.toward, Words.brief(x.toward, ((w - if (w > 220) 172 else 128) / 6.9f).toInt()), k.ink)
        // Le premier qui roule est en grand ; un départ supprimé avant lui reste écrit, barré.
        val a = x.next.firstOrNull { !it.cancelled } ?: x.next[0]; val gone = x.next.firstOrNull { it.cancelled && it.time < a.time }; hour(R.id.zero, gone, k.bad, k); art(R.id.live, if (a.live && !a.cancelled) Ink.live(c, color(a, k)) else null); hour(R.id.one, a, color(a, k), k); hour(R.id.two, x.next.firstOrNull { it.time > a.time }?.takeIf { w > if (gone == null) 220 else 300 }, k.ink2, k) }

    private fun Frame.board(): RemoteViews {
        val sign = k.back == 0xFF07152E.toInt()
        return rows(mine(), 34, R.layout.w_board_row, { it.line }) { d -> val late = d.was != null && d.late > 0; hour(R.id.one, d, if (sign) (if (late) 0xFFFFA24A else 0xFFFFD24A).toInt() else if (late) k.late else color(d, k), k); txt(R.id.toward, Words.brief(d.toward, ((w - if (d.cancelled || d.was != null) 200 else 150) / 7.2f).toInt()), if (d.cancelled) k.ink2 else k.ink)
            // La vraie heure devant ; celle qui était prévue, barrée, derrière.
            if (d.cancelled) struck(R.id.two, tr("supprimé", "cancelled"), k.bad, null) else struck(R.id.two, d.was, k.ink2, d.was?.let { tr("au lieu de ", "instead of ") + it }); art(R.id.track, d.platform?.takeIf { !d.cancelled }?.let { Ink.platform(c, it, k.ink) }, d.platform?.let { quay(d.line, it) }) }
    }

    private fun Frame.line() = next(R.layout.w_line, 28) { l -> val d = l[0]; val a = l.take(3); listOf(R.id.one, R.id.two, R.id.three).forEachIndexed { i, v -> txt(v, a.getOrNull(i)?.takeIf { i == 0 || w > 150 + i * 60 }?.let { it.hm }, if (i == 0) color(d, k) else k.ink) } }

    private fun traffic(c: Context, look: Store.Look, s: Shown?, k: Coat, w: Int, h: Int): RemoteViews {
        val ids = look.lines.ifEmpty { if (Graph.started) Graph.store.mine.value.lines else emptyList() }; val lines = ids.mapNotNull { Book[it] }.ifEmpty { Book.famous.filter { it.mode == Mode.METRO || it.mode == Mode.RER || it.mode == Mode.TRAIN && it.name.length == 1 } }
        val pairs = lines.map { it to s?.states?.get(it.id) }; val bad = pairs.filter { it.second != null && it.second!!.level <= Level.WORKS }
        return RemoteViews(c.packageName, R.layout.w_traffic).apply {
            art(R.id.strip, Ink.grid(c, pairs, w - 28, (h - 78).coerceAtLeast(30), if (lines.size > 14) 24 else 30, k.skin), if (bad.isEmpty()) tr("Aucune perturbation", "No disruption") else bad.joinToString(", ") { it.first.words() + " " + it.second!!.level.label() })
            txt(R.id.more, s?.error ?: if (s == null) tr("Touchez pour actualiser", "Touch to refresh") else if (bad.isEmpty()) tr("Trafic normal", "Normal service") else (if (bad.size > 1) count(bad.size, "ligne touchée", "line affected", "lignes touchées", "lines affected") + " · " else "") + bad.first().second!!.title, if (s == null || s.error != null) k.ink2 else if (bad.isEmpty()) k.live else k.late)
        }
    }

    /** Le fond d'un bouton : sa couleur, puis sa transparence. */
    private fun RemoteViews.field(k: Coat) { setInt(R.id.field, "setColorFilter", k.button or 0xFF000000.toInt()); setInt(R.id.field, "setImageAlpha", k.button ushr 24) }

    private fun search(c: Context, k: Coat, w: Int, id: Int): RemoteViews = RemoteViews(c.packageName, R.layout.w_search).apply {
        field(k); icon(R.id.glass, R.drawable.ic_search, k.buttonInk); txt(R.id.text, tr("Où allons-nous ?", "Where to?"), k.buttonInk); icon(R.id.mic, R.drawable.ic_mic, k.buttonInk); icon(R.id.home, R.drawable.ic_home, k.ink); icon(R.id.work, R.drawable.ic_work, k.ink)
        setViewVisibility(R.id.home, if (w > 235) View.VISIBLE else View.GONE); setViewVisibility(R.id.work, if (w > 335) View.VISIBLE else View.GONE)
        if (id > 0) { setOnClickPendingIntent(R.id.bar, Links.pending(c, Links.Go.NEW)); setOnClickPendingIntent(R.id.mic, Links.pending(c, Links.Go.MIC)); setOnClickPendingIntent(R.id.home, Links.pending(c, Links.Go.HOME)); setOnClickPendingIntent(R.id.work, Links.pending(c, Links.Go.WORK)) }
    }

    private fun places(c: Context, k: Coat, w: Int, h: Int, id: Int): RemoteViews {
        val m = if (Graph.started) Graph.store.mine.value else Mine(); class B(val icon: Int, val name: String, val go: PendingIntent)
        val all = listOf(B(R.drawable.ic_home, tr("Maison", "Home"), Links.pending(c, Links.Go.HOME)), B(R.drawable.ic_work, tr("Travail", "Work"), Links.pending(c, Links.Go.WORK))) + m.places.take(4).map { B(if (it.kind == Kind.STOP) R.drawable.ic_train else R.drawable.ic_star_fill, it.name, Links.pending(c, Links.Go.TO, Links.of(it))) } + B(R.drawable.ic_search, tr("Nouveau trajet", "New trip"), Links.pending(c, Links.Go.NEW))
        return RemoteViews(c.packageName, R.layout.w_row_of).apply { val n = (w / 78).coerceIn(1, 6); (if (all.size > n) all.take(n - 1) + all.last() else all).forEach { b -> addView(R.id.list, RemoteViews(c.packageName, R.layout.w_button).apply { field(k); icon(R.id.glass, b.icon, k.buttonInk); txt(R.id.text, b.name.takeIf { h > 84 }, k.ink); if (id > 0) setOnClickPendingIntent(R.id.bar, b.go) }) } }
    }

    // --- Mettre à jour

    fun family(c: Context, id: Int): Family? = AppWidgetManager.getInstance(c).getAppWidgetInfo(id)?.provider?.className?.let { n -> Family.entries.firstOrNull { it.cls.name == n } }
    fun ids(c: Context): List<Int> { val m = AppWidgetManager.getInstance(c); return Family.entries.flatMap { f -> runCatching { m.getAppWidgetIds(ComponentName(c, f.cls)).toList() }.getOrDefault(emptyList()) } }

    private fun sizes(m: AppWidgetManager, id: Int, f: Family): List<Pair<Int, Int>> { val o: Bundle = m.getAppWidgetOptions(id)
        if (Build.VERSION.SDK_INT >= 31) @Suppress("DEPRECATION") o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.takeIf { it.isNotEmpty() }?.let { l -> return l.map { it.width.toInt() to it.height.toInt() }.distinct().take(4) }
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT); return listOf((if (w > 40) w else f.w) to (if (h > 40) h else f.h)) }

    fun draw(c: Context, id: Int, busy: Boolean = false) { runCatching {
        val m = AppWidgetManager.getInstance(c); val f = family(c, id) ?: return; val look = Graph.store.widget(id) ?: Store.Look(f.name); val s = Graph.store.widgetData(id)?.let { runCatching { Jx.decodeFromString(Shown.serializer(), it) }.getOrNull() }
        val l = sizes(m, id, f); val v = if (Build.VERSION.SDK_INT >= 31 && l.size > 1) RemoteViews(l.associate { (w, h) -> SizeF(w.toFloat(), h.toFloat()) to build(c, f, look, s, id, w, h, busy) }) else build(c, f, look, s, id, l[0].first, l[0].second, busy); m.updateAppWidget(id, v)
    }.onFailure { io.github.joynix28.idfmium.system.Crash.note(it) } }

    private fun light(j: Journey) = j.copy(legs = j.legs.map { l -> l.copy(path = emptyList(), steps = emptyList(), calls = listOf(l.from, l.to), alerts = l.alerts.take(2).map { it.copy(text = "", periods = emptyList(), stops = emptyList()) }) })

    /** Le genre de véhicules à montrer : celui qui est choisi ; sinon, pour un écran de gare, celui que l'on attend là. */
    fun kind(f: Family, w: Watch, l: List<Departure>): Show? = w.kind ?: if (f == Family.BOARD && w.line == null) Boards.first(Boards.modes(Graph.open.stops.find(w.stop.zone)?.let(Graph.open.stops::lines).orEmpty(), l)) else null

    suspend fun load(look: Store.Look, f: Family): Shown? { val now = System.currentTimeMillis()
        return when (f.needs) {
            Family.Need.NOTHING -> null
            Family.Need.TRIP -> { val t = look.trip ?: return null; val from = t.from ?: Graph.where.now(5_000)?.let { io.github.joynix28.idfmium.system.Locator.place(it.pt) } ?: return Shown(now, error = tr("Position inconnue. Donnez un départ fixe à ce trajet.", "Location unknown. Give this trip a fixed start.")); attempt { Graph.repo.plan(from, t.to, t.wishes) }.fold({ r -> val o = r.options.firstOrNull(); Shown(now, ((o?.journeys.orEmpty()) + r.options.drop(1).map { it.first }.sortedBy { it.start }).take(5).map(::light)) }, { Shown(now, error = it.say) }) }
            Family.Need.STOP, Family.Need.LINE -> { val w = look.watch ?: return null; attempt { Graph.repo.departures(w.stop) }.fold({ t -> Shown(t.at, departures = Boards.pick(t.departures, w, kind(f, w, t.departures), now).take(40).map { it.copy(via = emptyList()) }, stale = t.stale) }, { Shown(now, error = it.say) }) }
            Family.Need.LINES -> attempt { Graph.repo.traffic(only = look.lines.mapNotNull { Book[it] }.ifEmpty { null }) }.fold({ t -> Shown(t.at, states = t.by.mapNotNull { (k, l) -> l.filter { it.active(now) && it.level <= Level.WORKS }.minByOrNull { it.level.ordinal * 2 + if (it.whole) 0 else 1 }?.let { k to it.copy(text = "", periods = emptyList(), stops = emptyList()) } }.toMap()) }, { Shown(now, error = it.say) })
        } }

    suspend fun one(c: Context, id: Int, show: Boolean) { val f = family(c, id) ?: return; if (f.needs != Family.Need.NOTHING) { if (show) draw(c, id, true); val look = Graph.store.widget(id) ?: Store.Look(f.name); val old = Graph.store.widgetData(id)?.let { runCatching { Jx.decodeFromString(Shown.serializer(), it) }.getOrNull() }; val s = load(look, f)
        // Une erreur n'efface pas des horaires encore bons : ils restent, marqués comme anciens.
        val now = System.currentTimeMillis(); val keep = s?.error != null && old != null && (old.journeys.any { it.start > now } || old.departures.any { it.time > now } || old.states.isNotEmpty())
        if (s != null) Graph.store.widgetData(id, Jx.encodeToString(Shown.serializer(), if (keep) Shown(old!!.at, old.journeys, old.departures, old.states, stale = true) else s)) }; draw(c, id) }

    private fun due(id: Int, now: Long): Long { val s = Graph.store.widgetData(id)?.let { runCatching { Jx.decodeFromString(Shown.serializer(), it) }.getOrNull() } ?: return now; val next = (s.departures.filter { it.time > s.at + 60_000 }.minOfOrNull { it.time } ?: s.journeys.minOfOrNull { it.start } ?: Long.MAX_VALUE) + 20_000; val calm = now.paris().hour in 1..4; return minOf(s.at + if (calm) 3_600_000 else 900_000, maxOf(next, s.at + 300_000)) }
    /** Le prochain départ affiché qui sera passé : le widget l'efface alors, sans rien demander au réseau. */
    private fun gone(id: Int, now: Long): Long? = Graph.store.widgetData(id)?.let { runCatching { Jx.decodeFromString(Shown.serializer(), it) }.getOrNull() }?.let { s -> (s.departures.map { it.time + 21_000 } + s.journeys.map { it.start + 61_000 }).filter { it > now }.minOrNull() }
    /** Quand revenir. Rien ne tourne entre-temps, et rien ne réveille le téléphone pour ça. */
    fun next(c: Context, now: Long): Long? = ids(c).filter { family(c, it)?.needs != Family.Need.NOTHING && (Graph.store.widget(it) != null || family(c, it) == Family.TRAFFIC) }.flatMap { listOfNotNull(due(it, now), gone(it, now)) }.minOrNull()?.coerceAtLeast(now + 60_000)
    suspend fun refresh(c: Context, all: Boolean) = coroutineScope { val now = System.currentTimeMillis(); val (due, rest) = ids(c).partition { all || due(it, now) <= now + 30_000 }; rest.forEach { draw(c, it) }; due.map { id -> async { attempt { one(c, id, false) } } }.awaitAll(); Unit }

    /** Depuis Android 15, le téléphone montre dans son choix de widgets de vrais widgets, et non des images. Il n'en accepte que quelques-uns par heure : une fois par version suffit. */
    fun showcase(c: Context) { if (Build.VERSION.SDK_INT < 35) return; val m = AppWidgetManager.getInstance(c); val now = System.currentTimeMillis()
        for (f in Family.entries) { val k = "vitrine-${f.name}"; if (Graph.store.text(k) == BuildConfig.VERSION_NAME) continue; runCatching { if (m.setWidgetPreview(ComponentName(c, f.cls), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, build(c, f, Sample.look(f, null, null), Sample.shown(f, now), 0, f.w, f.h))) Graph.store.text(k, BuildConfig.VERSION_NAME) else return } } }

    /** Demande au téléphone de poser ce widget sur l'écran d'accueil. */
    fun pin(c: Context, f: Family, look: Store.Look): Boolean = runCatching { val m = AppWidgetManager.getInstance(c); if (!m.isRequestPinAppWidgetSupported) return false; Graph.store.pending = look; val done = PendingIntent.getBroadcast(c, 77, Intent(c, Touch::class.java).setAction(Touch.PLACED), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0); m.requestPinAppWidget(ComponentName(c, f.cls), null, done) }.getOrDefault(false)
}

/** Les boutons posés sur les widgets. */
class Touch : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Graph.start(c); val id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        when (i.action) {
            REFRESH -> { io.github.joynix28.idfmium.net.Http.forget(); Wake.work(this, c) { Widgets.one(c, id, true) } }
            PLACED -> { val p = Graph.store.pending; if (id > 0 && p != null) { Graph.store.widget(id, p); Graph.store.pending = null; Wake.work(this, c) { Widgets.one(c, id, true) } } }
        }
    }
    companion object { const val REFRESH = "io.github.joynix28.idfmium.ACTUALISER"; const val PLACED = "io.github.joynix28.idfmium.POSE"
        fun pending(c: Context, id: Int, a: String): PendingIntent = PendingIntent.getBroadcast(c, id, Intent(c, Touch::class.java).setAction(a).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
}

abstract class Base : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { Graph.start(c); ids.forEach { Widgets.draw(c, it) }; Wake.work(this, c) { ids.forEach { Widgets.one(c, it, false) } } }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) { Graph.start(c); Widgets.draw(c, id) }
    override fun onDeleted(c: Context, ids: IntArray) { Graph.start(c); ids.forEach { Graph.store.widget(it, null); Graph.store.widgetData(it, null) }; Planner.set(c) }
}
class TripWidget : Base(); class CountWidget : Base(); class StopWidget : Base(); class BoardWidget : Base(); class LineWidget : Base(); class TrafficWidget : Base(); class SearchWidget : Base(); class PlacesWidget : Base()
