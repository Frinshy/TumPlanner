package app.tumplanner

import app.tumplanner.ui.shell.Navigator
import app.tumplanner.ui.shell.searchSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingSearchTest {
    @Test
    fun findsSettingsByTheirWords() {
        assertEquals("Clock (12 or 24 hours)", searchSettings(listOf("12h")).single().title)
        assertEquals(Navigator.SETTINGS, searchSettings(listOf("accent")).single().page)
        assertTrue(searchSettings(listOf("pomodoro", "break")).any { it.title == "Breaks between blocks" }, "every word must match")
        assertTrue(searchSettings(listOf("xyzzy")).isEmpty())
    }
}
