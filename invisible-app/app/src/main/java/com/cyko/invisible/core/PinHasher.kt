package com.cyko.invisible.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PBKDF2-HMAC-SHA256 hashing of the vault code. Pure JVM so it is unit-tested. */
object PinHasher {
    const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hash(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun verify(pin: String, salt: ByteArray, expected: ByteArray, iterations: Int = ITERATIONS): Boolean =
        MessageDigest.isEqual(hash(pin, salt, iterations), expected)

    /** A code is 4 to 12 digits. */
    fun isValidPin(pin: String): Boolean = pin.length in 4..12 && pin.all { it in '0'..'9' }

    /**
     * Brute-force throttle: the first 4 wrong codes are free, then the wait
     * doubles from 30 s, capped at 1 h.
     */
    fun lockoutMillis(failures: Int): Long {
        if (failures < 5) return 0
        val steps = (failures - 5).coerceAtMost(7)
        return (30_000L shl steps).coerceAtMost(3_600_000L)
    }
}
