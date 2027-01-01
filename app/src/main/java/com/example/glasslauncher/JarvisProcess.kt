package com.example.glasslauncher

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import com.example.glasslauncher.jarvis.Mind
import com.example.glasslauncher.jarvis.Tidings
import java.io.ByteArrayInputStream
import java.io.DataInputStream

/**
 * The place Jarvis thinks in. Android runs it apart from SKUI as an isolated process: without any of SKUI's permissions, without files, and without the internet. All that
 * goes in are his memory and some numbers, and all that comes out is his answer. SKUI binds to it for the moment of one thought and lets it go again.
 */
class JarvisProcess : Service() {
    private val door = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != THINK || reply == null) return super.onTransact(code, data, reply, flags)
            val memory = data.createByteArray()
            val tidings = data.createByteArray()
            // Null if Android does not say. Then he does not think either, but that is nobody's fault.
            val apart = runCatching { apart() }.getOrNull()
            // Anywhere else he does not even begin to think.
            val answer = if (apart == true && tidings != null) runCatching { Mind(memory).think(Tidings.load(DataInputStream(ByteArrayInputStream(tidings)))).save() }.getOrNull() else null
            reply.writeInt(if (apart == false) OPEN else if (answer == null) LOST else DONE)
            reply.writeByteArray(answer)
            return true
        }
    }

    /** Whether Android really keeps this place apart, and off the internet. */
    private fun apart(): Boolean {
        // Before Android 9 there is no question for it, but these numbers are given to isolated processes only.
        val isolated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Process.isIsolated() else Process.myUid() % 100_000 in 99_000..99_999
        return isolated && checkSelfPermission(Manifest.permission.INTERNET) != PackageManager.PERMISSION_GRANTED
    }

    override fun onBind(intent: Intent?): IBinder = door

    internal companion object {
        const val THINK = IBinder.FIRST_CALL_TRANSACTION

        /** He has thought, he could not, or this place is not apart after all. */
        const val DONE = 0
        const val LOST = 1
        const val OPEN = 2
    }
}
