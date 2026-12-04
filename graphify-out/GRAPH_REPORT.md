# Graph Report - TumPlanner  (2026-12-04)

## Corpus Check
- cluster-only mode — file stats not available

## Summary
- 2939 nodes · 8987 edges · 174 communities (114 shown, 60 thin omitted)
- Extraction: 96% EXTRACTED · 4% INFERRED · 0% AMBIGUOUS · INFERRED: 401 edges (avg confidence: 0.82)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `753be34d`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Community 0
- Community 1
- Community 2
- Community 3
- Community 5
- Community 6
- Community 7
- Community 8
- Community 9
- Community 10
- Community 11
- Community 12
- Community 13
- Community 14
- Community 15
- Community 16
- Community 17
- Community 18
- Community 19
- Community 20
- Community 21
- Community 22
- Community 23
- Community 24
- Community 25
- Community 26
- Community 27
- Community 28
- Community 29
- Community 30
- Community 31
- Community 32
- Community 33
- Community 34
- Community 35
- Community 36
- Community 38
- Community 39
- Community 40
- Community 42
- Community 43
- Community 44
- Community 45
- Community 46
- Community 47
- Community 48
- Community 49
- Community 50
- Community 51
- Community 52
- Community 53
- Community 54
- Community 55
- Community 56
- Community 57
- Community 58
- Community 59
- Community 60
- Community 61
- Community 62
- Community 63
- Community 64
- Community 65
- Community 66
- Community 67
- Community 68
- Community 69
- Community 70
- Community 71
- Community 72
- Community 73
- Community 74
- Community 75
- Community 76
- Community 77
- Community 78
- Community 79
- Community 80
- Community 81
- Community 82
- Community 83
- Community 84
- Community 85
- Community 86
- Community 87
- Community 88
- Community 89
- Community 90
- Community 91
- Community 92
- Community 93
- Community 95
- Community 96
- Community 97
- Community 98
- Community 99
- Community 100
- Community 101
- Community 102
- Community 103
- Community 104
- Community 105
- Community 106
- Community 107
- Community 108
- Community 109
- Community 110
- Community 111
- Community 112
- Community 113
- Community 114
- Community 115
- Community 116
- Community 117
- Community 118
- Community 119
- Community 120
- Community 121
- Community 122
- Community 123
- Community 124
- Community 125
- Community 126
- Community 127
- Community 128
- Community 129
- Community 130
- Community 131
- Community 132
- Community 133
- Community 134
- Community 135
- Community 136
- Community 137
- Community 138
- Community 139
- Community 140
- Community 141
- Community 143
- Community 144
- Community 145
- Community 146
- Community 148
- Community 149
- Community 151

## God Nodes (most connected - your core abstractions)
1. `SyncRecord` - 65 edges
2. `Source` - 65 edges
3. `Fmt` - 64 edges
4. `CourseView` - 60 edges
5. `LectureView` - 58 edges
6. `EventView` - 58 edges
7. `Hlc` - 57 edges
8. `TaskView` - 54 edges
9. `groupColors()` - 49 edges
10. `Row` - 47 edges

## Surprising Connections (you probably didn't know these)
- `Recording` --references--> `LectureView`  [EXTRACTED]
  composeApp/src/commonMain/kotlin/app/tumplanner/ui/shell/SearchPalette.kt → shared/src/commonMain/kotlin/app/tumplanner/shared/model/Models.kt
- `DayColumn()` --calls--> `Row`  [INFERRED]
  composeApp/src/commonMain/kotlin/app/tumplanner/ui/calendar/CalendarTimeGrid.kt → androidApp/src/main/kotlin/app/tumplanner/ScheduleWidget.kt
- `TimeGridView()` --calls--> `Row`  [INFERRED]
  composeApp/src/commonMain/kotlin/app/tumplanner/ui/calendar/CalendarTimeGrid.kt → androidApp/src/main/kotlin/app/tumplanner/ScheduleWidget.kt
