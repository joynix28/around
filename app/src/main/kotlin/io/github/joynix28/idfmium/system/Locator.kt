// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import io.github.joynix28.idfmium.core.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Où l'on est. Trois sources à la fois (celle du système, le GPS, le réseau). Le réseau se tait tant que le GPS
 * répond, une position vieille ou vague n'est jamais montrée comme bonne, et un saut à l'autre bout de la ville
 * est écarté.
 */
class Locator(private val c: Context) {
    private val m = c.getSystemService(LocationManager::class.java)
    private fun has(p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val precise get() = has(Manifest.permission.ACCESS_FINE_LOCATION)
    val allowed get() = precise || has(Manifest.permission.ACCESS_COARSE_LOCATION)
    /** La position est éteinte dans les réglages du téléphone. */
    val off get() = runCatching { if (Build.VERSION.SDK_INT >= 28) !m.isLocationEnabled else !m.isProviderEnabled(LocationManager.GPS_PROVIDER) && !m.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)

    private val here_ = MutableStateFlow<Fix?>(null); /** La dernière position sûre. */ val here: StateFlow<Fix?> = here_
    fun fresh(age: Long = 180_000): Fix? = here_.value?.takeIf { System.currentTimeMillis() - it.at < age }

    private fun age(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
    private fun fix(l: Location): Fix { val a = if (l.hasAccuracy()) l.accuracy else 120f; return Fix(Pt(l.latitude, l.longitude), a, if (l.hasSpeed()) l.speed else null, System.currentTimeMillis() - age(l).coerceAtLeast(0), l.provider == LocationManager.NETWORK_PROVIDER || l.provider == "fused" && a > 60f, if (l.hasBearing() && l.hasSpeed() && l.speed > 0.8f) l.bearing else null) }

    private fun sources(): List<String> { val all = runCatching { m.getProviders(true) }.getOrDefault(emptyList()); return listOfNotNull("fused".takeIf { Build.VERSION.SDK_INT >= 31 }, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in all } }

    @SuppressLint("MissingPermission")
    private fun last(maxAge: Long): Fix? = if (!allowed) null else sources().mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.filter { age(it) < maxAge && (!it.hasAccuracy() || it.accuracy < 300) }.minByOrNull { (if (it.hasAccuracy()) it.accuracy else 300f) + age(it) / 1000f }?.let(::fix)

    /** Les positions, nettoyées. @param every millisecondes entre deux. */
    @SuppressLint("MissingPermission")
    fun follow(every: Long = 2_000, sharp: Boolean = true): Flow<Fix> = callbackFlow {
        if (!allowed) { close(); return@callbackFlow }
        val clean = Smoother(); val gate = Gate()
        fun give(f: Fix) { if (!gate.lets(f)) return; clean.push(f)?.let { here_.value = it; trySend(it) } }
        last(45_000)?.let(::give)
        val l = object : LocationListener { override fun onLocationChanged(x: Location) = give(fix(x)); override fun onProviderDisabled(p: String) {}; override fun onProviderEnabled(p: String) {}; @Deprecated("ancien Android") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {} }
        for (s in sources()) if (sharp || s != LocationManager.GPS_PROVIDER) runCatching { m.requestLocationUpdates(s, if (s == LocationManager.NETWORK_PROVIDER) maxOf(every, 6_000) else every, 0f, l, Looper.getMainLooper()) }
        awaitClose { runCatching { m.removeUpdates(l) } }
    }

    /** Une position maintenant, ou rien. Attend un peu mieux si la première est vague. */
    suspend fun now(wait: Long = 9_000): Fix? {
        if (!allowed || off) return null
        fresh(25_000)?.takeIf { it.accuracy < 60 }?.let { return it }
        var best: Fix? = fresh(60_000)
        withTimeoutOrNull(wait) { follow(1_000).first { f -> if (best == null || f.accuracy <= best!!.accuracy || f.at - best!!.at > 20_000) best = f; f.accuracy < 35 } }
        return best ?: last(600_000)?.also { here_.value = it }
    }

    /** Vers où pointe le haut du téléphone, en degrés depuis le nord. */
    fun heading(rotation: () -> Int): Flow<Float> = callbackFlow {
        val s = c.getSystemService(SensorManager::class.java); val sensor = s.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: s.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        if (sensor == null) { close(); return@callbackFlow }
        val r = FloatArray(9); val q = FloatArray(9); val o = FloatArray(3); var shown = Float.NaN; var at = 0L
        val l = object : SensorEventListener {
            override fun onAccuracyChanged(x: Sensor?, a: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                val t = SystemClock.elapsedRealtime(); if (t - at < 60) return
                runCatching { SensorManager.getRotationMatrixFromVector(r, if (e.values.size > 4) e.values.copyOf(4) else e.values) }.onFailure { return }
                // Tenu droit devant soi ou à plat : l'axe à lire n'est pas le même.
                val up = kotlin.math.abs(r[7]) > 0.75f; val (ax, ay) = when (rotation()) { 1 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X; 2 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y; 3 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X; else -> SensorManager.AXIS_X to SensorManager.AXIS_Y }
                if (up && rotation() == 0) SensorManager.remapCoordinateSystem(r, SensorManager.AXIS_X, SensorManager.AXIS_Z, q) else SensorManager.remapCoordinateSystem(r, ax, ay, q)
                SensorManager.getOrientation(q, o); var d = Math.toDegrees(o[0].toDouble()).toFloat(); here_.value?.let { d += GeomagneticField(it.pt.lat.toFloat(), it.pt.lon.toFloat(), 60f, System.currentTimeMillis()).declination }
                d = (d + 360) % 360; val turn = if (shown.isNaN()) 360f else (d - shown + 540) % 360 - 180
                if (kotlin.math.abs(turn) < 1.6f) return
                shown = if (shown.isNaN()) d else (shown + turn * 0.35f + 360) % 360; at = t; trySend(shown)
            }
        }
        s.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI); awaitClose { s.unregisterListener(l) }
    }

    companion object {
        fun place(p: Pt, name: String = tr("Ma position", "My location")) = Place(name, "", p.lat, p.lon, Kind.HERE)
        val Flow<Fix>.points get() = mapNotNull { it.pt }
    }
}
