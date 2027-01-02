package com.example.glasslauncher

/** The five ways into app/src/main/cpp/brain.cpp. Only [BrainProcess] goes through them. */
internal object BrainNative {
    /** Whether this phone and this build have it. Where llama.cpp could not be built, the library is there, but empty. */
    val here: Boolean by lazy { runCatching { System.loadLibrary("brain"); stop(0L) }.isSuccess }

    external fun open(file: Int, threads: Int, room: Int): Long
    external fun ask(at: Long, manner: ByteArray, who: IntArray, said: Array<ByteArray>, most: Int, heat: Float, seed: Int): Int
    external fun step(at: Long): ByteArray?
    external fun stop(at: Long)
    external fun close(at: Long)
}
