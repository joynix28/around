// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.system

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.joynix28.idfmium.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Locale
import kotlin.system.exitProcess

/** Une erreur se montre et se partage. Rien n'est envoyé tout seul. */
object Crash {
    private fun file(c: Context) = File(c.filesDir, "erreur.txt")
    private var app: Context? = null

    fun text(e: Throwable): String = "IDFMium ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n\n" + StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString().take(9_000)

    fun watch(c: Context) {
        app = c; val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            android.util.Log.e("IDFMium", "Fermeture inattendue", e)
            val shown = runCatching { file(c).writeText(text(e)); c.startActivity(Intent(c, CrashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }.isSuccess
            if (shown) { Process.killProcess(Process.myPid()); exitProcess(10) } else before?.uncaughtException(t, e)
        }
    }
    /** Une erreur qui n'a rien fermé : gardée pour l'écran de diagnostic. */
    fun note(e: Throwable) { android.util.Log.w("IDFMium", "Erreur sans gravité", e); last = text(e) }
    @Volatile var last: String? = null; private set
    fun report(c: Context): String? = runCatching { file(c).readText() }.getOrNull()
    fun forget(c: Context) { file(c).delete() }
}

/** Volontairement tout simple : il doit s'ouvrir quand plus rien ne marche. */
class CrashActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); val fr = Locale.getDefault().language == "fr"; val report = Crash.report(this) ?: "?"; val d = resources.displayMetrics.density; fun dp(v: Int) = (v * d).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(64), dp(24), dp(32)); setBackgroundColor(Color.WHITE) }
        fun line(t: String, size: Float, bold: Boolean = false, color: Int = Color.rgb(12, 26, 43)) = TextView(this).apply { text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(6), 0, dp(6)) }
        fun button(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 16f; setOnClickListener { f() } }
        col.addView(line(if (fr) "IDFMium s'est arrêté" else "IDFMium stopped", 24f, true))
        col.addView(line(if (fr) "Vos lieux et vos trajets sont intacts. Ce rapport aide à corriger l'erreur ; il ne part que si vous l'envoyez." else "Your places and trips are safe. This report helps fix the error; it is only sent if you send it.", 15f))
        col.addView(button(if (fr) "Rouvrir l'application" else "Open the app again") { packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }; finish() })
        col.addView(button(if (fr) "Partager le rapport" else "Share the report") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), null)) })
        col.addView(button(if (fr) "Copier" else "Copy") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("IDFMium", report)) })
        col.addView(line(report, 11f, color = Color.rgb(70, 86, 107)).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); gravity = Gravity.START })
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.WHITE); isFillViewport = true; addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) })
    }
}