- `Banner()` --calls--> `Row`  [INFERRED]
  composeApp/src/commonMain/kotlin/app/tumplanner/ui/components/Cards.kt → androidApp/src/main/kotlin/app/tumplanner/ScheduleWidget.kt
- `StatTile()` --calls--> `Row`  [INFERRED]
  composeApp/src/commonMain/kotlin/app/tumplanner/ui/components/Cards.kt → androidApp/src/main/kotlin/app/tumplanner/ScheduleWidget.kt

## Import Cycles
- None detected.

## Communities (174 total, 60 thin omitted)

### Community 0 - "Community 0"
Cohesion: 0.03
Nodes (8): AppPage(), FlowBar(), PageAction, PageBody(), Pane(), Tip(), WideHeader(), Silent

### Community 2 - "Community 2"
Cohesion: 0.05
Nodes (37): ConnectorStatus, SyncStatus, ConnectorBody(), ConnectorDetailsSheet(), howTo(), isProblem(), PendingToken(), SourceMark() (+29 more)

### Community 3 - "Community 3"
Cohesion: 0.05
Nodes (10): Playback, VideoPlayer, Frame, FxVideo, jfxPlayer(), VideoSurface(), Hls, playsHlsNatively() (+2 more)

### Community 5 - "Community 5"
Cohesion: 0.08
Nodes (10): backlog(), fmt(), DownloadButton(), DownloadSettings(), megabytes(), clockText(), rememberNow(), shown() (+2 more)

### Community 6 - "Community 6"
Cohesion: 0.08
Nodes (15): Pending, BadRequest, ConnectorService, NotFound, SourceUnavailable, SecretBox, ConnectorSource, Source (+7 more)

### Community 7 - "Community 7"
Cohesion: 0.07
Nodes (13): AutoHide(), Chrome, ControlBar(), forwardIcon(), PlayerCtl, rateLabel(), replayIcon(), scrim() (+5 more)

### Community 8 - "Community 8"
Cohesion: 0.09
Nodes (9): PersistentSyncStore, Hlc, HlcClock, MemorySyncStore, Snapshot, Edit, pullAll(), SyncEngine (+1 more)

### Community 9 - "Community 9"
Cohesion: 0.08
Nodes (23): atRate(), backlogByCourse(), backlogText(), catchUpPace(), continueWatching(), CourseBacklog, recordingOf(), recordingsFor() (+15 more)

### Community 10 - "Community 10"
Cohesion: 0.08
Nodes (15): admit(), connectorRoutes(), feedRoutes(), module(), playerRoutes(), problem(), problems(), rateLimits() (+7 more)

### Community 11 - "Community 11"
Cohesion: 0.12
Nodes (15): ArtemisCourseLink, AuthConfig, CalendarFeed, Chapter, ConnectorInfo, ConnectRequest, Me, Problem (+7 more)

### Community 12 - "Community 12"
Cohesion: 0.10
Nodes (12): Banner(), Empty(), HeroCard(), StatTile(), UnencryptedNotice(), CoursesScreen(), DegreeHero(), sortedForWork() (+4 more)

### Community 13 - "Community 13"
Cohesion: 0.11
Nodes (13): EventDraft, EventDetailsSheet(), Toggle, Avatar(), CourseBadge, courseBadge(), CourseMark(), ShapeIcon() (+5 more)

### Community 14 - "Community 14"
Cohesion: 0.11
Nodes (14): AppList(), Board(), CardGrid(), ColumnScrollbar(), GridScrollbar(), header(), ListColumns(), ListScrollbar() (+6 more)

### Community 15 - "Community 15"
Cohesion: 0.08
Nodes (4): fakeServer(), NeedsReauth, Collections, UserFields

### Community 16 - "Community 16"
Cohesion: 0.13
Nodes (18): fetchText(), SessionCookie, TumLiveConnector, Course, CourseResponse, Courses, Mark, Progress (+10 more)

