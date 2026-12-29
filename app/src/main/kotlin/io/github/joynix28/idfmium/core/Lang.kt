// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.util.Locale

/** Français d'abord, anglais pour qui a réglé son téléphone autrement. */
object Lang {
    /** null : la langue du téléphone. */
    @Volatile var forced: String? = null
    val english: Boolean get() = (forced ?: Locale.getDefault().language) != "fr"
    val locale: Locale get() = if (english) Locale.UK else Locale.FRANCE
    val code: String get() = if (english) "en" else "fr"
}

fun tr(fr: String, en: String): String = if (Lang.english) en else fr

/** « 1 arrêt », « 3 arrêts ». */
fun count(n: Int, fr: String, en: String, frs: String = fr + "s", ens: String = en + "s"): String =
    "$n " + if (Lang.english) (if (n == 1) en else ens) else (if (n < 2) fr else frs)
