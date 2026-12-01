package app.tumplanner

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import app.tumplanner.data.Links
import app.tumplanner.data.WidgetFeed
import app.tumplanner.shared.model.EventKind
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.today.daysUntil

/**
 * The sessions of the coming week, grouped by day: the one running now stands out, exams are marked. Tapping a
 * session opens it in the calendar; the title opens the calendar.
 */
class ScheduleWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val feed = Widgets.feed(context)
        provideContent {
            WidgetFrame(context, R.drawable.ic_widget_event, "Schedule", Links.CALENDAR, feed) { f ->
                Sessions(context, f, Fmt.now())
            }
        }
    }

    /** A row per session, with a heading wherever the day changes. */
    private sealed interface Row {
        val key: Long

        data class Day(
            val label: String,
            override val key: Long,
        ) : Row

        data class Item(
            val session: WidgetFeed.Session,
            override val key: Long,
        ) : Row
    }

    @Composable
    private fun Sessions(
        context: Context,
        feed: WidgetFeed.Feed,
        now: Long,
    ) {
        val upcoming = feed.sessions.filter { it.end > now }
        if (upcoming.isEmpty()) {
            Empty("Nothing scheduled this week")
            return
        }
        val rows =
            buildList {
                var day: Int? = null
                upcoming.forEachIndexed { i, s ->
                    val d = daysUntil(now, s.start).coerceAtLeast(0)
                    if (d != day) {
                        day = d
                        add(Row.Day(dayLabel(d, s.start), -1L - i))
                    }
                    add(Row.Item(s, i.toLong()))
                }
            }
        LazyColumn {
            items(rows, itemId = { it.key }) { row ->
                when (row) {
                    is Row.Day ->
                        Text(
                            row.label,
                            style = WidgetText.label.copy(fontWeight = FontWeight.Bold),
                            modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    is Row.Item -> Session(context, row.session, now)
                }
            }
        }
    }

    /** One session: time, title and room; the running one on a tonal background. */
    @Composable
    private fun Session(
        context: Context,
        s: WidgetFeed.Session,
        now: Long,
    ) {
        val c = GlanceTheme.colors
        val live = now >= s.start
        val exam = s.kind == EventKind.EXAM
        val base =
            GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .clickable(Widgets.open(context, s.id?.let(Links::event)))
        Column(if (live) base.background(c.secondaryContainer).cornerRadius(12.dp).padding(8.dp) else base) {
            val time = "${Fmt.time(s.start)}–${Fmt.time(s.end)}"
            Text(
                listOfNotNull(if (live) "Now" else null, time, if (exam) "Exam" else null).joinToString(" · "),
                style =
                    WidgetText.body.copy(
                        color =
                            if (exam) {
                                c.error
                            } else if (live) {
                                c.onSecondaryContainer
                            } else {
                                c.onSurfaceVariant
                            },
                    ),
                maxLines = 1,
            )
            Text(
                listOfNotNull(s.course, s.title).joinToString(" · "),
                style = WidgetText.title.copy(color = if (live) c.onSecondaryContainer else c.onSurface),
                maxLines = 1,
            )
            s.place?.let {
                Text(it, style = WidgetText.body.copy(color = if (live) c.onSecondaryContainer else c.onSurfaceVariant), maxLines = 1)
            }
        }
    }

    private fun dayLabel(
        days: Int,
        at: Long,
    ) = when (days) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> Fmt.dayOf(at)
    }
}

class ScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScheduleWidget()
}