### Community 17 - "Community 17"
Cohesion: 0.11
Nodes (19): searchText(), Hit, Add, Course, Event, Recording, Task, HitIcon() (+11 more)

### Community 18 - "Community 18"
Cohesion: 0.11
Nodes (22): Row, Agenda(), AgendaBoard(), AgendaItem, Due, Session, BoardDayHeader(), busyOn() (+14 more)

### Community 19 - "Community 19"
Cohesion: 0.15
Nodes (6): ArtemisConnector, Link, Ical, Prop, IcalEvent, IcalTest

### Community 20 - "Community 20"
Cohesion: 0.12
Nodes (10): ChangesPage, Mutation, PushRequest, PushResponse, Rejection, SyncLimits, SyncApi, MemoryServer (+2 more)

### Community 21 - "Community 21"
Cohesion: 0.08
Nodes (4): AndroidOfflineVideos, RecordingDownloadService, Recordings, Holder

### Community 22 - "Community 22"
Cohesion: 0.13
Nodes (16): EventRow(), CourseScreen(), LectureCard(), LectureCarousel(), LectureRow(), minutes(), ExamPrepCard(), countdown() (+8 more)

### Community 23 - "Community 23"
Cohesion: 0.09
Nodes (4): FullscreenEffect(), pictureInPicture(), VideoSurface(), Shortcuts

### Community 25 - "Community 25"
Cohesion: 0.16
Nodes (8): Connection, NO_INTERNET, OK, SERVER_ERROR, UNREACHABLE, SyncRepository, RecordKey, SyncRecord

### Community 26 - "Community 26"
Cohesion: 0.09
Nodes (3): InfoLine(), PillField(), numbers()

### Community 27 - "Community 27"
Cohesion: 0.15
Nodes (6): latest(), merge(), RecordState, Reg, NoticesTest, SyncTest

### Community 28 - "Community 28"
Cohesion: 0.16
Nodes (6): AuthClient, TokenResponse, TokenUser, AuthError, Session, SignedOut

### Community 29 - "Community 29"
Cohesion: 0.07
Nodes (30): environment, API_EXTERNAL_URL, GOTRUE_API_HOST, GOTRUE_API_PORT, GOTRUE_DB_DATABASE_URL, GOTRUE_DB_DRIVER, GOTRUE_DB_MAX_POOL_SIZE, GOTRUE_DISABLE_SIGNUP (+22 more)

### Community 30 - "Community 30"
Cohesion: 0.18
Nodes (10): StudyPlanner, Block, Day, Kind, RECORDING, TASK, Plan, Settings (+2 more)

### Community 32 - "Community 32"
Cohesion: 0.08
Nodes (9): complain(), followServerAuth(), offerUndo(), say(), signIn(), signUp(), Message, BookmarkView (+1 more)

### Community 33 - "Community 33"
Cohesion: 0.12
Nodes (11): groupColors(), AdaptiveSheet(), FormActions(), FormSheet(), fullSheetState(), SheetBody(), SideSheet(), ArtemisLinkSheet() (+3 more)

### Community 34 - "Community 34"
Cohesion: 0.13
Nodes (6): checkUrl(), Connector, SyncOutput, MoodleIcalConnector, TumOnlineIcalConnector, FakeConnector

### Community 35 - "Community 35"
Cohesion: 0.22
Nodes (15): connectedShapes(), SegmentedToggle(), SwitchRow(), StepperRow(), CalendarSettings(), ControlRow(), CustomizeScreen(), PlanSettings() (+7 more)

### Community 36 - "Community 36"
Cohesion: 0.14
Nodes (12): ActivityCard(), level(), byWeek(), weekStart(), buckets(), RevisionWeek, revisionWeeks(), PlanWeekSheet() (+4 more)

