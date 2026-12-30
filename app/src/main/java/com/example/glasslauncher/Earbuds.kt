package com.example.glasslauncher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** How full earbuds are. Android tells only apps that may see nearby devices, which is asked for in SKUI Settings. */
internal object Earbuds {
    const val PERMISSION = "android.permission.BLUETOOTH_CONNECT"

    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** From 0 to 100, or -1 when the earbuds, the phone or its owner do not say. */
    @SuppressLint("MissingPermission")
    fun battery(context: Context, name: String): Int {
        if (!allowed(context)) return -1
        return runCatching {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return -1
            // Android calls the sound output by the name its owner gave it.
            val device = adapter.bondedDevices.firstOrNull { it.name == name || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && it.alias == name) } ?: return -1
            // Android has this method but leaves it out of its published list, so it may be missing one day.
            BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int ?: -1
        }.getOrDefault(-1).takeIf { it in 0..100 } ?: -1
    }
}
