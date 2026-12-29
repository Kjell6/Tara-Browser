package de.kjell.zencompanion

import de.kjell.zencompanion.data.BrowserControlsMode
import de.kjell.zencompanion.ui.AndroidPreferencesRepository
import de.kjell.zencompanion.ui.PreferencesState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * "Controls": Standard when never chosen, Minimal after the old minimal-mode
 * switch was on, and the choice survives a restart once it is made.
 */
class ControlsModeTests {
    private val context = SettingsStoragePrefsContext()

    @Test
    fun standardWhenNeverChosen() {
        assertEquals(BrowserControlsMode.STANDARD, PreferencesState().controlsMode)
        assertEquals(BrowserControlsMode.STANDARD, repository().load().controlsMode)
    }

    @Test
    fun theChoicePersists() {
        repository().setControlsMode(BrowserControlsMode.MINIMAL)

        assertEquals("minimal", context.prefs.getString("browser_controls_mode", null))
        assertEquals(BrowserControlsMode.MINIMAL, repository().load().controlsMode)

        repository().setControlsMode(BrowserControlsMode.STANDARD)

        assertEquals("standard", context.prefs.getString("browser_controls_mode", null))
        assertEquals(BrowserControlsMode.STANDARD, repository().load().controlsMode)
    }

    @Test
    fun compactPersists() {
        repository().setControlsMode(BrowserControlsMode.COMPACT)

        assertEquals("compact", context.prefs.getString("browser_controls_mode", null))
        assertEquals(BrowserControlsMode.COMPACT, repository().load().controlsMode)
    }

    @Test
    fun oldMinimalSwitchOnBecomesMinimal() {
        context.prefs.edit().putBoolean("browser_minimal_mode", true).apply()

        assertEquals(BrowserControlsMode.MINIMAL, repository().load().controlsMode)
    }

    @Test
    fun oldMinimalSwitchOffBecomesStandard() {
        context.prefs.edit().putBoolean("browser_minimal_mode", false).apply()

        assertEquals(BrowserControlsMode.STANDARD, repository().load().controlsMode)
    }

    private fun repository() = AndroidPreferencesRepository(context)
}
