// SPDX-License-Identifier: MIT
package io.github.joynix28.around.data

import kotlinx.serialization.Serializable

/** Une version publiée. @param file son fichier, sur la page de la version ; @param mark son empreinte SHA-256. */
@Serializable
data class Release(val version: String, val file: String, val mark: String) {
    companion object {
        private val line = Regex("([0-9a-f]{64})\\s+\\*?([\\w.-]+?-(\\d+(?:\\.\\d+)+)\\.apk)")
        /** « 2ef1…  around-1.7.0.apk » : ce que publie chaque version, à côté de son fichier. S'il y en a plusieurs, la plus récente. */
        fun read(text: String): Release? = line.findAll(text).map { Release(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }.reduceOrNull { a, b -> if (newer(b.version, a.version)) b else a }

        fun newer(a: String, b: String): Boolean { val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }; for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }; return false }
    }
}

/** Ce qui change dans une version, point par point. @param points avec leur profondeur, et leurs passages importants entre ** **. */
class Change(val version: String, val points: List<Pair<Int, String>>) {
    companion object {
        private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)"); private val thin = Regex("(?<!\\*)\\*(?!\\*)([^*]+)(?<!\\*)\\*(?!\\*)")
        /** Les versions plus récentes que [since], la dernière d'abord, sans dépasser [upTo] : une version écrite mais pas encore sortie n'est pas annoncée. À défaut, celle de [since], ou la dernière écrite. */
        fun read(text: String, since: String, upTo: String? = null): List<Change> { val all = ArrayList<Change>(); var v = ""; var l = ArrayList<Pair<Int, String>>()
            fun close() { if (v.isNotEmpty() && l.isNotEmpty()) all += Change(v, l); l = ArrayList() }
            for (raw in text.lineSequence()) { val t = raw.trimEnd(); if (t.startsWith("## ")) { close(); v = t.drop(3).trim(); continue }; if (v.isEmpty() || t.isBlank()) continue
                val s = t.trimStart(); val say = s.removePrefix("- ").replace(link, "$1").replace(thin, "« $1 »").replace("`", ""); if (s.startsWith("- ") || l.isEmpty()) l += (t.length - s.length) / 2 to say else l[l.lastIndex] = l.last().let { it.first to it.second + " " + say } }
            close(); return all.filter { Release.newer(it.version, since) && (upTo == null || !Release.newer(it.version, upTo)) }.ifEmpty { all.filter { it.version == since } }.ifEmpty { all.take(1) } }
    }
}
