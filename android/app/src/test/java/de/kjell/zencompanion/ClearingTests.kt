package de.kjell.zencompanion

import de.kjell.zencompanion.engine.Clearing
import org.junit.Assert.assertEquals
import org.junit.Test

class ClearingTests {
    private val today = Clearing(100, 150, setOf("new.example"), mapOf("old.example" to 10L, "older.example" to 5L))

    @Test
    fun ordersSurviveTheEndOfTheAppEachOnItsOwn() {
        val lastHour = Clearing(300, 350, setOf("newest.example"), tries = 2)
        assertEquals(listOf(today, lastHour), Clearing.decode(Clearing.encode(listOf(today, lastHour))))
    }

    @Test
    fun nothingWaitsWithoutAReadableOrder() {
        assertEquals(emptyList<Clearing>(), Clearing.decode(null))
        assertEquals(emptyList<Clearing>(), Clearing.decode("broken"))
    }
}
