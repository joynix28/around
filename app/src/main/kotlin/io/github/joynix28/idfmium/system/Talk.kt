// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.Lang

/**
 * La voix du téléphone, dans la langue de l'application. Baisse la musique le temps de parler. Sans choix de la
 * personne, la plus naturelle de celles qui marchent sans réseau : sous terre, une voix en ligne se tairait.
 */
class Talk(private val c: Context) {
    /** @param name son nom chez le moteur. @param country d'où vient l'accent. @param fine une voix naturelle. @param far elle demande Internet. */
    class Speaker(val name: String, val country: String, val fine: Boolean, val far: Boolean)

    private var tts: TextToSpeech? = null; private var ready = false; private val queue = ArrayDeque<() -> Unit>(); private var tuned: Any? = null; private var last = ""; private var lastAt = 0L; private var fell = false
    private val audio = c.getSystemService(AudioManager::class.java)
    private val look = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(look).build()
    private val prefs get() = Graph.store.prefs.value

    private fun open(then: () -> Unit) { if (ready) { then(); return }; queue += then; if (tts != null) return
        tts = TextToSpeech(c) { s -> val t = tts; // Aucun moteur de voix : ceux qui attendaient l'apprennent, au lieu d'attendre toujours.
            if (t == null || s != TextToSpeech.SUCCESS) { tts = null; while (queue.isNotEmpty()) runCatching { queue.removeFirst()() }; return@TextToSpeech }
            runCatching { t.setAudioAttributes(look); t.setOnUtteranceProgressListener(object : UtteranceProgressListener() { override fun onStart(id: String?) {}; override fun onDone(id: String?) = rest(); @Deprecated("ancien Android") override fun onError(id: String?) = again(); override fun onError(id: String?, code: Int) = again() }) }
            ready = true; while (queue.isNotEmpty()) runCatching { queue.removeFirst()() } } }
    private fun rest() { audio.abandonAudioFocusRequest(focus) }
    /** Une voix en ligne qui n'a plus de réseau : la phrase est redite par une voix du téléphone. */
    private fun again() { rest(); if (!fell && last.isNotEmpty()) { fell = true; tuned = null; val t = last; android.os.Handler(android.os.Looper.getMainLooper()).post { say(t) } } }

    private fun all(t: TextToSpeech): List<Voice> = runCatching { t.voices.orEmpty().filter { it.locale.language == Lang.locale.language && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() } }.getOrDefault(emptyList())
    private fun rank(v: Voice) = (if (v.isNetworkConnectionRequired) 0 else 10_000) + v.quality * 10 + (if (v.locale.country == Lang.locale.country) 50 else 0) - v.latency / 100
    /** Règle la langue, la voix et l'allure. Rend faux quand le téléphone n'a aucune voix dans cette langue. */
    private fun tune(t: TextToSpeech): Boolean { val want = listOf(Lang.code, prefs.speaker, prefs.pace, fell); if (want == tuned) return true
        val known = t.setLanguage(Lang.locale) >= TextToSpeech.LANG_AVAILABLE; val l = all(t); val mine = l.firstOrNull { it.name == prefs.speaker && !(fell && it.isNetworkConnectionRequired) }
        // Celle que la personne a réglée dans son téléphone reste, sauf si une autre, déjà là, parle nettement mieux.
        val best = l.maxByOrNull(::rank); val now = t.voice; (mine ?: best?.takeIf { now == null || now.locale.language != Lang.locale.language || now.isNetworkConnectionRequired || it.quality > now.quality })?.let { t.voice = it }
        t.setSpeechRate(prefs.pace); val ok = known || l.isNotEmpty(); tuned = want.takeIf { ok }; return ok }

    fun say(text: String) = open { val t = tts ?: return@open; if (!tune(t)) return@open; last = text; audio.requestAudioFocus(focus)
        // Une phrase à peine commencée se finit ; une consigne plus ancienne laisse la place à la nouvelle.
        val now = System.currentTimeMillis(); t.speak(text, if (t.isSpeaking && now - lastAt < 2_500) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, Bundle(), "idfmium"); lastAt = now }
    /** Les voix installées dans la langue de l'application, les plus naturelles d'abord. Aucune : le téléphone ne la parle pas. */
    fun speakers(done: (List<Speaker>) -> Unit) = open { done(tts?.let(::all).orEmpty().sortedByDescending(::rank).map { Speaker(it.name, it.locale.getDisplayCountry(Lang.locale), it.quality >= Voice.QUALITY_HIGH, it.isNetworkConnectionRequired) }) }
    fun hush() { runCatching { tts?.stop(); rest() } }
    fun close() { runCatching { tts?.stop(); tts?.shutdown() }; tts = null; ready = false; tuned = null; fell = false }
}

/** Des vibrations courtes, qui veulent dire quelque chose. */
object Buzz {
    enum class Kind(val times: LongArray, val force: IntArray) {
        TICK(longArrayOf(0, 18), intArrayOf(0, 90)), LEFT(longArrayOf(0, 60, 90, 60), intArrayOf(0, 200, 0, 200)), RIGHT(longArrayOf(0, 190), intArrayOf(0, 200)), OFF(longArrayOf(0, 160, 110, 160, 110, 340), intArrayOf(0, 255, 0, 255, 0, 255)), GOOD(longArrayOf(0, 40, 60, 90), intArrayOf(0, 120, 0, 220)), WARN(longArrayOf(0, 320, 160, 320), intArrayOf(0, 255, 0, 255)),
    }
    fun play(c: Context, k: Kind) { runCatching { val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java); if (v.hasVibrator()) v.vibrate(if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(k.times, k.force, -1) else VibrationEffect.createWaveform(k.times, -1)) } }
}
