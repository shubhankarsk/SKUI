package com.example.glasslauncher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** How full earbuds are. Android tells only apps that may see nearby devices, which SKUI asks for where it is needed. */
internal object Earbuds {
    const val PERMISSION = "android.permission.BLUETOOTH_CONNECT"

    /** Earbuds or a headset that sound goes to now. [level] is -1 if they do not tell it, and [barred] says that SKUI may not ask them. */
    class Worn(val name: String, val level: Int, val barred: Boolean)

    /** What Samsung's own app for earbuds has last written in its notification, or -1. */
    @Volatile
    private var written = -1

    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun worn(context: Context): Worn? {
        val out = runCatching { context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET } ?: return null
        val name = out.productName?.toString().orEmpty().ifBlank { "Earbuds" }
        val level = battery(context, name)
        return Worn(name, level, level < 0 && !allowed(context))
    }

    /** From 0 to 100, or -1 when the earbuds, the phone or its owner do not say. */
    @SuppressLint("MissingPermission")
    fun battery(context: Context, name: String): Int {
        val told = if (!allowed(context)) -1 else runCatching {
            val paired = context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            // Android calls the sound output by the name its owner gave it, but not every phone keeps the two alike. With Bluetooth LE there is one device for each ear.
            val (same, others) = paired.partition { it.name == name || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && it.alias == name }
            val alike = others.filter { one -> akin(one.name, name) && linked(one) }
            (same.map { level(it) }.filter { it >= 0 }.ifEmpty { alike.map { level(it) }.filter { it >= 0 } }).minOrNull() ?: -1
        }.getOrDefault(-1)
        return if (told >= 0) told else written
    }

    /** Android has this method but leaves it out of its published list, so it may be missing one day. */
    private fun level(device: BluetoothDevice): Int =
        (runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int }.getOrNull() ?: -1).takeIf { it in 0..100 } ?: -1

    private fun linked(device: BluetoothDevice): Boolean = runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as? Boolean }.getOrNull() == true

    /** "Galaxy Buds4 Pro (5E2A)" and "LE-Galaxy Buds4 Pro" are the same pair. */
    internal fun akin(one: String?, other: String): Boolean {
        fun plain(x: String) = x.lowercase().replace(Regex("""\([^)]*\)|^le[-_ ]|[^\p{L}\p{N}]"""), "")
        val a = plain(one.orEmpty())
        val b = plain(other)
        return a.length > 3 && b.length > 3 && (a in b || b in a)
    }

    /** Takes what Samsung's app has written about the earbuds, or nothing once its notification has gone. */
    fun hear(words: String) {
        written = levelIn(words)
    }

    /** The emptier of the two ears in [words] such as "L 85%  R 80%  Case 60%", or -1. The case does not count. */
    internal fun levelIn(words: String): Int = Regex("""(\p{L}*)\W{0,4}(\d{1,3}) ?%""").findAll(words)
        .filter { it.groupValues[1].lowercase() !in setOf("case", "cradle", "charger") }.mapNotNull { it.groupValues[2].toIntOrNull() }.filter { it in 0..100 }.minOrNull() ?: -1
}
