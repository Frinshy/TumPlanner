package app.tumplanner

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import app.tumplanner.data.Links
import app.tumplanner.data.WidgetFeed
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.Empty

/**
 * The open deadlines, nearest first, overdue ones in the error colour and important ones marked. The box ticks a
 * task off right there (it syncs like a tick in the app); tapping the row opens the task, the title the task list.
 */
class DeadlinesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val feed = Widgets.feed(context)
        provideContent {
            WidgetFrame(context, R.drawable.ic_widget_task, "Deadlines", Links.TASKS, feed) { f ->
                Deadlines(context, f.deadlines, Fmt.now())
            }
        }
    }

    @Composable
    private fun Deadlines(
        context: Context,
        due: List<WidgetFeed.Deadline>,
        now: Long,
    ) {
        if (due.isEmpty()) {
            Empty("Nothing due. Well done!")
            return
        }
        LazyColumn {
            itemsIndexed(due, itemId = { i, d -> d.id?.hashCode()?.toLong() ?: i.toLong() }) { _, d -> Deadline(context, d, now) }
        }
    }

    @Composable
    private fun Deadline(
        context: Context,
        d: WidgetFeed.Deadline,
        now: Long,
    ) {
        val c = GlanceTheme.colors
        val overdue = d.due < now
        Row(
            GlanceModifier.fillMaxWidth().padding(vertical = ROW_GAP / 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            d.id?.let { id ->
                CheckBox(
                    checked = false,
                    onCheckedChange = actionRunCallback<CompleteTaskAction>(actionParametersOf(CompleteTaskAction.TASK to id)),
                )
            }
            Column(
                GlanceModifier
                    .defaultWeight()
                    .padding(start = 4.dp)
                    .clickable(Widgets.open(context, d.id?.let(Links::task) ?: Links.TASKS)),
            ) {
                Text(
                    (if (d.important) "★ " else "") + listOfNotNull(d.course, d.title).joinToString(" · "),
                    style = WidgetText.title,
                    maxLines = 2,
                )
                Text(
                    (if (overdue) "Overdue · " else "") + Fmt.dueText(d.due),
                    style = WidgetText.body.copy(color = if (overdue) c.error else c.onSurfaceVariant),
                    maxLines = 1,
                )
            }
        }
    }
}

class DeadlinesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DeadlinesWidget()
}
