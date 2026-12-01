package app.tumplanner.screenshots

import app.tumplanner.data.AppModel
import app.tumplanner.data.Links
import app.tumplanner.shared.model.CalendarPrefs
import app.tumplanner.shared.model.TodayPrefs
import java.io.File

/**
 * Renders the settings screens and what they change, from [DemoData], for a look before a release: not for the
 * README. Phone pages are very tall, so a whole page fits in one image. Run with `./gradlew :composeApp:reviewShots`;
 * the images land in `composeApp/build/review-shots`.
 */
fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "build/review-shots").apply { mkdirs() }
    val records = DemoData().records()
    val model = AppModel(demoBlobs(), SERVER, "demo", SERVER, httpEngine = fakeServer(records))
    for ((prefix, w, h, density) in listOf(Shot("phone-", 720, 7000, 1.75f), Shot("desktop-", 1800, 1125, 1.25f))) {
        Renderer(model, w, h, density, scrollbars = prefix == "desktop-").use { r ->
            fun shot(name: String) {
                // The app goes where a link says on a later frame; wait for that before the picture.
                r.settle { model.link.value == null }
                r.save(File(out, "$prefix$name.png"))
            }
            r.settle { model.tasks.value.isNotEmpty() }
            model.openLink(Links.SETTINGS)
            shot("settings")
            model.openLink(Links.CUSTOMIZE)
            shot("customize")
            // Everything switched on that shows more rows, and the formats changed.
            model.setPrefs {
                it.copy(
                    timer = it.timer.copy(pomodoro = true, autoContinue = true, presets = listOf(25, 45, 90)),
                    tasks = it.tasks.copy(hideDoneAfterDays = 30, estimates = listOf(10, 15, 30, 45, 60, 90, 120, 240)),
                    calendar = it.calendar.copy(hour12 = true, weekStart = 7, weekends = false, view = CalendarPrefs.WEEK),
                    today =
                        it.today.copy(
                            order =
                                listOf(
                                    TodayPrefs.DEADLINES,
                                    TodayPrefs.NOW,
                                    TodayPrefs.CATCH_UP,
                                    TodayPrefs.SCHEDULE,
                                    TodayPrefs.EXAMS,
                                    TodayPrefs.STATS,
                                ),
                            hidden = setOf(TodayPrefs.STATS),
                        ),
                )
            }
            shot("customize-changed")
            model.tasks.value
                .firstOrNull { !it.done && it.due != null }
                ?.let { t ->
                    model.openLink(Links.task(t.id))
                    shot("task-details")
                }
            model.openLink(Links.CALENDAR)
            shot("calendar-12h-sunday")
            model.openLink(Links.TODAY)
            shot("today-reordered")
            // Two entries for the list: one now, and the bell counts them.
            model.testNotification()
            r.settle { model.notices.value.isNotEmpty() }
            shot("bell")
            model.openLink(Links.NOTIFICATIONS)
            shot("notifications")
            // Last: nothing closes the sheet again.
            model.openLink(Links.TIMER)
            shot("timer")
            model.resetPrefs()
            shot("after-reset")
        }
    }
    println("Review shots written to ${out.path}")
    kotlin.system.exitProcess(0)
}

private data class Shot(
    val prefix: String,
    val width: Int,
    val height: Int,
    val density: Float,
)
