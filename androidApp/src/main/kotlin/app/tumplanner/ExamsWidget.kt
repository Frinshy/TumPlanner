package app.tumplanner

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.tumplanner.data.Links
import app.tumplanner.data.WidgetFeed
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.today.countdown
import app.tumplanner.ui.today.daysUntil

/**
 * Countdown to the next exams of the coming two months: the next one large, with its day, time and room, and the
 * ones after it below when the widget is tall enough. Tapping an exam opens it in the calendar.
 */
class ExamsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, TALL))

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val feed = Widgets.feed(context)
        provideContent {
            WidgetFrame(context, R.drawable.ic_widget_exam, "Exams", Links.CALENDAR, feed) { f ->
                Exams(context, f.exams, Fmt.now())
            }
        }
    }

    @Composable
    private fun Exams(
        context: Context,
        all: List<WidgetFeed.Session>,
        now: Long,
    ) {
        val exams = all.filter { it.end > now }
        val next = exams.firstOrNull()
        if (next == null) {
            Empty("No exams in the next two months")
            return
        }
        val c = GlanceTheme.colors
        val days = daysUntil(now, next.start)
        Column(GlanceModifier.fillMaxWidth()) {
            Row(
                GlanceModifier.fillMaxWidth().clickable(Widgets.open(context, next.id?.let(Links::event))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (days > 1) {
                    Text("$days", style = TextStyle(color = c.primary, fontSize = 40.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.width(8.dp))
                }
                Column {
                    Text(if (days > 1) "days to go" else countdown(days), style = WidgetText.label)
                    Text(listOfNotNull(next.course, next.title).joinToString(" · "), style = WidgetText.title, maxLines = 2)
                    Text(details(next), style = WidgetText.body, maxLines = 1)
                }
            }
            if (LocalSize.current.height >= TALL.height) {
                exams.drop(1).take(MAX_MORE).forEach { e ->
                    Spacer(GlanceModifier.height(ROW_GAP))
                    Column(GlanceModifier.fillMaxWidth().clickable(Widgets.open(context, e.id?.let(Links::event)))) {
                        Text(listOfNotNull(e.course, e.title).joinToString(" · "), style = WidgetText.title, maxLines = 1)
                        Text(countdown(daysUntil(now, e.start)) + " · " + details(e), style = WidgetText.body, maxLines = 1)
                    }
                }
            }
        }
    }

    /** "Mon 9.2. 10:30 · MW 1801". */
    private fun details(e: WidgetFeed.Session) = listOfNotNull("${Fmt.dayOf(e.start)} ${Fmt.time(e.start)}", e.place).joinToString(" · ")

    private companion object {
        val SMALL = DpSize(110.dp, 80.dp)
        val TALL = DpSize(180.dp, 200.dp)
        const val MAX_MORE = 3
    }
}

class ExamsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExamsWidget()
}
