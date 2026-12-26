package de.kjell.zencompanion

import de.kjell.zencompanion.engine.Clearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClearingTests {
    private val today = Clearing(100, 150, setOf("new.example"), mapOf("old.example" to 10L, "older.example" to 5L))

    @Test
    fun anOrderSurvivesTheEndOfTheApp() {
        assertEquals(today, Clearing.decode(today.encode()))
        assertNull(Clearing.decode(null))
        assertNull(Clearing.decode("broken"))
    }

    @Test
    fun twoOrdersBecomeOneThatCoversBoth() {
        val lastHour = Clearing(140, 200, setOf("newest.example"), mapOf("old.example" to 20L))
        assertEquals(
            Clearing(100, 200, setOf("new.example", "newest.example"), today.oldSites),
            lastHour.after(today),
        )
        assertEquals(0, lastHour.after(Clearing(0, 150)).since)
        assertEquals(today, today.after(null))
    }
}
