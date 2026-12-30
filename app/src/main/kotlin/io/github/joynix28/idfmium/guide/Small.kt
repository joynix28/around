// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.guide

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.R
import io.github.joynix28.idfmium.core.Phase
import io.github.joynix28.idfmium.core.tr

/**
 * La petite fenêtre du guidage. On sort de l'application : la prochaine étape et la carte restent au premier plan,
 * par-dessus les autres. Dès Android 12, le téléphone l'ouvre de lui-même ; avant, on le lui demande en partant.
 */
object Small {
    /** L'application n'est plus que cette petite fenêtre. */ var on by mutableStateOf(false)
    /** Quand on ouvre nous-mêmes une page du téléphone, ce n'est pas partir. */ @Volatile var busy = 0L
    fun able(c: Context) = c.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private val ready get() = Guide.on && Graph.store.prefs.value.small && Guide.state.value?.cue?.phase != Phase.DONE

    private fun act(c: Context, icon: Int, name: String, what: String, id: Int) = RemoteAction(Icon.createWithResource(c, icon), name, name, PendingIntent.getService(c, id, GuideService.intent(c, what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    private fun shape(c: Context): PictureInPictureParams { val phase = Guide.state.value?.cue?.phase; val voice = Graph.store.prefs.value.voice
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(4, 5)).setActions(listOf(
            act(c, if (voice) R.drawable.ic_voice else R.drawable.ic_voice_off, if (voice) tr("Couper la voix", "Mute") else tr("Remettre la voix", "Unmute"), GuideService.VOICE, 21),
            act(c, R.drawable.ic_check, when (phase) { Phase.RIDE -> tr("Je suis descendu", "I got off"); Phase.WAIT -> tr("Je suis dedans", "I am on board"); else -> tr("J'y suis", "I am there") }, GuideService.NEXT, 22)))
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(ready).setSeamlessResizeEnabled(false)
        if (Build.VERSION.SDK_INT >= 33) b.setTitle(tr("Guidage", "Guidance")).setSubtitle(Guide.target?.name.orEmpty())
        return b.build() }

    /** À refaire quand le guidage commence, finit ou change d'étape : le téléphone sait alors quoi faire si l'on part. */
    fun set(a: Activity) { if (able(a)) runCatching { a.setPictureInPictureParams(shape(a)) } }
    fun open(a: Activity): Boolean = Guide.on && able(a) && runCatching { a.enterPictureInPictureMode(shape(a)) }.getOrDefault(false)
    /** On quitte l'application, sur un téléphone d'avant Android 12. */
    fun leaving(a: Activity) { if (Build.VERSION.SDK_INT < 31 && ready && System.currentTimeMillis() - busy > 1_500) open(a) }
}
