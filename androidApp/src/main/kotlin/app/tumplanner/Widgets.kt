package app.tumplanner

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.TitleBar
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.tumplanner.data.WidgetFeed
import app.tumplanner.ui.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * What the home-screen widgets share. They all draw from the [WidgetFeed] the app writes after every refresh, so
 * they work with the app closed and offline, and open the app at what was tapped through a [app.tumplanner.data.Links]
 * value, the same way a notification does.
 */
object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Every kind of widget; each one placed on the home screen redraws on [refresh]. */
    private val all: List<() -> GlanceAppWidget> =
        listOf(::TodayWidget, ::ScheduleWidget, ::DeadlinesWidget, ::ExamsWidget, ::CatchUpWidget)

    /** Redraws every placed widget from the latest feed. */
    fun refresh(context: Context) {
        scope.launch { all.forEach { runCatching { it().updateAll(context) } } }
    }

    /** The feed as the app last wrote it; null before the first sync (or when it cannot be read). */
    fun feed(context: Context): WidgetFeed.Feed? {
        val file = File(context.filesDir, "tumplanner/${WidgetFeed.BLOB}")
        // The widgets draw in a process the app's screens may never have run in: the clock format comes with the feed.
        return WidgetFeed.decode(file.takeIf { it.exists() }?.readText())?.also { Fmt.hour12 = it.hour12 }
    }

    /**
     * Opens the app at [link]; null opens it where it was. The link is also the intent's data, so each target gets a
     * pending intent of its own instead of sharing the extras of the first one.
     */
    fun open(
        context: Context,
        link: String?,
    ): Action =
        actionStartActivity(
            Intent(context, MainActivity::class.java)
                .setData(Uri.parse("tumplanner://widget/" + Uri.encode(link.orEmpty())))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply { link?.let { putExtra(AndroidNotifier.EXTRA_LINK, it) } },
        )
}

/** Ticks off the task in [TASK] from the deadlines widget, without opening the app. */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val id = parameters[TASK] ?: return
        // Rewrites the feed, which redraws the widgets (TumPlannerApp passes Widgets.refresh as onWidgetFeed). Drawn
        // again either way, so a tick that failed does not leave its box checked.
        runCatching { (context.applicationContext as TumPlannerApp).model.markDone(id) }
        DeadlinesWidget().update(context, glanceId)
    }

    companion object {
        val TASK = ActionParameters.Key<String>("task")
    }
}

/**
 * The frame of a list widget: the theme's background with the system's corner radius and padding, a title bar with
 * [icon] and [title] that opens the app at [link], and [content] below. Without a feed it asks to open the app.
 */
@Composable
fun WidgetFrame(
    context: Context,
    icon: Int,
    title: String,
    link: String?,
    feed: WidgetFeed.Feed?,
    content: @Composable (WidgetFeed.Feed) -> Unit,
) {
    GlanceTheme {
        Scaffold(
            titleBar = {
                TitleBar(
                    startIcon = ImageProvider(icon),
                    title = title,
                    iconColor = GlanceTheme.colors.primary,
                    modifier = GlanceModifier.clickable(Widgets.open(context, link)),
                )
            },
            modifier = GlanceModifier.clickable(Widgets.open(context, link)),
        ) {
            if (feed == null) Empty("Open TumPlanner to sign in and sync.") else content(feed)
        }
    }
}

/** A quiet line in the middle of the widget, for when there is nothing to list. */
@Composable
fun Empty(text: String) {
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center),
        )
    }
}

/** Text styles of the widgets, after the app's: a small coloured label, a title, and secondary lines. */
object WidgetText {
    val label @Composable get() = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    val title @Composable get() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val body @Composable get() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)
}

/** Vertical gap between list rows. */
val ROW_GAP = 6.dp
