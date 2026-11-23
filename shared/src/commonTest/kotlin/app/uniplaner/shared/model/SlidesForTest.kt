package app.uniplaner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class SlidesForTest {
    private val day = 86_400_000L

    private fun unit(
        id: Long,
        lecture: Long,
        start: Long,
        kind: UnitSource.Kind = UnitSource.Kind.SLIDES,
        course: String? = "course:CIT123001",
    ) = UnitView(
        "artemis-unit:$id",
        UnitSource(
            Source.ARTEMIS,
            "Woche $lecture",
            kind,
            lecture,
            id,
            "Woche $lecture",
            lectureStart = start,
            lectureEnd = start + 7 * day - 1,
            file = kind == UnitSource.Kind.SLIDES,
        ),
        completed = false,
        courseId = course,
    )

    private val units =
        listOf(
            unit(1, 1, 0),
            unit(2, 2, 7 * day),
            unit(3, 2, 7 * day, UnitSource.Kind.TEXT),
            unit(4, 3, 21 * day),
            unit(5, 9, 7 * day, course = "course:IN0015"),
        )

    @Test
    fun theWeekOfTheRecordingWins() {
        assertEquals(listOf(2L), units.slidesFor("course:CIT123001", 8 * day).map { it.source.unitId }, "text units are not slides")
    }

    @Test
    fun aGapFallsBackToTheLatestEarlierLecture() {
        assertEquals(listOf(2L), units.slidesFor("course:CIT123001", 15 * day).map { it.source.unitId })
    }

    @Test
    fun nothingForAnotherCourseOrBeforeTheFirstLecture() {
        assertEquals(emptyList(), units.slidesFor("course:IN0004", 8 * day))
        assertEquals(emptyList(), units.slidesFor("course:CIT123001", -day))
        assertEquals(emptyList(), units.slidesFor(null, 8 * day))
    }
}
