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
import io.github.joynix28.idfmium.core.Lang

/** La voix du téléphone. Baisse la musique le temps de parler. */
class Talk(private val c: Context) {
    private var tts: TextToSpeech? = null; private var ready = false; private val queue = ArrayDeque<String>()
    private val audio = c.getSystemService(AudioManager::class.java)
    private val look = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(look).build()

    private fun open() {
        if (tts != null) return
        tts = TextToSpeech(c) { s ->
            val t = tts ?: return@TextToSpeech; if (s != TextToSpeech.SUCCESS) { queue.clear(); return@TextToSpeech }
            runCatching { t.language = Lang.locale; t.setAudioAttributes(look); t.setOnUtteranceProgressListener(object : UtteranceProgressListener() { override fun onStart(id: String?) {}; override fun onDone(id: String?) { audio.abandonAudioFocusRequest(focus) }; @Deprecated("ancien Android") override fun onError(id: String?) { audio.abandonAudioFocusRequest(focus) } }) }
            ready = true; while (queue.isNotEmpty()) speak(queue.removeFirst())
        }
    }
    fun say(text: String) { open(); if (ready) speak(text) else { queue.clear(); queue += text } }
    private fun speak(text: String) { runCatching { audio.requestAudioFocus(focus); tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "idfmium") } }
    fun hush() { runCatching { tts?.stop(); audio.abandonAudioFocusRequest(focus) } }
    fun close() { runCatching { tts?.stop(); tts?.shutdown() }; tts = null; ready = false }
}

/** Des vibrations courtes, qui veulent dire quelque chose. */
object Buzz {
    enum class Kind(val times: LongArray, val force: IntArray) {
        TICK(longArrayOf(0, 18), intArrayOf(0, 90)), LEFT(longArrayOf(0, 60, 90, 60), intArrayOf(0, 200, 0, 200)), RIGHT(longArrayOf(0, 190), intArrayOf(0, 200)), OFF(longArrayOf(0, 160, 110, 160, 110, 340), intArrayOf(0, 255, 0, 255, 0, 255)), GOOD(longArrayOf(0, 40, 60, 90), intArrayOf(0, 120, 0, 220)), WARN(longArrayOf(0, 320, 160, 320), intArrayOf(0, 255, 0, 255)),
    }
    fun play(c: Context, k: Kind) { runCatching { val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java); if (v.hasVibrator()) v.vibrate(if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(k.times, k.force, -1) else VibrationEffect.createWaveform(k.times, -1)) } }
}
