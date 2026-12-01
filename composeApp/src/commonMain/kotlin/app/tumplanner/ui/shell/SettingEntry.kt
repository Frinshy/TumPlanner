package app.tumplanner.ui.shell

/** A setting the search palette finds: its name, where it is, the words that find it and the page it is on. */
internal data class SettingEntry(
    val title: String,
    val where: String,
    val words: String,
    val page: String = Navigator.CUSTOMIZE,
)

/** Settings whose name or words contain every one of [tokens]; at most a few, so they never bury the data. */
internal fun searchSettings(tokens: List<String>): List<SettingEntry> =
    SETTINGS_INDEX
        .filter { s -> "${s.title} ${s.where} ${s.words}".lowercase().let { t -> tokens.all { it in t } } }
        .take(MAX_HITS)

private const val MAX_HITS = 4
private const val TIMER = "Customize · Study timer"
private const val PLAN = "Customize · Plan my week"
private const val TARGETS = "Customize · Study targets"
private const val TASKS = "Customize · Tasks"
private const val TODAY = "Customize · Today and start"
private const val CALENDAR = "Customize · Calendar and time"
private const val PLAYER = "Customize · Lecture player"
private const val WIDGETS = "Customize · Widgets"
private const val SETTINGS = "Settings"

private val SETTINGS_INDEX =
    listOf(
        SettingEntry("Focus lengths", TIMER, "timer pomodoro preset minutes study"),
        SettingEntry("Breaks between blocks", TIMER, "pomodoro break short long cycle timer auto continue"),
        SettingEntry("Quick Settings tile", TIMER, "tile android timer"),
        SettingEntry("Working hours", PLAN, "plan week hours from until days block cap limit estimate"),
        SettingEntry("Hours per ECTS", TARGETS, "ects credits weekly target semester weeks grade goal progress"),
        SettingEntry("Time estimates", TASKS, "estimate task quick add due time important done hide clear"),
        SettingEntry("Today sections", TODAY, "today order hide show cards start tab open exams deadlines catch up"),
        SettingEntry("Clock (12 or 24 hours)", CALENDAR, "12h 24h am pm time format clock"),
        SettingEntry("Weeks start on", CALENDAR, "week start monday sunday saturday calendar view agenda grid weekend hours"),
        SettingEntry("Skip by", PLAYER, "player skip seconds silence watched autoplay next speed rate course"),
        SettingEntry("Widgets", WIDGETS, "widget home screen android"),
        SettingEntry("Theme and accent colour", SETTINGS, "dark light theme accent color colour wallpaper appearance", Navigator.SETTINGS),
        SettingEntry(
            "Deadline reminders",
            SETTINGS,
            "notification reminder remind deadline morning summary digest",
            Navigator.SETTINGS,
        ),
        SettingEntry("Backup", SETTINGS, "export import backup json data", Navigator.SETTINGS),
        SettingEntry("Notifications sent", "Notification list", "notifications history inbox sent bell", Navigator.NOTIFICATIONS),
    )
