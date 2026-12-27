package de.kjell.zencompanion

import de.kjell.zencompanion.ui.screens.HttpsOnly
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpsOnlyTests {
    @Test
    fun downgradeIsTheSameAddressOverHttp() {
        assertEquals("http://example.com/a?b=1", HttpsOnly.downgrade("https://example.com/a?b=1"))
        assertEquals("http://example.com/a%20b?q=%C3%A4#c", HttpsOnly.downgrade("https://example.com/a%20b?q=%C3%A4#c"))
        assertEquals("http://example.com", HttpsOnly.downgrade("http://example.com"))
    }

    @Test
    fun otherAddressesHaveNoPlainVersion() {
        assertNull(HttpsOnly.downgrade("https:foo"))
        assertNull(HttpsOnly.downgrade("about:blank"))
        assertNull(HttpsOnly.downgrade("not a url"))
    }
}