### Community 38 - "Community 38"
Cohesion: 0.22
Nodes (10): CalendarPrefs, PlanPrefs, PlayerPrefs, Preferences, TargetPrefs, TaskPrefs, TodayPrefs, toPreferences() (+2 more)

### Community 39 - "Community 39"
Cohesion: 0.11
Nodes (9): Callback, Download, State, DONE, DOWNLOADING, FAILED, QUEUED, NoOfflineVideos (+1 more)

### Community 40 - "Community 40"
Cohesion: 0.15
Nodes (3): Semester, Shown, SemesterTest

### Community 43 - "Community 43"
Cohesion: 0.16
Nodes (4): TumOnlineConnector, RawEvent, Title, TumOnlineTest

### Community 44 - "Community 44"
Cohesion: 0.22
Nodes (19): courseIsManual(), dueWithin(), notesStamp(), ownEvent(), recentlyOverdue(), sourceAs(), toCourseView(), toEventView() (+11 more)

### Community 45 - "Community 45"
Cohesion: 0.13
Nodes (5): EmbeddedBrowser(), Page, EmbeddedBrowser(), EmbeddedPage, SessionLoginFlow()

### Community 46 - "Community 46"
Cohesion: 0.17
Nodes (9): DegreeCard(), GradeForm(), NeededCard(), ProgressScreen(), DegreeProgress, Grades, GradeView, round1() (+1 more)

### Community 47 - "Community 47"
Cohesion: 0.20
Nodes (8): ColumnScrollbar(), GridScrollbar(), ListScrollbar(), style(), ColumnScrollbar(), GridScrollbar(), ListScrollbar(), style()

### Community 48 - "Community 48"
Cohesion: 0.14
Nodes (5): CompleteTaskAction, Empty(), WidgetFrame(), Widgets, WidgetText

### Community 49 - "Community 49"
Cohesion: 0.12
Nodes (6): Setting, searchSettings(), SettingEntry, FmtTest, RepeatTest, SettingSearchTest

### Community 50 - "Community 50"
Cohesion: 0.10
Nodes (3): pause(), play(), VideoSurface()

### Community 51 - "Community 51"
Cohesion: 0.20
Nodes (6): ConflictCard(), NotesField(), Conflicts, Copy, ConflictsTest, Device

### Community 52 - "Community 52"
Cohesion: 0.19
Nodes (3): Ics, IcsTest, TaskSource

### Community 53 - "Community 53"
Cohesion: 0.17
Nodes (12): NoNotifier, Notifier, NotifyAccess, ALLOWED, ASK, BLOCKED, UNSUPPORTED, TimerNotifier (+4 more)

### Community 54 - "Community 54"
Cohesion: 0.26
Nodes (3): AuthSettings, ApiTest, RepoApi

### Community 55 - "Community 55"
Cohesion: 0.16
Nodes (6): main(), onUi(), Renderer, Size, DESKTOP, PHONE

### Community 56 - "Community 56"
Cohesion: 0.16
Nodes (6): Detail, Connector, Event, Task, Details, rememberDetails()

### Community 57 - "Community 57"
Cohesion: 0.17
Nodes (9): demoBlobs(), MemoryBlobs, BlobStore, FileBlobStore, LocalStorageBlobStore, lsGet(), lsRemove(), lsRenamePrefix() (+1 more)

### Community 58 - "Community 58"
Cohesion: 0.25
Nodes (3): Digest, DigestTest, LectureSource

### Community 59 - "Community 59"
Cohesion: 0.17
Nodes (11): openLink(), Dest, CALENDAR, COURSES, LECTURES, TASKS, TODAY, Navigator (+3 more)

### Community 60 - "Community 60"
Cohesion: 0.11
Nodes (17): complexity, TooManyFunctions, ignoreAnnotated, ignoreNumbers, maxLineLength, naming, FunctionNaming, excludeGuardClauses (+9 more)

### Community 63 - "Community 63"
Cohesion: 0.17
Nodes (4): Haptics, rememberHaptics(), springIn(), squish()

