package app.tumplanner

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.tumplanner.data.Links
import app.tumplanner.data.WidgetFeed
import app.tumplanner.ui.Fmt

/**
 * Home-screen widget: the session running now or next, with its time and room, and the nearest deadlines. It reads
 * the [WidgetFeed] the app writes after every refresh, so it works with the app closed and offline; "now" and
 * "next" are worked out when it draws. Tapping the session or a deadline opens it, anywhere else opens the app.
 * Colours follow the wallpaper on Android 12+.
 */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val feed = Widgets.feed(context)
        provideContent { GlanceTheme { Content(context, feed, Fmt.now()) } }
    }

    @Composable
    private fun Content(
        context: Context,
        feed: WidgetFeed.Feed?,
        now: Long,
    ) {
        val c = GlanceTheme.colors
        val title = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        val body = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp)
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(c.widgetBackground)
                .cornerRadius(24.dp)
                .padding(16.dp)
                .clickable(Widgets.open(context, null)),
        ) {
            if (feed == null) {
                Text("TumPlanner", style = title)
                Text("Open the app to sign in and sync.", style = body)
                return@Column
            }
            NextSession(context, feed.sessions.firstOrNull { it.end > now }, now)
            Deadlines(context, feed.deadlines.take(MAX_DEADLINES), now)
        }
    }

    /** The session running now or the next one, with time and room. */
    @Composable
    private fun NextSession(
        context: Context,
        session: WidgetFeed.Session?,
        now: Long,
    ) {
        val c = GlanceTheme.colors
        val label = TextStyle(color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        val title = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (session == null) {
            Text("Free", style = label)
            Text("Nothing scheduled this week", style = title)
            return
        }
        val live = now >= session.start
        val open = GlanceModifier.clickable(Widgets.open(context, session.id?.let(Links::event)))
        Text(if (live) "Now · until ${Fmt.time(session.end)}" else "Next · ${Fmt.dueText(session.start)}", style = label)
        Text(session.title, style = title, maxLines = 2, modifier = open)
        Text(
            listOfNotNull("${Fmt.time(session.start)}–${Fmt.time(session.end)}", session.place).joinToString(" · "),
            style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp),
            maxLines = 1,
            modifier = open,
        )
    }

    /** The nearest open deadlines; overdue ones in the error colour. */
    @Composable
    private fun Deadlines(
        context: Context,
        due: List<WidgetFeed.Deadline>,
        now: Long,
    ) {
        if (due.isEmpty()) return
        val c = GlanceTheme.colors
        Spacer(GlanceModifier.height(12.dp))
        Text("Due soon", style = TextStyle(color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        due.forEach { d ->
            val overdue = d.due < now
            Column(GlanceModifier.fillMaxWidth().padding(top = 4.dp).clickable(Widgets.open(context, d.id?.let(Links::task)))) {
                Text(
                    listOfNotNull(d.course, d.title).joinToString(" · "),
                    style = TextStyle(color = c.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    (if (overdue) "Overdue · " else "") + Fmt.dueText(d.due),
                    style = TextStyle(color = if (overdue) c.error else c.onSurfaceVariant, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
    }

    private companion object {
        const val MAX_DEADLINES = 3
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}
