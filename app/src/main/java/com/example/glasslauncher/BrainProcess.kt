package com.example.glasslauncher

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * The place of Jarvis's language model. Like [JarvisProcess] it is an isolated process, in which Android gives SKUI no permissions, no files and no internet. The model comes
 * in as a file that is open already and can only be read, questions come in as words, and words are all that goes out. When nobody is bound to it any more it ends, and
 * everything it had in memory with it.
 */
class BrainProcess : Service() {
    private val worker = Executors.newSingleThreadExecutor { work -> Thread(work, "Brain") }
    @Volatile private var at = 0L
    @Volatile private var state = EMPTY
    /** What it has said to the last question. */
    private val said = ByteArrayOutputStream()
    private var turn = 0

    private val door = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (reply == null) return super.onTransact(code, data, reply, flags)
            when (code) {
                OPEN -> {
                    val file = if (data.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(data) else null
                    val threads = data.readInt()
                    // Anywhere else it is not even opened.
                    val apart = runCatching { apart() }.getOrDefault(false)
                    if (file == null || !apart || state != EMPTY) {
                        runCatching { file?.close() }
                        reply.writeInt(if (apart) state else LOST)
                        return true
                    }
                    state = OPENING
                    worker.execute { open(file, threads) }
                    reply.writeInt(state)
                }
                ASK -> {
                    val manner = data.createByteArray()
                    val who = data.createIntArray()
                    val words = Array(who?.size ?: 0) { data.createByteArray() ?: ByteArray(0) }
                    val most = data.readInt()
                    val heat = data.readFloat()
                    BrainNative.takeIf { at != 0L }?.stop(at)
                    val mine = ++turn
                    state = READING
                    synchronized(said) { said.reset() }
                    worker.execute { if (mine == turn) answer(mine, manner ?: ByteArray(0), who ?: IntArray(0), words, most.coerceIn(1, 800), heat) }
                    reply.writeInt(state)
                }
                READ -> {
                    reply.writeInt(state)
                    reply.writeByteArray(synchronized(said) { said.toByteArray() })
                }
                STOP -> {
                    turn++
                    if (at != 0L) BrainNative.stop(at)
                    if (state == READING || state == SAYING) state = READY
                    reply.writeInt(state)
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    private fun open(file: ParcelFileDescriptor, threads: Int) {
        // What is on the screen goes before it. The threads that the model starts inherit this.
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 4 * Process.THREAD_PRIORITY_LESS_FAVORABLE)
        at = if (BrainNative.here) runCatching { BrainNative.open(file.fd, threads.coerceIn(1, 4), ROOM) }.getOrDefault(0L) else 0L
        runCatching { file.close() }
        state = if (at == 0L) LOST else READY
    }

    private fun answer(mine: Int, manner: ByteArray, who: IntArray, words: Array<ByteArray>, most: Int, heat: Float) {
        if (at == 0L || BrainNative.ask(at, manner, who, words, most, heat, (System.nanoTime() and 0x7fffffff).toInt()) < 0) {
            if (mine == turn) state = if (at == 0L) LOST else FULL
            return
        }
        while (mine == turn) {
            val piece = BrainNative.step(at) ?: break
            if (piece.isEmpty() || mine != turn) continue
            synchronized(said) { said.write(piece) }
            state = SAYING
        }
        if (mine == turn) state = DONE
    }

    /** Whether Android really keeps this place apart, and off the internet. */
    private fun apart(): Boolean {
        val isolated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Process.isIsolated() else Process.myUid() % 100_000 in 99_000..99_999
        return isolated && checkSelfPermission(Manifest.permission.INTERNET) != PackageManager.PERMISSION_GRANTED
    }

    override fun onBind(intent: Intent?): IBinder = door

    override fun onUnbind(intent: Intent?): Boolean {
        turn++
        if (at != 0L) BrainNative.stop(at)
        // Nothing of it is worth keeping, and its memory is wanted elsewhere.
        Process.killProcess(Process.myPid())
        return false
    }

    internal companion object {
        const val OPEN = IBinder.FIRST_CALL_TRANSACTION
        const val ASK = IBinder.FIRST_CALL_TRANSACTION + 1
        const val READ = IBinder.FIRST_CALL_TRANSACTION + 2
        const val STOP = IBinder.FIRST_CALL_TRANSACTION + 3

        /** How it is: nothing in it, being opened, ready, reading the question, saying something, finished, too much to read, or not to be had here. */
        const val EMPTY = 0
        const val OPENING = 1
        const val READY = 2
        const val READING = 3
        const val SAYING = 4
        const val DONE = 5
        const val FULL = 6
        const val LOST = 7

        /** How many pieces of words it can have in mind at a time, the question and the answer together. */
        const val ROOM = 2048
    }
}
