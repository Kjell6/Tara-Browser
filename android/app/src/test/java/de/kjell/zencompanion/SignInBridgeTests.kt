package de.kjell.zencompanion

import de.kjell.zencompanion.ui.screens.FxAWeb
import de.kjell.zencompanion.ui.screens.parseBridgeMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the app reads from the sign-in page; the page's side is in `scripts/mozilla-sign-in`. */
class SignInBridgeTests {
    private val fields =
        """"email":"reader@example.com","uid":"u1","sessionToken":"s1","keyFetchToken":"k1","unwrapBKey":"b1""""

    @Test
    fun theBridgesLoginIsRead() {
        val login = parseBridgeMessage("""{"command":"zencompanion:login",$fields,"znonce":"x"}""")!!
        assertEquals("reader@example.com", login.email)
        assertEquals(listOf("u1", "s1", "k1", "b1"), listOf(login.uid, login.sessionToken, login.keyFetchToken, login.unwrapBKey))
    }

    @Test
    fun mozillasOwnShapeIsReadToo() {
        assertEquals("s1", parseBridgeMessage("""{"command":"fxaccounts:login","data":{$fields}}""")?.sessionToken)
    }

    @Test
    fun anythingElseIsNoLogin() {
        assertNull(parseBridgeMessage("no json"))
        assertNull(parseBridgeMessage("""{"command":"zencompanion:unverified"}"""))
        assertNull(parseBridgeMessage("""{"command":"fxaccounts:logout","data":{$fields}}"""))
        assertNull(parseBridgeMessage("""{"command":"zencompanion:login",${fields.replace("k1", "")}}"""))
        assertNull(parseBridgeMessage("""{"command":"zencompanion:login",${fields.replace("\"b1\"", "null")}}"""))
    }

    @Test
    fun theBridgeCarriesItsSecretAndUserAgent() {
        val script = FxAWeb.bridgeJS("Firefox/140", "secret")
        assertTrue("window.__znonce = 'secret'" in script)
        assertTrue("return 'Firefox/140'" in script)
        assertFalse('$' in script)
    }
}