### Community 64 - "Community 64"
Cohesion: 0.23
Nodes (3): ServerAddress, Parts, ServerAddressTest

### Community 66 - "Community 66"
Cohesion: 0.14
Nodes (3): dataDir(), WindowAdapter, WindowAdapter

### Community 67 - "Community 67"
Cohesion: 0.32
Nodes (4): DemoData, Course, Session, encodeSource()

### Community 68 - "Community 68"
Cohesion: 0.22
Nodes (6): pushAll(), SyncResult, Failed, Ok, SimClient, SyncSimulation

### Community 69 - "Community 69"
Cohesion: 0.35
Nodes (3): StudyTimer, TimerTest, TimerPrefs

### Community 70 - "Community 70"
Cohesion: 0.12
Nodes (15): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, environment, healthcheck (+7 more)

### Community 71 - "Community 71"
Cohesion: 0.23
Nodes (9): DetailScope(), MainScreen(), PageLayer(), AppNavBar(), AppRail(), FabSpec, navBadges(), NavIcon() (+1 more)

### Community 72 - "Community 72"
Cohesion: 0.13
Nodes (14): configs, db-roles, entrypoint, image, user, volumes, content, name (+6 more)

### Community 73 - "Community 73"
Cohesion: 0.13
Nodes (15): depends_on, image, restart, depends_on, entrypoint, healthcheck, image, profiles (+7 more)

### Community 74 - "Community 74"
Cohesion: 0.21
Nodes (5): Config, dataSource(), migrate(), main(), warnAboutOpenSetup()

### Community 77 - "Community 77"
Cohesion: 0.24
Nodes (4): ScheduleWidget, Day, Item, ScheduleWidgetReceiver

### Community 79 - "Community 79"
Cohesion: 0.24
Nodes (7): App(), createModel(), main(), navigatorOnline(), pageOrigin(), pageVisible(), runtimeSetting()

### Community 80 - "Community 80"
Cohesion: 0.18
Nodes (12): Appearance, DigestPart, BACKLOG, DUE, EXAMS, SESSIONS, NotifySettings, ThemeMode (+4 more)

### Community 81 - "Community 81"
Cohesion: 0.26
Nodes (8): BlockText(), Chip(), DayColumn(), DayHeader(), hourRange(), onTimeGrid(), PlayBadge(), TimeGridView()

### Community 82 - "Community 82"
Cohesion: 0.19
Nodes (3): BackDispatcher, PredictiveBack(), TabBack()

### Community 83 - "Community 83"
Cohesion: 0.19
Nodes (4): rememberFilePorter(), FilePorter, main(), Shot

### Community 84 - "Community 84"
Cohesion: 0.27
Nodes (4): Backup, Entry, File, BackupTest

### Community 88 - "Community 88"
Cohesion: 0.27
Nodes (5): FullscreenEffect(), ComponentAdapter, isFullscreen(), pictureInPicture(), setFullscreen()

### Community 89 - "Community 89"
Cohesion: 0.29
Nodes (6): PredictiveBack(), SystemBack(), TabBack(), PredictiveBack(), SystemBack(), TabBack()

### Community 90 - "Community 90"
Cohesion: 0.17
Nodes (12): with, distribution, fetch-depth, if-no-files-found, java-version, merge-multiple, name, packages (+4 more)

### Community 91 - "Community 91"
Cohesion: 0.27
Nodes (5): Notice, NoticeKind, ACCOUNT, DEADLINE, NEWS

### Community 92 - "Community 92"
Cohesion: 0.33
Nodes (5): WidgetFeed, Deadline, Feed, Recording, Session

### Community 93 - "Community 93"
Cohesion: 0.25
Nodes (6): MinuteListEditor(), NumberDialog(), ReminderChips(), SettingLabel(), DeadlineRow(), NotificationSettings()

