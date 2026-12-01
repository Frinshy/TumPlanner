# Architecture

## Modules

| Module | What |
|---|---|
| `shared` | Kotlin Multiplatform (Android, JVM, wasmJs): data models, the sync engine, the REST DTOs and the API client. Used by the apps and the server |
| `composeApp` | Compose Multiplatform UI for Android, desktop (JVM) and web (wasmJs) |
| `androidApp` | The Android application: activity, home-screen widgets, Quick Settings tile, notifications |
| `server` | Ktor backend: Supabase JWT auth, the sync API, the TUM connectors, the calendar feed |

### `shared` (`app.tumplanner.shared`)

| Package | What |
|---|---|
| `api` | REST paths and DTOs shared by client and server |
| `client` | Supabase sign-in, the server API client, local persistence (`BlobStore`) |
| `model` | Records and the logic on them: course matching, progress, reminders, the study planner, backups |
| `sync` | Sync engine: hybrid logical clock, records, outbox, conflict rules |

### `composeApp` (`app.tumplanner`)

| Package | What |
|---|---|
| (root) | `App.kt`: builds the `AppModel` and the theme; platform entry points (`Main.kt`) |
| `data` | `AppModel` (all app state and actions), notifications, widget feed, offline videos |
| `ui` | Shared formatting (`Fmt`) and derived views of the data (`Derived`) |
| `ui.shell` | The app frame: navigation, back handling, nav bar and rail, search palette |
| `ui.components` | Reusable building blocks: page frame, lists, rows, cards, sheets, form fields, badges, motion |
| `ui.today` | Today tab: overview, exam prep, catch-up, plan my week, study timer |
| `ui.calendar` | Calendar tab: agenda, day and week grids, event details |
| `ui.tasks` | Tasks tab: task lists, details, quick add |
| `ui.lectures` | Lectures tab and the recording player |
| `ui.courses` | Courses tab, course page, progress and grades |
| `ui.settings` | Settings, connector setup, TUM login window, notifications, backup |
| `ui.signin` | Sign-in screen |
| `ui.theme` | Colours, type and the per-course palette |

Platform code lives in the matching source set (`androidMain`, `desktopMain`, `wasmJsMain`) under the same package
as the `expect` declaration it implements, for example `ui/lectures/Player.android.kt`.

### `server` (`app.tumplanner.server`)

- `Main.kt`: Ktor setup and routes. `Config.kt`: settings from the environment.
- `SyncRepository`: stores records and the change log in Postgres (schema `app`, migrations in
  `src/main/resources/db/migration`).
- `ConnectorService`: runs connectors on a schedule with backoff and keeps their encrypted secrets (`SecretBox`).
- `connectors/`: one class per source (TUMonline, TUM Live, Artemis, Moodle). See [integrations.md](integrations.md).
- `CalendarFeeds`: the iCalendar subscription built from a user's synced records.

## Sync

The apps work offline and sync through the server.

- **Records:** every record has a client-generated id. It has two parts: a `source` part that only connectors write
  (title, due date, …), and a user part (done, notes, tags, …) that only the user writes. Deletes are tombstones.
- **Writes:** every user edit is stored as a field-level mutation in a local outbox, together with the local change,
  then pushed in order. Pushes are idempotent by mutation id and retried.
- **Cycle:** push the outbox (`POST /v1/sync/push`), then pull changes after the last cursor
  (`GET /v1/sync/changes`), then apply. It runs on start, on a timer while the app is on screen, and on demand.
- **Conflicts:** user fields are last-write-wins ordered by a hybrid logical clock (device clocks are not trusted).
  Tags merge, so adds from two devices both survive. When two devices edit the same long text, the newer text wins
  and the older one is kept as a conflict copy the app shows.
- **Local storage:** one JSON snapshot written atomically after every change: a file on Android and desktop,
  `localStorage` on the web.
- **Tests:** `shared/src/commonTest/.../sync/SyncSimulation.kt` runs thousands of seeded runs with many clients,
  dropped and duplicated requests, offline periods, restarts and connector writes. All clients must end up equal.

## Settings

- **Synced:** the user's own settings live in user-only records of the `pref` collection, so they travel with sync
  and backups like everything else. `pref:calendar` holds hidden series and "only this semester";
  `pref:app` holds everything on the Customize page (`shared/.../model/Preferences.kt`): study timer and breaks,
  Plan my week, study targets, calendar and clock, player, Today, task defaults and widgets. Each setting is its
  own user field named `group.setting` (`timer.presets`, `calendar.hour12`), so two devices changing different
  settings both keep their change. Missing or unreadable values fall back to their defaults one by one, and every
  value is clamped to a sensible range when read.
- **Per task:** the user field `remind` on a task holds its own reminder times (minutes before the deadline; an
  empty list means none). Without it the device's reminder settings apply.
- **Per device:** theme, accent colour, notifications (reminder times, the morning summary and its parts), the
  player speed (unless kept per course), the running study timer and offline downloads are blobs on the device
  (`BlobStore`), not synced: a phone and a laptop may differ.
- **Notifications sent:** user-only records in `notice` (`shared/.../model/Notices.kt`), behind the bell in every
  header. Each device sends its own notifications from the same synced data, so a record's id comes from the event
  (`notice:due:<task>:<due>:<offset>`, `notice:digest:<day>`, `notice:recordings:<id>`): two devices sending the same
  one write the same record and sync merges them. Tags `sent:<device>` and `shown:<device>` add up across devices;
  `read` is a field, so reading on one device reads everywhere. Scheduled reminders enter the list once their time
  has passed (the app keeps its last plan, so ones that fired while it was closed come in with their time on the next
  start). Entries older than 30 days or beyond the newest 200 are deleted; a cleared entry stays cleared. Not in
  backups.
- The widgets draw from a JSON feed the app writes (`WidgetFeed`), which also carries the clock format, so they
  follow the settings with the app closed.

## API

All `/v1` routes need `Authorization: Bearer <Supabase access token>`; on a 401 the apps refresh once, then sign out.
Errors are `application/problem+json`. Each account has rate limits (`429` above them): 600 requests a minute
overall, 30 connector calls (connect, disconnect, sync now, Artemis links) per 10 minutes, 5 TUMonline token requests
an hour; see [deploy/README.md](../deploy/README.md#security).

| Route | |
|---|---|
| `GET /health` | Liveness |
| `GET /version` | Server build (no token) |
| `GET /auth-config` | `{ "supabaseUrl" }`: where the apps sign in for this server (no token) |
| `GET /v1/me` | Signed-in user |
| `POST /v1/sync/push` | Push outbox mutations (idempotent by mutation id) |
| `GET /v1/sync/changes?since=&limit=` | Pull records changed after a cursor |
| `GET /v1/connectors` | Connector states |
| `PUT /v1/connectors/{source}` | Connect with `{ "secret": "<export URL or token>" }` |
| `DELETE /v1/connectors/{source}` | Disconnect |
| `POST /v1/connectors/{source}/sync` | Sync now |
| `POST /v1/connectors/tumonline/token-request` | Ask TUMonline for a token for a TUM ID; you confirm it in TUMonline |
| `PUT /v1/connectors/artemis/course` | Set or remove one course's Artemis calendar link |
| `GET /v1/tumlive/watch/{slug}/{streamId}` | Freshly signed stream URLs for a TUM Live recording |
| `GET`, `POST`, `DELETE /v1/calendar-feed` | The calendar subscription link: show, make a new one (the old one stops working), turn off |
| `GET /feed/{token}.ics` | The subscription itself, iCalendar (no token header; the secret is the path) |
