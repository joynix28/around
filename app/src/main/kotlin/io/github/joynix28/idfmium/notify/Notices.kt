// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.joynix28.idfmium.R
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Alarm
import io.github.joynix28.idfmium.guide.Guide
import io.github.joynix28.idfmium.guide.GuideService
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.widget.Ink

object Notices {
    private const val GUIDE = "guidage"; private const val NEWS = "changements"; private const val TRIPS = "trajets"; private const val LINES = "lignes"
    const val GUIDE_ID = 1; private const val NEWS_ID = 2

    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        fun add(id: String, name: String, note: String, level: Int, quiet: Boolean = false) = m.createNotificationChannel(NotificationChannel(id, name, level).apply { description = note; if (quiet) { setSound(null, null); enableVibration(false); setShowBadge(false) } })
        add(GUIDE, tr("Guidage en cours", "Live guidance"), tr("La prochaine étape, toujours visible", "The next step, always visible"), NotificationManager.IMPORTANCE_LOW, true)
        add(NEWS, tr("Retards et suppressions", "Delays and cancellations"), tr("Pendant un trajet, quand quelque chose change", "During a trip, when something changes"), NotificationManager.IMPORTANCE_HIGH)
        add(TRIPS, tr("Trajets surveillés", "Watched trips"), tr("L'heure de partir, et les problèmes sur vos trajets", "Time to leave, and problems on your trips"), NotificationManager.IMPORTANCE_HIGH)
        add(LINES, tr("Mes lignes", "My lines"), tr("Quand une ligne suivie est perturbée", "When a line you follow is disrupted"), NotificationManager.IMPORTANCE_DEFAULT)
    }
    fun allowed(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    @SuppressLint("MissingPermission") fun post(c: Context, id: Int, n: Notification) { if (allowed(c)) runCatching { NotificationManagerCompat.from(c).notify(id, n) }.onFailure { io.github.joynix28.idfmium.system.Crash.note(it) } }
    fun clearGuide(c: Context) { NotificationManagerCompat.from(c).cancel(GUIDE_ID); clearNews(c) }
    /** Ce qui avait changé ne compte plus : l'annonce ne traîne pas dans les notifications. */
    fun clearNews(c: Context) = NotificationManagerCompat.from(c).cancel(NEWS_ID)

    /** Ce qui se voit dans la notification : elle n'est refaite que si cela change. */
    fun key(s: Guide.State): String { val q = s.cue; val m = Times.left(q.until, System.currentTimeMillis()); return "${q.leg}${q.phase}${q.title}${q.text}$m${q.hops}${q.turn}${if (q.phase == Phase.WALK) q.turnIn / 20 else 0}${(q.progress * 60).toInt()}${s.news}${s.journey.end / 60_000}${coming(s)}" }
    /** Où en est le véhicule que l'on attend. */
    private fun coming(s: Guide.State) = s.coming?.takeIf { s.cue.phase == Phase.WAIT }?.words(System.currentTimeMillis())

    /** La carte vivante. Dès Android 16, elle se voit aussi dans la barre d'état, avec le trajet dessiné aux couleurs de ses lignes. */
    fun guide(c: Context, s: Guide.State?): Notification {
        val b = NotificationCompat.Builder(c, GUIDE).setSmallIcon(R.drawable.ic_note).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setContentIntent(Links.pending(c, Links.Go.LIVE)).setColor(0xFF12429B.toInt())
        val q = s?.cue ?: return b.setContentTitle("IDFMium").setContentText(tr("Préparation du guidage", "Getting guidance ready")).build()
        val j = s.journey; val now = System.currentTimeMillis(); val whole = (j.end - j.start).coerceAtLeast(1); val l = j.legs.getOrNull(q.leg); val m = Times.left(q.until, now)
        val title = if (q.phase == Phase.WALK && q.turnIn > 0) Geo.words(q.turnIn) + " · " + q.title else q.title
        val short = when (q.phase) { Phase.RIDE -> if (q.hops <= 1) tr("Descendez", "Get off") else "${q.hops} " + tr("arrêts", "stops"); Phase.WAIT -> if (m <= 0) tr("arrive", "due") else if (m < 60) "$m min" else Times.hm(q.until, l?.from?.clock); Phase.WALK -> Geo.words(if (q.turnIn > 0) q.turnIn else q.metersLeft); Phase.SOON -> Times.hm(q.until, l?.from?.clock); Phase.DONE -> tr("Arrivé", "Arrived") }
        // Le trajet dessiné n'existe que depuis Android 16, et des systèmes de constructeur le refusent : ailleurs, une barre simple et tout le texte.
        val done = (q.progress * 1000).toInt().coerceIn(0, 1000); val rich = if (Build.VERSION.SDK_INT < 36) null else runCatching { NotificationCompat.ProgressStyle().setStyledByProgress(false).setProgress(done).setProgressSegments(j.legs.filter { it.end > it.start }.map { x -> NotificationCompat.ProgressStyle.Segment(((x.end - x.start) * 1000 / whole).toInt().coerceAtLeast(1)).setColor(x.line?.color ?: 0xFF9AA8BA.toInt()) }).also { s -> l?.line?.let { s.setProgressTrackerIcon(IconCompat.createWithBitmap(Ink.vehicle(c, it, 26))) } } }.getOrNull()
        l?.line?.let { b.setLargeIcon(Ink.badge(c, it, 40)) }
        b.setContentTitle(title).setContentText(s.news ?: if (q.phase == Phase.RIDE && q.hops <= 1 && q.after != null) q.text + " · " + q.after.text else coming(s) ?: q.text).setSubText(tr("Arrivée ", "Arrives ") + Times.hm(q.arrive, j.legs.last().to.clock)).setRequestPromotedOngoing(true).setShortCriticalText(short)
        if (rich != null) b.setStyle(rich) else b.setProgress(1000, done, false).setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(s.news ?: q.text, coming(s), q.after?.text).joinToString("\n")))
        if (q.phase == Phase.WAIT && q.until > now) b.setWhen(q.until).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true) else b.setShowWhen(false)
        fun act(a: String, id: Int) = PendingIntent.getService(c, id, GuideService.intent(c, a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (q.phase != Phase.DONE) b.addAction(0, when (q.phase) { Phase.RIDE -> tr("Je suis descendu", "I got off"); Phase.WAIT -> tr("Je suis dedans", "I am on board"); else -> tr("J'y suis", "I am there") }, act(GuideService.NEXT, 11))
        return b.addAction(0, tr("Arrêter", "Stop"), act(GuideService.STOP, 12)).build()
    }

    fun news(c: Context, text: String) = post(c, NEWS_ID, big(c, NEWS, tr("Votre trajet change", "Your trip changes"), text).setTimeoutAfter(900_000).setContentIntent(Links.pending(c, Links.Go.LIVE)).build())

    private fun big(c: Context, channel: String, title: String, body: String) = NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_note).setColor(0xFF12429B.toInt()).setContentTitle(title).setContentText(body.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setPriority(NotificationCompat.PRIORITY_HIGH)

    private fun row(j: Journey) = "${j.leaves} → ${j.reaches}, ${Times.span(j.minutes)} : " + j.rides.joinToString(", ") { it.line!!.words() } + if (j.cancelled) tr(" (supprimé)", " (cancelled)") else j.rides.firstOrNull { it.late >= 2 }?.let { " (${it.line!!.name} : ${Words.late(it.late)})" }.orEmpty()

    /** L'heure de partir, ou un problème sur un trajet surveillé. */
    fun trip(c: Context, a: Alarm, l: List<Journey>, words: List<String>, soon: Boolean) {
        val now = System.currentTimeMillis(); val ok = l.filter { !it.cancelled && !it.broken }; val first = ok.firstOrNull() ?: l.firstOrNull()
        val title = when { first == null -> a.trip.title; soon -> a.trip.title + " : " + (Times.left(first.start, now).let { if (it <= 0) tr("partez maintenant", "leave now") else tr("partez dans $it min", "leave in $it min") }); else -> a.trip.title + " · " + Times.dayLabel(first.start, now, first.clock) + " " + first.leaves }
        val body = (words + (if (soon) ok.take(3) else ok.take(2)).map(::row)).ifEmpty { listOf(tr("Aucun trajet trouvé.", "No trip found.")) }.joinToString("\n")
        val n = big(c, TRIPS, title, body).setContentIntent(Links.pending(c, Links.Go.TRIP, a.trip.id)).setSubText(tr("Vérifié à ", "Checked at ") + Times.hm(now)); first?.rides?.firstOrNull()?.line?.let { n.setLargeIcon(Ink.badge(c, it, 40)) }
        if (soon) n.setTimeoutAfter(3_600_000)
        post(c, 1_000 + (a.id.hashCode() and 0xFFFF), n.build())
    }
    fun line(c: Context, l: Line, a: Alert, now: Long) = post(c, 100_000 + (l.id.hashCode() and 0xFFFF), big(c, LINES, Words.cap(l.words()) + " : " + (a.next(now)?.takeIf { !a.active(now) }?.let { tr("à venir, ", "coming up, ") + Times.point(it, now) } ?: a.level.label().lowercase()), a.title + if (a.text.isNotEmpty()) "\n" + a.text.take(300) else "").setPriority(NotificationCompat.PRIORITY_DEFAULT).setLargeIcon(Ink.badge(c, l, 40)).setContentIntent(Links.pending(c, Links.Go.LINE, l.id)).build())
}