### Community 95 - "Community 95"
Cohesion: 0.18
Nodes (11): depends_on, environment, image, ports, restart, volumes, APP_API_URL, SITE_ADDRESS (+3 more)

### Community 96 - "Community 96"
Cohesion: 0.18
Nodes (11): source, target, command, condition, configs, depends_on, image, restart (+3 more)

### Community 97 - "Community 97"
Cohesion: 0.18
Nodes (11): ALLOWED_EMAILS, ALLOWED_ORIGINS, DATABASE_PASSWORD, DATABASE_URL, DATABASE_USER, SCHEDULER_ENABLED, SECRETS_ENCRYPTION_KEY, SERVER_PORT (+3 more)

### Community 98 - "Community 98"
Cohesion: 0.22
Nodes (6): name, on, pull_request, push, branches, tags

### Community 99 - "Community 99"
Cohesion: 0.31
Nodes (3): TimeGrid, Slot, TimeGridTest

### Community 103 - "Community 103"
Cohesion: 0.27
Nodes (4): PredictiveBack(), SystemBack(), TabBack(), BackProgress

### Community 104 - "Community 104"
Cohesion: 0.31
Nodes (4): activityByDay(), Activity, DayActivity, ActivityTest

### Community 105 - "Community 105"
Cohesion: 0.24
Nodes (4): icon(), origin(), Notices, NoticeView

### Community 106 - "Community 106"
Cohesion: 0.20
Nodes (10): environment, environment, KEEP_DAYS, PGDATABASE, PGPASSWORD, PGPORT, POSTGRES_DB, POSTGRES_HOST (+2 more)

### Community 110 - "Community 110"
Cohesion: 0.33
Nodes (5): desktopNotifier(), onPath(), quote(), run(), tray()

### Community 111 - "Community 111"
Cohesion: 0.47
Nodes (3): ColumnScrollbar(), GridScrollbar(), ListScrollbar()

### Community 112 - "Community 112"
Cohesion: 0.33
Nodes (5): StudyCard(), StudyView, StudyWeek, toStudyView(), StudyWeekTest

### Community 113 - "Community 113"
Cohesion: 0.42
Nodes (3): main(), WindowMemory, Saved

### Community 114 - "Community 114"
Cohesion: 0.33
Nodes (4): download(), pickText(), rememberFilePorter(), FilePorter

### Community 116 - "Community 116"
Cohesion: 0.43
Nodes (5): enterFullscreen(), FullscreenEffect(), isFullscreen(), leaveFullscreen(), pictureInPicture()

### Community 117 - "Community 117"
Cohesion: 0.25
Nodes (8): condition, auth, depends_on, image, read_only, restart, tmpfs, server

### Community 118 - "Community 118"
Cohesion: 0.25
Nodes (7): build, image, build, image, services, caddy, server

### Community 119 - "Community 119"
Cohesion: 0.46
Nodes (8): steps, steps, steps, steps, if, name, run, uses

### Community 120 - "Community 120"
Cohesion: 0.29
Nodes (8): concurrency, cancel-in-progress, group, prerelease, concurrency, if, needs, runs-on

### Community 121 - "Community 121"
Cohesion: 0.29
Nodes (8): GH_REPO, GH_TOKEN, release, env, env, if, needs, runs-on

### Community 122 - "Community 122"
Cohesion: 0.25
Nodes (8): needs, runs-on, steps, strategy, installers, os, fail-fast, matrix

### Community 124 - "Community 124"
Cohesion: 0.52
Nodes (3): invalidateTree(), relayout(), repaintAfterResume()

### Community 125 - "Community 125"
Cohesion: 0.57
Nodes (7): healthcheck, healthcheck, interval, retries, test, timeout, healthcheck

### Community 126 - "Community 126"
Cohesion: 0.29
Nodes (6): interval, updates, directory, package-ecosystem, schedule, version

### Community 127 - "Community 127"
Cohesion: 0.29
Nodes (7): runs-on, if, needs, runs-on, jobs, build, images

