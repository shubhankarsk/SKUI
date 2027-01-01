package com.example.glasslauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Roughly where the phone is, for the weather. Nothing here runs unless its owner has switched Use My Location on, and then only while SKUI itself is on the screen, at most
 * every twenty minutes. What Android knows already is taken first, so that nothing has to be measured. SKUI asks for the approximate location only, rounds it to a tenth of a
 * degree, about ten kilometres, and keeps just the last one.
 */
internal object Whereabouts {
    const val PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

    /** Rounded. [name] is the town as Android calls it. */
    class Spot(val lat: Double, val lon: Double, val name: String)

    private const val EVERY = 20 * 60_000L
    private const val FRESH = 60 * 60_000L

    /** Nearer than this it is the same place, in kilometres. */
    private const val SAME = 6.0
    private var lookedAt = -EVERY

    private fun store(context: Context) = context.applicationContext.getSharedPreferences("skui_place", Context.MODE_PRIVATE)

    @Volatile
    private var spot: Spot? = null

    fun init(context: Context) {
        if (spot != null) return
        val kept = store(context)
        val name = kept.getString("name", null) ?: return
        spot = Spot(kept.getFloat("lat", 0f).toDouble(), kept.getFloat("lon", 0f).toDouble(), name)
    }

    fun allowed(context: Context): Boolean = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** The place that [city] stands for, if that is where the phone is. Every other city is looked up by its name. */
    fun at(city: String): Spot? = spot?.takeIf { LauncherState.prefs.skyHere && it.name == city }

    /** Switched off, the last town stays as the city one has chosen, and where it lies is forgotten. */
    fun forget(context: Context) {
        spot = null
        lookedAt = -EVERY
        store(context).edit().clear().apply()
    }

    /** Looks where the phone is, if that is wanted and due, or [now]. */
    suspend fun look(context: Context, now: Boolean = false) {
        val prefs = LauncherState.prefs
        if (!prefs.skyHere || !prefs.siriWeb || !allowed(context)) return
        val time = SystemClock.elapsedRealtime()
        if (!now && time - lookedAt < EVERY) return
        lookedAt = time
        Trace.note(Trace.Kind.Place, "Weather")
        val found = withContext(Dispatchers.IO) { find(context) } ?: return
        val before = spot
        if (before != null && prefs.siriCity == before.name && apart(before.lat, before.lon, found.latitude, found.longitude) < SAME) return
        val name = withContext(Dispatchers.IO) { nameOf(context, found) } ?: "My Location"
        val next = Spot(rough(found.latitude), rough(found.longitude), name)
        spot = next
        store(context).edit().putFloat("lat", next.lat.toFloat()).putFloat("lon", next.lon.toFloat()).putString("name", name).apply()
        Skies.forget(name)
        if (LauncherState.prefs.siriCity != name) LauncherState.update(LauncherState.prefs.copy(siriCity = name))
        Skies.again()
    }

    internal fun rough(x: Double): Double = (x * 10).roundToInt() / 10.0

    /** How far two places are apart, in kilometres. Near enough for short ways. */
    internal fun apart(lat: Double, lon: Double, lat2: Double, lon2: Double): Double {
        val across = abs(lon - lon2).let { minOf(it, 360 - it) }
        return hypot((lat - lat2) * 111.2, across * 111.2 * cos(Math.toRadians((lat + lat2) / 2)))
    }

    @SuppressLint("MissingPermission")
    private suspend fun find(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val there = runCatching { manager.allProviders }.getOrDefault(emptyList())
        val last = there.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < FRESH) return last
        val by = listOf("fused", LocationManager.NETWORK_PROVIDER).firstOrNull { it in there && runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (by == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return last
        return withTimeoutOrNull(12_000L) {
            suspendCancellableCoroutine<Location?> { wait ->
                val stop = CancellationSignal()
                wait.invokeOnCancellation { stop.cancel() }
                runCatching { manager.getCurrentLocation(by, stop, context.mainExecutor) { if (wait.isActive) wait.resume(it) } }.onFailure { if (wait.isActive) wait.resume(null) }
            }
        } ?: last
    }

    /** The name of the town, from Android's own service for that. */
    private fun nameOf(context: Context, at: Location): String? = runCatching {
        @Suppress("DEPRECATION")
        val found = Geocoder(context, Locale.ENGLISH).getFromLocation(at.latitude, at.longitude, 1)?.firstOrNull()
        listOf(found?.locality, found?.subAdminArea, found?.adminArea).firstOrNull { !it.isNullOrBlank() }
    }.getOrNull()
}
