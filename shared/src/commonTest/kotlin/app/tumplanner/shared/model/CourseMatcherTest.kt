package app.tumplanner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CourseMatcherTest {
    // The three courses from the real TUMonline calendar of the Phase 0 spike.
    private val courses =
        listOf(
            CourseMatcher.Course("course:IN0015", "Diskrete Strukturen", "IN0015"),
            CourseMatcher.Course("course:IN0004", "Einführung in die Rechnerarchitektur", "IN0004"),
            CourseMatcher.Course("course:CIT123001", "Einführung in die Informatik und das Programmieren", "CIT123001"),
        )

    private fun match(
        name: String?,
        code: String? = null,
    ) = CourseMatcher.match(courses, code, name)

    @Test
    fun codesWinAndAppearInsideNames() {
        assertEquals("course:IN0004", match(null, "IN0004"))
        assertEquals("course:IN0015", match("IN0015 Diskrete Strukturen (WiSe 2026/27)"))
    }

    @Test
    fun moodleShortNamesByAcronym() {
        assertEquals("course:IN0015", match("DS 26/27"), "real Moodle category from the spike")
        assertEquals("course:CIT123001", match("EIDI 26/27"))
        assertEquals("course:CIT123001", match("EIP"))
    }

    @Test
    fun realArtemisAndTumLiveNames() {
        // As the live servers spelled them on 2026-11-23.
        assertEquals("course:CIT123001", match("Einführung in die Informatik und Programmierung 2026/27"))
        assertEquals("course:IN0004", match("Einführung in die Rechnerarchitektur (WS26/27)"))
        assertEquals("course:IN0015", match("Diskrete Strukturen (IN0015)"))
    }

    @Test
    fun examsAndLongNamesByName() {
        assertEquals("course:CIT123001", match("Einführung in die Informatik und das Programmieren"))
        assertEquals("course:IN0004", match("Rechnerarchitektur WiSe 26/27"))
        assertEquals("course:IN0015", match("Diskrete Strukturen - Zentralübung"))
    }

    @Test
    fun shortNames() {
        assertEquals(listOf("DS", "ER", "EIP"), courses.map { CourseMatcher.shortName(it.title) })
        assertEquals("Analysis", CourseMatcher.shortName("Analysis"))
    }

    @Test
    fun ambiguousOrUnknownStaysUnmatched() {
        assertNull(match("Einführung"), "two courses start with Einführung")
        assertNull(match("Analysis für Informatik"))
        assertNull(match("XY 26/27"))
        assertNull(match(""))
    }
}
