package com.example.glasslauncher

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Backups that only their password opens: AES-256 in GCM mode, which also notices any change to the file, with a key drawn from the password by PBKDF2 and a
 * salt of its own for every file. All of it is Android's own cryptography. Slow on purpose, so not for the main thread.
 */
internal object Vault {
    const val SHORTEST = 8
    private const val ROUNDS = 600_000
    private const val MOST = 5_000_000
    /** Larger than any backup of SKUI's. */
    const val LARGEST = 4 * 1024 * 1024

    private fun key(password: CharArray, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, rounds, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun text(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun bytes(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)

    /** Everything about the file that is not secret, which GCM protects against changes as well. */
    private fun label(rounds: Int) = "skui backup 2 $rounds".toByteArray()

    fun seal(plain: String, password: CharArray, rounds: Int = ROUNDS): String {
        val random = SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val start = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, rounds), GCMParameterSpec(128, start))
        cipher.updateAAD(label(rounds))
        return JSONObject().put("skui", 2).put("rounds", rounds).put("salt", text(salt)).put("start", text(start)).put("sealed", text(cipher.doFinal(plain.toByteArray()))).toString()
    }

    fun isSealed(file: String): Boolean = runCatching { JSONObject(file).optInt("skui") == 2 }.getOrDefault(false)

    /** What is in [file], or null when the password is wrong or the file has been changed. Nobody can tell which. */
    fun open(file: String, password: CharArray): String? = runCatching {
        val all = JSONObject(file)
        val rounds = all.getInt("rounds")
        // A made-up file must not keep the phone busy for hours, or make its key easy to guess.
        require(rounds in 1..MOST)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, bytes(all.getString("salt")), rounds), GCMParameterSpec(128, bytes(all.getString("start"))))
        cipher.updateAAD(label(rounds))
        String(cipher.doFinal(bytes(all.getString("sealed"))))
    }.getOrNull()

    /** What is wrong with a password for a new backup, or null when it will do. */
    fun fault(password: String, again: String): String? = when {
        password.length < SHORTEST -> "Use at least $SHORTEST characters."
        password.toSet().size < 4 -> "That one is too easy to guess."
        password != again -> "The two are not the same."
        else -> null
    }
}
