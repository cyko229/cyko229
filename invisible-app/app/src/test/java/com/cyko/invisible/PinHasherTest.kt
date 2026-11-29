package com.cyko.invisible

import com.cyko.invisible.core.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {
    private val fast = 1_000 // keep the test quick; production uses PinHasher.ITERATIONS

    @Test fun rightCodeVerifies() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("2468", salt, fast)
        assertTrue(PinHasher.verify("2468", salt, h, fast))
    }

    @Test fun wrongCodeOrSaltFails() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("2468", salt, fast)
        assertFalse(PinHasher.verify("2469", salt, h, fast))
        assertFalse(PinHasher.verify("2468", PinHasher.newSalt(), h, fast))
    }

    @Test fun saltsDiffer() {
        assertFalse(PinHasher.newSalt().contentEquals(PinHasher.newSalt()))
    }

    @Test fun pinFormat() {
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("123456789012"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("1234567890123"))
        assertFalse(PinHasher.isValidPin("12a4"))
    }

    @Test fun lockoutGrowsAndCaps() {
        assertEquals(0, PinHasher.lockoutMillis(4))
        assertEquals(30_000, PinHasher.lockoutMillis(5))
        assertEquals(60_000, PinHasher.lockoutMillis(6))
        assertEquals(3_600_000, PinHasher.lockoutMillis(50))
    }
}
