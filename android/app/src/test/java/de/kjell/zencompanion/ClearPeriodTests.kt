package de.kjell.zencompanion

import de.kjell.zencompanion.ui.sheets.ClearPeriod
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClearPeriodTests {
    // The morning after the clocks went forward, when yesterday had 23 hours.
    private val now = ZonedDateTime.parse("2026-03-30T00:30:00+02:00[Europe/Berlin]")

    private fun assertStart(expected: String, period: ClearPeriod) =
        assertEquals(ZonedDateTime.parse(expected).toInstant().toEpochMilli(), period.since(now))

    @Test
    fun periodsStartWhereTheReaderExpects() {
        assertStart("2026-03-29T23:30:00+02:00", ClearPeriod.HOUR)
        assertStart("2026-03-30T00:00:00+02:00", ClearPeriod.TODAY)
        assertStart("2026-03-29T00:00:00+01:00", ClearPeriod.YESTERDAY)
        assertStart("2026-03-23T00:30:00+01:00", ClearPeriod.WEEK)
        assertNull(ClearPeriod.ALL.since(now))
    }
}
