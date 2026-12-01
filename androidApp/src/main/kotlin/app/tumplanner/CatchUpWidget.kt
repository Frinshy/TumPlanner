package app.tumplanner

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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
import app.tumplanner.ui.backlog
import app.tumplanner.ui.components.Empty

/**
 * The lecture recordings still to watch: how many and how long, then the oldest ones. Tapping it opens Lectures.
 * Rows beyond what fits are cut off by the widget's height.
 */
class CatchUpWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val feed = Widgets.feed(context)
        provideContent {
            WidgetFrame(context, R.drawable.ic_widget_video, "Catch up", Links.LECTURES, feed) { CatchUp(it) }
        }
    }

    @Composable
    private fun CatchUp(feed: WidgetFeed.Feed) {
        if (feed.backlogCount == 0) {
            Empty("All caught up")
            return
        }
        val c = GlanceTheme.colors
        Column(GlanceModifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${feed.backlogCount}", style = TextStyle(color = c.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Text("to watch", style = WidgetText.label)
                    if (feed.backlogMin > 0) Text("about ${Fmt.duration(feed.backlogMin)}", style = WidgetText.body)
                }
            }
            feed.backlog.forEach { l ->
                Spacer(GlanceModifier.height(ROW_GAP))
                Text(listOfNotNull(l.course, l.title).joinToString(" · "), style = WidgetText.title, maxLines = 1)
                Text(
                    listOfNotNull(
                        l.start?.let { Fmt.dayOf(it) },
                        l.remainingMin.takeIf { it > 0 }?.let { "${Fmt.duration(it)} left" },
                    ).joinToString(" · "),
                    style = WidgetText.body,
                    maxLines = 1,
                )
            }
        }
    }
}

class CatchUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CatchUpWidget()
}