### Community 131 - "Community 131"
Cohesion: 0.33
Nodes (5): WindowClass, COMPACT, EXPANDED, LARGE, MEDIUM

### Community 132 - "Community 132"
Cohesion: 0.67
Nodes (5): ask(), die(), fetch(), secrets(), setup.sh script

### Community 133 - "Community 133"
Cohesion: 0.33
Nodes (6): env, APP_API_URL, APP_BUILD, APP_RELEASE, SUPABASE_PUBLISHABLE_KEY, SUPABASE_URL

### Community 134 - "Community 134"
Cohesion: 0.33
Nodes (6): permissions, permissions, contents, packages, permissions, permissions

### Community 136 - "Community 136"
Cohesion: 0.33
Nodes (6): ConnectorState, DEGRADED, NEEDS_REAUTH, NOT_CONNECTED, OK, PENDING

### Community 137 - "Community 137"
Cohesion: 0.40
Nodes (5): LectureFilter, ALL, DOWNLOADED, TO_WATCH, WATCHED

### Community 140 - "Community 140"
Cohesion: 0.40
Nodes (5): ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD, ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, env

### Community 141 - "Community 141"
Cohesion: 0.40
Nodes (5): GITLEAKS_VERSION, secret-scan, env, runs-on, steps

### Community 143 - "Community 143"
Cohesion: 0.50
Nodes (4): SheetPlacement, BOTTOM, PANE, SIDE

### Community 145 - "Community 145"
Cohesion: 0.50
Nodes (4): Kind, CAMERA, COMBINED, PRESENTATION

### Community 146 - "Community 146"
Cohesion: 0.67
Nodes (3): CalView, AGENDA, WEEK

## Knowledge Gaps
- **67 isolated node(s):** `COMPACT`, `EXPANDED`, `LARGE`, `MEDIUM`, `DEGRADED` (+62 more)
  These have ≤1 connection - possible missing edges. (Counts symbols only; 687 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **60 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Source` connect `Community 6` to `Community 0`, `Community 1`, `Community 2`, `Community 130`, `Community 4`, `Community 9`, `Community 10`, `Community 11`, `Community 15`, `Community 18`, `Community 24`, `Community 32`, `Community 34`, `Community 36`, `Community 40`, `Community 41`, `Community 44`, `Community 52`, `Community 53`, `Community 56`, `Community 58`, `Community 67`, `Community 80`?**
  _High betweenness centrality (0.078) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `SyncRecord` (e.g. with `.connectorWrite()` and `.push()`) actually correct?**
  _`SyncRecord` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `COMPACT`, `EXPANDED`, `LARGE` to the rest of the system?**
  _67 weakly-connected nodes found - possible missing edges._
- **Should `Community 0` be split into smaller, more focused modules?**
  _Cohesion score 0.03462812405901837 - nodes in this community are weakly interconnected._
- **Why does `Fmt` connect `Community 31` to `Community 0`, `Community 1`, `Community 4`, `Community 5`, `Community 7`, `Community 9`, `Community 12`, `Community 13`, `Community 17`, `Community 18`, `Community 22`, `Community 23`, `Community 26`, `Community 32`, `Community 35`, `Community 36`, `Community 40`, `Community 48`, `Community 49`, `Community 78`?**
  _High betweenness centrality (0.044) - this node is a cross-community bridge._
- **Should `Community 1` be split into smaller, more focused modules?**
  _Cohesion score 0.0661189358372457 - nodes in this community are weakly interconnected._
- **Why does `EventKind` connect `Community 9` to `Community 65`, `Community 2`, `Community 67`, `Community 4`, `Community 5`, `Community 36`, `Community 34`, `Community 40`, `Community 43`, `Community 44`, `Community 13`, `Community 15`, `Community 52`, `Community 24`, `Community 58`, `Community 92`, `Community 31`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._