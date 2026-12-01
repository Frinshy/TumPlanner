@file:Suppress("MagicNumber") // demo data: the numbers are the content

package app.tumplanner.screenshots

import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.ConnectorSource
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.CourseSource
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskSource
import app.tumplanner.shared.model.UserFields
import app.tumplanner.shared.model.encodeSource
import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.RecordState
import app.tumplanner.shared.sync.Reg
import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.json.JsonPrimitive
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * A made-up semester for the README screenshots: three courses with a week of sessions, deadlines and recordings,
 * placed around [now] so the Today screen always has something on. Nothing here comes from a real account.
 */
class DemoData(
    private val now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()),
) {
    private val zone = now.zone
    private val today = now.toLocalDate()
    private val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private val stamp = Hlc(now.toInstant().toEpochMilli(), 0, "demo")
    private val records = mutableListOf<SyncRecord>()

    private data class Course(
        val id: String,
        val title: String,
        val short: String,
        val code: String,
        val ects: Double,
        /** Index into the app's course palette. */
        val color: Int,
        /** Recordings not watched yet (the oldest of them half watched), and their length in minutes. */
        val behind: Int,
        val recordingMin: Int,
    )

    private val algo = Course("course:IN0007", "Algorithms and Data Structures", "AD", "IN0007", 8.0, 0, behind = 4, recordingMin = 86)
    private val db = Course("course:IN0008", "Databases", "DB", "IN0008", 6.0, 3, behind = 2, recordingMin = 78)
    private val linalg = Course("course:MA0901", "Linear Algebra", "LA", "MA0901", 8.0, 6, behind = 3, recordingMin = 104)

    /** Weekly sessions: course, day, start, minutes, kind, room. */
    private val week =
        listOf(
            Session(algo, DayOfWeek.MONDAY, LocalTime.of(10, 0), 90, EventKind.LECTURE, "Interims Hörsaal 1"),
            Session(linalg, DayOfWeek.MONDAY, LocalTime.of(14, 0), 120, EventKind.LECTURE, "MW 0001"),
            Session(db, DayOfWeek.TUESDAY, LocalTime.of(14, 15), 90, EventKind.LECTURE, "MI HS 1"),
            Session(algo, DayOfWeek.WEDNESDAY, LocalTime.of(10, 0), 90, EventKind.LECTURE, "Interims Hörsaal 1"),
            Session(linalg, DayOfWeek.WEDNESDAY, LocalTime.of(16, 0), 90, EventKind.TUTORIAL, "MI 00.08.038"),
            Session(db, DayOfWeek.THURSDAY, LocalTime.of(12, 15), 90, EventKind.LECTURE, "MI HS 1"),
            Session(algo, DayOfWeek.THURSDAY, LocalTime.of(16, 0), 90, EventKind.TUTORIAL, "MI 01.06.011"),
            Session(linalg, DayOfWeek.FRIDAY, LocalTime.of(10, 0), 120, EventKind.LECTURE, "MW 0001"),
        )

    private data class Session(
        val course: Course,
        val day: DayOfWeek,
        val start: LocalTime,
        val minutes: Long,
        val kind: EventKind,
        val room: String,
    )

    private val topics =
        mapOf(
            algo to listOf("Sorting", "Heaps", "Hash Tables", "Search Trees", "AVL Trees", "Graphs", "Graph Search", "Shortest Paths"),
            db to listOf("Relational Model", "SQL Basics", "Joins", "Normal Forms", "Transactions", "Indexes", "Query Plans"),
            linalg to
                listOf(
                    "Vector Spaces",
                    "Linear Maps",
                    "Matrices",
                    "Determinants",
                    "Eigenvalues",
                    "Diagonalisation",
                    "Inner Products",
                ),
        )

    fun records(): List<SyncRecord> {
        records.clear()
        courses()
        sessions()
        exams()
        tasks()
        recordings()
        connectors()
        return records.mapIndexed { i, r -> r.copy(seq = i + 1L) }
    }

    private fun ms(t: ZonedDateTime) = t.toInstant().toEpochMilli()

    private fun at(
        day: LocalDate,
        time: LocalTime,
    ) = ZonedDateTime.of(day, time, zone)

    private fun user(vararg fields: Pair<String, Any>) =
        RecordState(
            fields.associate { (k, v) ->
                k to
                    Reg(
                        when (v) {
                            is Boolean -> JsonPrimitive(v)
                            is Number -> JsonPrimitive(v)
                            else -> JsonPrimitive(v.toString())
                        },
                        stamp,
                    )
            },
        )

    private fun courses() {
        for (c in listOf(algo, db, linalg)) {
            records +=
                SyncRecord(
                    Collections.COURSE,
                    c.id,
                    encodeSource(
                        CourseSource.serializer(),
                        CourseSource(Source.TUMONLINE, c.title, c.short, c.code, "WS 26/27", c.ects),
                    ),
                    user(UserFields.COLOR to c.color, UserFields.SHORT to c.short),
                )
        }
    }

    private fun event(
        id: String,
        course: Course,
        start: ZonedDateTime,
        end: ZonedDateTime,
        kind: EventKind,
        room: String,
    ) {
        records +=
            SyncRecord(
                Collections.EVENT,
                id,
                encodeSource(
                    EventSource.serializer(),
                    EventSource(
                        origin = Source.TUMONLINE,
                        title = course.title,
                        start = ms(start),
                        end = ms(end),
                        kind = kind,
                        location = room,
                        courseId = course.id,
                        courseName = course.title,
                        courseCode = course.code,
                    ),
                ),
            )
    }

    /** This week and next from the weekly plan, except today, which gets a session now and one after it. */
    private fun sessions() {
        for (weekOffset in 0L..1L) {
            for ((i, s) in week.withIndex()) {
                val day = monday.plusWeeks(weekOffset).with(TemporalAdjusters.nextOrSame(s.day))
                if (day == today) continue
                val start = at(day, s.start)
                event("event:w$weekOffset-$i", s.course, start, start.plusMinutes(s.minutes), s.kind, s.room)
            }
        }
        val nowStart = now.truncatedTo(ChronoUnit.HOURS).minusMinutes(30)
        event("event:now", db, nowStart, nowStart.plusMinutes(90), EventKind.LECTURE, "MI HS 1")
        val next = nowStart.plusMinutes(120)
        event("event:next", algo, next, next.plusMinutes(90), EventKind.TUTORIAL, "MI 01.06.011")
    }

    private fun exams() {
        val ad = at(today.plusDays(16), LocalTime.of(13, 30))
        event("event:exam-ad", algo, ad, ad.plusMinutes(150), EventKind.EXAM, "MW 2001")
        val la = at(today.plusDays(23), LocalTime.of(9, 0))
        event("event:exam-la", linalg, la, la.plusMinutes(120), EventKind.EXAM, "Interims Hörsaal 1")
    }

    private fun task(
        id: String,
        origin: Source,
        title: String,
        course: Course,
        due: ZonedDateTime,
        vararg fields: Pair<String, Any>,
    ) {
        records +=
            SyncRecord(
                Collections.TASK,
                id,
                encodeSource(
                    TaskSource.serializer(),
                    TaskSource(origin, title, ms(due), course.id, course.title),
                ),
                user(*fields),
            )
    }

    private fun tasks() {
        val end = LocalTime.of(23, 59)
        task("artemis:1", Source.ARTEMIS, "Sheet 7: Hash Tables", algo, at(today, end), UserFields.ESTIMATE_MIN to 120)
        task("artemis:2", Source.ARTEMIS, "Sheet 6: Normal Forms", db, at(today.plusDays(1), end), UserFields.PRIORITY to 1)
        task("moodle:1", Source.MOODLE, "Homework 6: Eigenvalues", linalg, at(today.plusDays(3), LocalTime.NOON))
        task("moodle:2", Source.MOODLE, "Quiz 5", db, at(today.plusDays(4), LocalTime.of(18, 0)))
        task("artemis:3", Source.ARTEMIS, "Sheet 8: Graph Search", algo, at(today.plusDays(7), end))
        task("artemis:4", Source.ARTEMIS, "Sheet 6: Heaps", algo, at(today.minusDays(7), end), UserFields.DONE to true)
        task("artemis:5", Source.ARTEMIS, "Sheet 5: Joins", db, at(today.minusDays(6), end), UserFields.DONE to true)
        // An own task: no source part, everything in user fields.
        records +=
            SyncRecord(
                Collections.TASK,
                "own:1",
                null,
                user(
                    UserFields.TITLE to "Summarise trees for the exam",
                    UserFields.DUE to ms(at(today.plusDays(5), LocalTime.of(20, 0))),
                    UserFields.COURSE_ID to algo.id,
                    UserFields.ESTIMATE_MIN to 90,
                ),
            )
    }

    /** One recording per past lecture of the last weeks; older ones watched, the latest few not yet. */
    private fun recordings() {
        for ((course, names) in topics) {
            val lectures = week.filter { it.course == course && it.kind == EventKind.LECTURE }
            val dates =
                (0L..5L)
                    .flatMap { w -> lectures.map { s -> at(monday.minusWeeks(w).with(TemporalAdjusters.nextOrSame(s.day)), s.start) } }
                    .filter { it.isBefore(now) }
                    .sorted()
                    .takeLast(names.size)
            for ((i, start) in dates.withIndex()) {
                val left = dates.size - i
                val progress =
                    when {
                        left > course.behind -> 1.0
                        left == course.behind -> 0.4
                        else -> 0.0
                    }
                records +=
                    SyncRecord(
                        Collections.LECTURE,
                        "tumlive:${course.code}-${i + 1}",
                        encodeSource(
                            LectureSource.serializer(),
                            LectureSource(
                                origin = Source.TUMLIVE,
                                title = names[i],
                                start = ms(start),
                                end = ms(start.plusMinutes(90)),
                                durationSec = course.recordingMin * 60,
                                progress = progress,
                                watched = progress >= 1.0,
                                courseName = course.title,
                                courseId = course.id,
                                // TUM Live's /w/<course>/<stream> shape, which makes it playable; never fetched here.
                                url = "https://tumlive.example.com/w/${course.short.lowercase()}/${i + 1}",
                            ),
                        ),
                    )
            }
        }
    }

    private fun connectors() {
        for (s in listOf(Source.TUMONLINE, Source.MOODLE, Source.ARTEMIS, Source.TUMLIVE)) {
            records +=
                SyncRecord(
                    Collections.CONNECTOR,
                    s.name,
                    encodeSource(
                        ConnectorSource.serializer(),
                        ConnectorSource(s, ConnectorState.OK, ms(now.minusMinutes(12))),
                    ),
                )
        }
    }
}
