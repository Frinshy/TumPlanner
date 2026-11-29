# TumPlanner: feature plan

A personal study app for the TUM Informatik B.Sc. It brings TUMonline, Moodle, Artemis, TUM Live and your notes (Obsidian, GoodNotes) into one place: see your lectures, watch recordings, track what you watched and see what you still need to do.

- **Clients:** Android, Web (wasmJs) and Desktop (JVM), all from one Compose Multiplatform codebase.
- **Backend:** Ktor on an EU VPS. It runs the connectors and serves one REST API to all clients.
- **Auth and database:** Supabase (Google sign-in, managed Postgres in the EU).
- **Offline:** full offline sync on Android and desktop; web later.
- **Design:** Material 3 Expressive.
- **Users:** only you at first.

This plan replaces the old `ROADMAP.md`. Progress is tracked in §6. API findings were checked on 2026-11-22. Each finding is marked **verified** (checked against a live server, official docs or current source code) or **unverified** (still to be proven in a spike).

---

## 1. Decisions

| # | Topic | Decision |
|---|---|---|
| 1 | Scope | This plan replaces the old roadmap. The Zulip connector is dropped for now. Obsidian stays, GoodNotes is new |
| 2 | Sign-in to TumPlanner | Supabase Auth with Google. Ktor checks the Supabase JWT (JWKS) |
| 3 | Database | Supabase Postgres (EU region). Ktor is the only DB client. Local Postgres in Docker for dev and tests |
| 4 | Hosting | EU VPS with Docker Compose: Ktor, Caddy (TLS), Syncthing (Obsidian vault copy), WebDAV (GoodNotes backups) |
| 5 | Offline | Full offline sync on Android and desktop (local DB, outbox, server change log). Web is online-only at first |
| 6 | TUM password | **Never stored.** TUM's rules forbid it (see §3). Use tokens where they exist; otherwise keep only session cookies |
| 7 | Moodle | Deadlines from the official calendar export only. **No scraping.** Files and announcements are skipped until TUM offers an allowed way |

---

## 2. Integration research

### Summary

| Source | API for students? | How we connect | What we store | Re-login | Verdict |
|---|---|---|---|---|---|
| TUMonline | Yes: token web services (`wbservicesbasic.*`) | Server calls the XML API | TUMonline token you confirm in TUMonline | No (until you revoke it) | ✅ Best one |
| TUMonline (alternative) | Personal iCal feed ("Veröffentlichen") | Server imports the feed | Secret feed URL | No | ✅ Fallback |
| TUM Live | Yes: GoCast API v2 (JSON) | Server calls the API; clients play video | Session cookie (7 days) | About weekly (spike: does the session renew?) | ✅ Has watch progress built in |
| Artemis | Official calendar subscription per course (`/api/calendar/courses/{id}/calendar-events-ics?token=…`) | Server reads the iCal feeds | Secret subscription URLs, one per course | No | ⚠️ Deadlines, exams, tutorials only |
| Moodle | No: the mobile web service is disabled at TUM | Official calendar export | Secret export URL | No | ⚠️ Deadlines only |
| Obsidian | Plain files | Syncthing copy on the VPS; desktop reads the local vault | Index and text | n/a | ✅ |
| GoodNotes | No API, but Auto Backup as PDF to WebDAV, Google Drive, Dropbox or OneDrive | Auto Backup to a WebDAV folder on our VPS | PDFs and an index | n/a | ✅ Read-only |

### TUMonline (campus.tum.de)

- **API (verified in source):** `https://campus.tum.de/tumonline/wbservicesbasic.<name>?pToken=<token>`, XML responses. The current TUM Campus App (`TUM-Dev/campus_flutter`) uses it today.
- **Token flow:** `wbservicesbasic.requestToken?pUsername=<TUM ID>&pTokenName=<name>` creates a token. You then confirm it in TUMonline (token management) and choose which data it may read. No password, no 2FA prompt.
- **Verified live (2026-11-22, spike 3):**
  - `requestToken` returns `<token>` (32 hex) plus a note that it is inactive. `isTokenConfirmed` returns `<confirmed>false|true</confirmed>`.
  - `kalender` covers the current semester (Oct to Feb). Each `<event>` has `nr`, `status` (`FT`), `url` (`lv.detail?cLvNr=<LV number>`), `title`, `description`, `dtstart`/`dtend` (`yyyy-MM-dd HH:mm:ss`, Berlin time) and `location`.
  - Title format: `<name> (<module code>) <type>`, for example `Diskrete Strukturen (IN0015) VO`. Tutorials carry `Übungen zu …` and group suffixes. Exams carry type `FA` and no module code.
  - `description` holds `fix; Abhaltung;` (a normal session) or `fix; Prüfungstermin;` (an exam). An optional third part is free text such as `Videoübertragung aus MW 0001`.
  - One slot appears once per room: video overflow rooms, and up to 7 halls for an exam. 178 rows became 135 events.
  - `location` ends with the room code in parentheses (`5602.EG.001`), usable for NavigaTUM.
  - `noten` returned an empty `<rowset>` (no grades yet). `veranstaltungenEigene` returned `<error>`: "Kalenderabruf temporär nicht möglich". Retry later.
  - Errors are `<error><message>…</message></error>` with HTTP 200.
- **Useful endpoints:**
  - `kalender` (personal calendar: lectures, tutorials, exams)
  - `veranstaltungenEigene` (your courses)
  - `veranstaltungenDetails` / `veranstaltungenTermine` (`pLVNr`)
  - `noten` (grades)
  - `id` (identity)
- **Fallback (verified):** the personal iCal feed from the calendar's "Veröffentlichen" button. `cal.tum.app` (TUM-Dev CalendarProxy) shows useful clean-ups: short course names, one event per slot instead of one per room, better locations.
- **Risk:** this API is not documented for third parties. Keep the iCal path working as a fallback.

### TUM Live (live.rbg.tum.de, open-source GoCast)

- **API (verified in source, `TUM-Dev/gocast` branch `dev`):** v1 REST is deleted. The current API is v2 (Protobuf/Connect, JSON under `/api/v2`). Endpoints we need:
  - `GET /courses/enrolled`: your courses for a semester.
  - `getCourseBySlug`: the lectures of a course.
  - `GET /streams/{slug}/{id}/watch`: signed HLS playlist URLs, downloads, attachments and your progress.
  - `GET /progress`: your watch progress for many streams at once.
  - `PATCH /progress/{stream_id}` with `{progress, watched?}`: saves progress and sets or clears the watched mark.
  - Bookmarks, video sections (chapters), subtitles and subtitle search.
- **Big win:** TUM Live already stores progress and a "watched" flag per lecture. The app and the TUM Live website stay in sync.
- **Auth (verified in source):**
  - Login is the TUM ID + password form, or TUM SSO (SAML, with your 2FA).
  - Either sets a `jwt` session cookie valid for **7 days**.
  - A `POST` token endpoint turns the session into a 15-minute bearer token.
  - API keys exist only for integrations a course admin approves, so they don't work for us.
- **How we log in:** an in-app login window (TUM SSO, so 2FA works). The app takes only the session cookie and hands it to the server. Unverified: whether the session renews when used. If not, you reconnect about once a week with one tap.
- **Playback:**
  - Android: Media3/ExoPlayer.
  - Desktop: a VLC-based or native player library.
  - Web: hls.js.
  - KMP libraries to evaluate: `kdroidFilter/ComposeMediaPlayer`, `Chaintech-Network/ComposeMultiplatformMediaPlayer`.
  - **Unverified:** whether the video server allows playback from our web app's domain (CORS). Fallback: embed TUM Live's player, or open TUM Live.

### Artemis (artemis.tum.de)

- **Instance (verified via `/management/info`):** Artemis 10.7. Login options: LDAP (TUM ID + password), OIDC "TUM Login" and passkeys. Artemis' own Android/iOS apps are supported.
- **Session lifetime (verified, Artemis security docs, TUM settings):** 3 days by default, 10 days with "remember me", **30 days with a passkey**, renewable up to 180 days.
- **No personal access tokens** for students.
- **How we log in:** an in-app login window. Passkey login gives the longest session; TUM SSO with 2FA also works. The app takes only the session cookie and hands it to the server, which uses it for syncing. Unverified: whether a passkey login can run in an in-app window on every platform, and how the renewal works.
- **API:** REST under `/api/...`, not versioned and not public; paths move between releases. Hide it behind one `ArtemisClient` and record real responses as test fixtures.
- **Data we want (paths unverified):**
  - Courses with dashboard data.
  - Exercises with release and due dates, submission state and score.
  - Lectures and lecture units (slides, video units that often link to TUM Live).
  - Lecture-unit completion.
  - Exams and tutorial groups.

### Moodle (www.moodle.tum.de)

- **Verified:** `tool_mobile_get_public_config` reports `enablewebservices: 1` but `enablemobilewebservice: 0`. Students cannot get a Moodle app token, so the Moodle REST API is closed to us. Login is Shibboleth only.
- **What we use:** the calendar export (Moodle calendar → "Export calendar"). This is a built-in Moodle feature, not scraping. The URL carries its own `authtoken`, so no session or password is involved. It contains deadlines (assignments, quizzes, other dated activities). Unverified: exactly which events TUM courses put in it.
- **What we skip: files and announcements.** The only way would be to read Moodle's HTML pages with your login session (scraping). TUM switched off the API on purpose, the session needs your SSO login, and it would break whenever the Moodle theme changes. **Not doing it.**
  - The course hub links straight to the Moodle course page instead.
  - To revisit later, ask `moodle@tum.de` whether personal API access (mobile web service) can be enabled, or whether automated reading is allowed.

### Obsidian

- The vault syncs to the VPS with **Syncthing**. The server only reads it: it builds an index (title, tags, links, headings, text) for search and links notes to courses by folder.
- The desktop app can also read the local vault folder directly.
- **Read-only.** The server never writes into the vault, so Syncthing never sees two writers.
- Folders listed in a `.tumplannerignore` file are skipped.

### GoodNotes

- **Verified (GoodNotes support docs):** Auto Backup copies your notebooks one way to WebDAV, Google Drive, Dropbox or OneDrive, as PDF and/or GoodNotes files.
  - It runs on iOS/iPadOS only.
  - It runs about every 12 h in the background, or every 1–2 min with "Increase Auto Backup frequency" while GoodNotes is open.
  - Deleting a notebook does not delete its backup.
- **Plan:** point Auto Backup at a **WebDAV folder on our VPS** (format: PDF). No Google or Dropbox API is needed.
  - The server indexes the PDFs (name, folder, pages, modified date) and links them to courses by folder name.
  - The apps show a course's notebooks in the course hub and open the PDF.
- **Later:** searchable handwriting through OCR of the PDFs.
- **Unverified:** that GoodNotes accepts our WebDAV server (spike with a test folder first).

### Free extras (no auth)

- **NavigaTUM API:** room to building, map and directions.
- **TUM Eat API:** Mensa menus (optional).

### Rules

- Poll gently: TUMonline and Moodle iCal every 1–6 h, Artemis and TUM Live every 15–60 min, plus a manual "sync now".
- Personal use only. Never share downloaded videos, slides or notes.

---

## 3. Credentials

**TUM's rule (verified, TUM IT "Weitergabe von Zugangsdaten"):** storing your TUM password in third-party apps or services is not allowed (Benutzungsrichtlinien §4 (3) 3 a). Only local storage in your browser or mail app is OK. Silent re-login would also fail as soon as 2FA asks for a code. So **TumPlanner never stores your TUM password.**

| Source | Credential | How you connect |
|---|---|---|
| TUMonline | API token | The app requests the token; you confirm it once in TUMonline |
| Moodle | Calendar export URL | Paste it once |
| TUM Live | Session cookie | In-app login window (TUM SSO with 2FA) |
| Artemis | Calendar subscription URL per course | Paste it in each course's settings; its tasks and events land in that course |
| Obsidian, GoodNotes | None (files on our VPS) | One-time Syncthing and WebDAV setup |

- **In-app login window:** Android and desktop open a login window (Android WebView or Custom Tab; desktop embedded browser) and take only the session cookie. The password goes straight to TUM, never through our code.
  - The web client cannot read another site's cookies. On the web you connect TUM Live from the Android or desktop app once; the web app then uses the same server-side session.
- **Storage:** all tokens and cookies are encrypted with AES-GCM before they reach the database. The key lives only in the VPS environment, never in Supabase.
- **Connector status:** `ok` → `degraded` (errors, back off) → `needs_reauth`. When a session expires you get a notification with a one-tap reconnect. All data stays visible meanwhile.
- **Data safety:** items that disappear at the source are archived, never deleted. A sync that suddenly returns almost nothing (for example, 0 courses) counts as an error.

---

## 4. Features

### F1 Today (home)
- Today's lectures and tutorials with room (NavigaTUM link) and "starts in 12 min".
- The next deadlines across Artemis and Moodle.
- "Continue watching": recordings you started but did not finish.
- Backlog counter: "5 recorded lectures not watched yet".
- Connector status chips.

### F2 Calendar
- Agenda, day and week views.
- Event types: lectures, tutorials and exams from TUMonline; deadlines from Artemis and Moodle; your own events.
- Filter or hide courses.
- Cleaned-up titles (short course names) and one event per slot instead of one per room.

### F3 Course hub
- One page per course that merges TUMonline, Artemis, Moodle (link and deadlines), TUM Live and your notes (Obsidian notes, GoodNotes notebooks).
- Automatic matching by TUMonline course number and name, with manual override.
- Course colour, ECTS, links out to each source.

### F4 Lectures and recordings
- Per course: every lecture with date, title and status (upcoming, live now, recorded, watched, partly watched with %).
- In-app player:
  - Resume position, playback speed and chapters.
  - Subtitles and keyboard shortcuts.
  - Progress is written back to TUM Live.
- Mark as watched or unwatched; bookmarks with notes at a timestamp.
- **Backlog view:** recorded lectures you have not watched, oldest first, with total hours.
- Lecture slides from Artemis next to the video; your notes for that lecture one tap away.

### F5 To-do (what to work on)
- One list built from:
  - Artemis exercises (due date, submitted or not, score).
  - Moodle deadlines.
  - Lectures to catch up on.
  - Your own tasks.
- **Source-owned** fields (title, due date, score) come from sync and are read-only.
- **User-owned** fields (priority, estimate, notes, done, tags) are never touched by sync.
- Views: due soon, by course, overdue, done.

### F6 Notes
- Search across Obsidian notes and GoodNotes notebook names (handwriting search later).
- Per-course list of notes and notebooks; open Obsidian notes rendered as Markdown, GoodNotes notebooks as PDFs.
- Link a note to a lecture or task.

### F7 Progress and grades
- Artemis scores per course and exercise, with the points still possible.
- TUMonline grades.
- ECTS tracker towards 180 ECTS for the B.Sc. Informatik, with a weighted grade average.

### F8 Notifications
- Deadline reminders (default 24 h and 2 h before). These are also scheduled on the device, so they fire offline.
- New recording available.
- New Artemis exercise.
- Connector needs reconnect.

### Later
- Weekly planner: suggests time blocks for the backlog and exercises around your timetable, plus a weekly review.
- OCR search in GoodNotes PDFs.
- Moodle files and announcements, only if TUM allows a way.
- Zulip.
- Mensa.
- Offline video download, only where TUM Live allows downloads.

---

## 5. Architecture

### Modules
- `shared`: models, sync engine, API client.
- `composeApp`: UI for Android, desktop and wasmJs.
- `androidApp`: thin Android application module (AGP 9 rule).
- `server`: Ktor.

### Server
- Ktor 3, kotlinx.serialization, plain JDBC with HikariCP, Flyway.
- All tables live in schema `app`, with RLS on and no policies. Supabase exposes only `public` through its Data API, so the app data stays reachable only through Ktor.
- Supabase Postgres through the session-mode pooler.
- Job scheduler for connector polling.
- REST `/v1` with `application/problem+json` errors.

### Connectors
- One interface (`sync()`, `status()`).
- They emit normalized `Course`, `Event`, `Lecture`, `Recording`, `Task`, `Grade` and `Note` records.
- Each record carries an `ExternalRef(source, externalId, url)` used for upserts.

### Offline sync (full)
- **Model:** server-authoritative change log plus a client outbox (no CRDTs).
- **Records:** every record has a client-generated UUID, a server sequence number (`server_seq`) and a tombstone instead of a hard delete.
- **Writes:**
  - Every user edit is saved as a field-level patch in the outbox, in the same transaction as the local change.
  - Patches are sent in order, idempotent by mutation id, and retried with backoff.
- **Sync cycle:** push the outbox → pull `GET /v1/changes?since=<cursor>` → apply.
  - Triggers: app start, reconnect, a server "changed" ping (SSE), a timer, "sync now".
- **Conflicts (field-level):**
  - Source-owned fields can only be changed by connectors.
  - User fields: last write wins, ordered by a hybrid logical clock (device clocks are not trusted).
  - Tags: concurrent adds from two devices both survive.
  - "Done" is sticky.
  - Delete beats edit, with restore for 30 days.
  - Long text keeps a conflict copy instead of losing an edit.
- **Long offline periods:**
  - An old cursor or an incompatible schema triggers a full snapshot plus a replay of the outbox.
  - An expired login keeps the outbox and asks you to sign in again.
- **Proof:** a deterministic simulation test runs in CI: many simulated clients, random edits, network splits, clock skew, duplicate and dropped requests. All clients must end up identical with no lost edit.
- **Reuse:** the earlier sync prototype and simulation are in git history (`4682cd2`).
- **Watch progress:** saved locally and in the outbox, then forwarded by the server to TUM Live.

### Video
Clients stream directly from TUM Live using signed URLs that the server fetches.

### Design
- Material 3 Expressive through CMP `material3` `1.13.0-beta02`. The earlier spike showed the components compile on all targets; it is in git history at `0df582a`.
- Adaptive layout with `NavigationSuiteScaffold` and list-detail.
- Dynamic colour on Android 12+, one colour per course, dark mode, reduced motion.

### Platform differences

| | Android | Desktop | Web |
|---|---|---|---|
| Offline + local DB | ✅ JSON snapshot | ✅ JSON snapshot | ✅ localStorage + service worker |
| Connect TUM Live | In-app login window | In-app login window | Via Android/desktop |
| Obsidian | Server index | Local vault + server index | Server index |
| Notifications | Local + push | OS notifications | Web Notifications |

---

## 6. Order of work

### Phase 0: spikes (each with your real account; record fixtures; each ends with go / no-go / fallback)
1. **TUM Live:** log in through an in-app window, take the cookie, mint a bearer token, list courses and lectures, read and write progress. Find out whether the session renews.
2. **Artemis:** passkey and SSO login through an in-app window, session lifetime and renewal, the real endpoint paths for courses, exercises, lectures, units and completion.
3. **TUMonline:** request, confirm and use a token (`kalender`, `veranstaltungenEigene`, `noten`); compare with the iCal feed.
4. **Moodle:** check what the calendar export contains this semester.
5. **Video playback:** one HLS URL on Android, desktop and web (CORS); choose a player library.
6. **GoodNotes:** Auto Backup to a test WebDAV folder on the VPS.
7. **Supabase:** Google sign-in on Android, desktop (loopback redirect) and wasmJs; JWT checks in Ktor.
8. **Course matching:** match your current courses across all sources.

### Phase 1: MVP

Done so far:
- Skeleton: Gradle, CI, ktlint, detekt.
- Sync engine in `shared`:
  - Generic records: a connector-owned `source` part and a user-owned CRDT part.
  - HLC, outbox, pull cursor.
  - Simulation test: 3,000 seeded runs with dropped requests, lost responses, duplicates, offline clients, restarts and connector writes, plus a negative control.
- Server:
  - Supabase JWT check via JWKS (ES256), with an email allow-list.
  - `/v1/sync/push` and `/v1/sync/changes`.
  - Connector service: AES-GCM secrets, scheduler with backoff, `NEEDS_REAUTH` state, archive-not-delete, and a guard against empty results.
  - Moodle iCal and TUMonline iCal connectors.
  - Tests against real Postgres (Testcontainers).
- Clients:
  - Ktor API client and Supabase email/password sign-in with token refresh; the session survives restarts.
  - Offline store: a JSON snapshot written atomically after every change (file on Android and desktop, localStorage on web).
    Enough for a few thousand records; SQLDelight only if that stops being true.
  - Screens: sign-in, F1 Today, F2 Calendar (week agenda), F5 To-do (open, overdue, done, own tasks, important), Connections.

- Deploy stack in `deploy/`: Caddy (TLS, web app and API on one origin), server, WebDAV for GoodNotes, Syncthing.
  `deploy/deploy.sh` builds locally and rsyncs to the VPS. The whole stack passed a smoke test against a local Postgres.

- TUMonline token connector: the server requests the token from the TUM ID, and a `PENDING` state polls until the user confirms it.
  It merges room copies and reads the module code, LV number, room codes and session type. The iCal link stays as a fallback.

- Course matching: TUMonline emits one `course` per module code. The shared `CourseMatcher` links events and tasks by code,
  code in the name, normalised name, acronym (Moodle's `DS 26/27`) and word overlap, and only when exactly one course fits.
  The user can override per task (a course, none, or back to automatic). Courses screen (F3, first cut) shows sessions and open tasks per course.

- Calendar (F2): agenda, day and week views; the week grid places overlapping sessions side by side and skips empty weekends.
  Narrow columns show the course short name (automatic initials like `DS`, editable per course).
  Tapping a session opens its rooms with NavigaTUM links and lets you hide the session, the whole series
  (stored as tags on the synced `pref:calendar` record, so later sessions stay hidden too) or the course.
  A "Hidden" chip shows hidden sessions again. Hiding a course keeps its tasks.

- Own events (F2): create, edit and delete your own calendar entries (title, date, time or all day, place).
  They are user-only records in the `event` collection and sync like everything else.
- To-do views (F5): "Due soon" (next 7 days), "By course" grouping, and a "Catch up" list of unwatched recordings.
  Tapping a task opens its details: time estimate (with a total per list), notes, course, and title and due date for own tasks.
- Conflict copy for notes: each edit carries the stamp it started from (`Mutation.bases`). When the server sees a
  concurrent edit of a long text field, the newer text wins and the older one is kept as `notes_conflict_<stamp>`.
  The app shows it with "Keep both", "Use this one" and "Discard".
- TUM Live connector (GoCast API v2): recordings of the current semester's courses with TUM Live's own progress and
  watched mark. Marking watched in the app works offline; the server forwards it with `PATCH /progress/{id}` and then
  clears the app's mark, so TUM Live stays the truth.
- Artemis connector: `GET /api/course/courses/for-dashboard` gives exercises with due date, submission and score as tasks.
  A renewed session cookie from Artemis replaces the stored one.
- Login window ("Log in with TUM"): one run logs in to Artemis, then TUM Live, in an embedded browser on TUM's own
  pages, and takes each `jwt` cookie (HttpOnly included) for the server. After the first site TUM login remembers you,
  so the second is one click. Android uses the system WebView; desktop uses JavaFX WebView (WebKit, shipped as a
  library, so nothing downloads at runtime; an embedded Chromium via KCEF crashed on JetBrains Runtime).
  JavaFX cannot run Artemis' web app (no WebAssembly, no `crypto.subtle`), so the window opens the login links
  directly: `artemis.tum.de/oauth2/authorization/oidc?rememberMe=true` (Artemis sets the cookie server-side in
  `OIDCAuthenticationSuccessHandler`) and `live.rbg.tum.de/saml/out`. Both render TUM's Shibboleth page fine
  (checked 2026-11-23); passkeys don't work there, password plus 2FA does. Live TUM Live runs GoCast `v1.17.4`. The web app cannot read other sites' cookies, so it keeps the paste
  fallback and points to the apps. Paths and fields are checked against the source code (GoCast `dev`,
  Artemis `10.7`) and, after the first real login on 2026-11-23, against the live servers.
- Recording player (F4, first cut): tapping a recording opens it in the app. The server fetches signed stream URLs
  with the stored session (`GET /v1/tumlive/watch/{slug}/{streamId}` → GoCast `/streams/{slug}/{id}/watch` and
  `/sections`); clients stream straight from `edge.live.rbg.tum.de` (HLS, MPEG-TS H.264/AAC, signature in the query,
  about 7 h, `Access-Control-Allow-Origin: *`). Players: Media3 ExoPlayer on Android, JavaFX Media on desktop (no new
  dependency; checked with a real 1080p recording, seeking included), `<video>` plus hls.js on the web (native HLS
  where the browser has it). Own controls: resume, ±10 s, speed 1–2× (remembered), chapters, view switch
  (combined/slides/camera), "skip silence" from TUM Live's silence list, the lecturer's cut, keys Space/K, ←/→, J/L.
  The position is saved every 15 s, on pause and on close as user field `position`, forwarded to TUM Live with
  `PATCH /progress/{id}` like `watched`; past 90 % the recording counts as watched.
- Artemis lectures (F3/F4): the Artemis sync also reads `lectures-for-overview` and each lecture's `details` and emits
  one `unit` record per released unit (slides, text, link; exercise units are already tasks), with Artemis'
  `completed` mark. Ticking it in the app is forwarded with `POST …/lecture-units/{id}/completion` and then cleared.
  Slides are the student PDF (`/api/core/files/attachments/attachment-video-units/{id}/student/…`, checked live);
  the app asks the server for a 10-minute link (`POST /v1/artemis/units/{id}/link` → `GET /v1/files/{token}`, no
  login, token in memory only) and opens it in the system PDF viewer or browser. Courses lists units per lecture;
  the player shows the slides of the lecture week the recording falls in.
- **No Artemis or Moodle session (2026-11-24):** a second browser session on Artemis or Moodle can look like
  cheating during online exams, so TumPlanner holds none. Moodle uses its calendar export; Artemis uses one calendar
  subscription per course. Exercise due dates become tasks, exams and tutorial sessions become events; lectures stay
  TUMonline's. Dropped with the session: Artemis scores and submitted state, lecture units, slides and the completed
  write-back. An Artemis cookie stored by an older server version shows as `NEEDS_REAUTH` until the links are pasted.
- **Artemis link per course (2026-11-25):** each course's settings take its Artemis calendar link
  (`PUT /v1/connectors/artemis/course`). The server stores `<course id> <url>` lines and tags tasks and events with
  that course id, so they show in the course without name matching. The status record lists linked courses (never the
  token) for the course page's "Open in Artemis".
- The server cannot run this login itself: TUM login would need the password and 2FA on our side, which TUM
  rules forbid. It stores the sessions encrypted, keeps Artemis' renewed cookie and flags expiry as `NEEDS_REAUTH`.

Still to do in Phase 1:
- First real deploy (needs the VPS, domains and Supabase credentials in the VPS `.env`).
- Google sign-in (needs OAuth client IDs).
- TUMonline courses and grades once `veranstaltungenEigene` and `noten` return data.
- Player extras: subtitles (`/streams/{slug}/{id}/subtitles/{lang}`, none offered yet for current courses),
  bookmarks with notes, seek thumbnails; Android back button closes the player.

### Phase 2
Done so far:
- F7 Progress (first cut): a Progress tab with ECTS towards 180 and the ECTS-weighted average of passed modules (a
  plain mean, not TUM's official rounding), Artemis points per course (graded points so far against what was
  reachable, points still open, bonus; from `maxPoints` and `includedInOverallScore`), and modules the user enters
  (user-only `grade` records: title, ECTS, grade, semester, course). TUMonline `noten` was still empty on
  2026-11-23 and `veranstaltungenEigene` still answers "Kalenderabruf temporär nicht möglich"; once grades come,
  they can fill these entries.

- F8 Notifications (first cut): deadline reminders 24 h and 2 h before open deadlines in the next two weeks; news
  for new recordings and Artemis exercises and for sources that need a new login (the first sync only records a
  baseline, so a fresh install stays quiet). Per-device switches in Connections. Android schedules inexact alarms
  (AlarmManager, no exact-alarm permission), so reminders fire with the app closed; after a reboot they come back
  when the app next starts. Desktop (`notify-send`, `osascript`, else the system tray) and web (Notification API,
  permission button) fire only while the app runs. No server push yet.

- Player: Android back and Esc close it; bookmarks with a note at a timestamp (user-only `bookmark` records, one per
  bookmark so adds from two devices both stay), shown in the player and tappable to jump there.
- Desktop packaging: `./gradlew :composeApp:createDistributable` builds a portable app folder with a trimmed
  runtime (modules from `suggestRuntimeModules`) and JavaFX, about 240 MB; it started and loaded data on Linux.
  `packageDeb`/`packageMsi`/`packageDmg` build only on their own OS (jpackage); the CI `installers` job builds all
  three on Linux, Windows and macOS runners (unsigned). App icon: `tools/make-icon.py` draws it (calendar with a check
  mark in the theme's purple) and writes the installer icons (`composeApp/icons`), the window and web favicon icon
  and the Android launcher sizes.

Still to do in Phase 2:
- Obsidian and GoodNotes connectors and F6 Notes (need the VPS for Syncthing and WebDAV; the desktop app can read
  a local vault first; skipped for now), push notifications from the server, desktop installers.

### Feature ideas (parked)
Waiting on access or a decision; picked up when the blocker goes away.
- VPS deploy (SSH, domains, VPS `.env`), then push notifications from the server.
- GoodNotes via WebDAV on the VPS (spike first: does Auto Backup accept our WebDAV?).
- Obsidian: local vault on desktop first, then the server index via Syncthing.
- Google sign-in (OAuth client IDs).
- TUMonline courses and grades once `veranstaltungenEigene` and `noten` answer.
- Player: subtitles (no current course offers any yet), seek thumbnails (GoCast sprites).
- Signed installers (Windows code signing, macOS notarization); an adaptive Android icon.
- Artemis personal access tokens instead of cookies, if TUM turns on "agent access".

### Phase 3
- Weekly planner and the "Later" list.

### Phase 4: making the app better (planned 2026-11-27)
Ideas from a review of the whole app. TUM-specific extras (Mensa menu, MVG departures, campus clash warnings) are
left out for now. In order of value.

Done so far (first cut, 2026-11-27): 1 Plan my week, 2 catch-up in hours, 3 offline recordings on Android
(built and tested by unit tests; offline playback still needs a check on a real phone); 4 exam prep on the course
page (revised weeks are `revised:<monday>` tags on the course record); 5 grade bonus, TUM's truncated average and
the average the remaining ECTS need (Artemis points went with the Artemis session, so the bonus is entered by hand);
7 quick add: "+ DS sheet 4 fri 14 !" in the search palette; 8 repeating own events (stored as copies sharing a
`repeatId`, so each can change on its own), repeating own tasks (done makes the next) and task checklists; 6 study
timer (header button on every tab; free or 25/50 min focus that ends with a notification, also with the app closed on
Android; sessions are user-only `study` records; Progress shows the week per course against ECTS × 30 h / 15 weeks);
9 calendar feed (`/feed/<token>.ics`, built from the synced records with the shared views, so hidden sessions stay
hidden; open deadlines as 15 min blocks ending at the due time; Settings → Calendar apps); 10 morning summary
(Settings → Notifications; planned 3 mornings ahead with each day's text, so it comes without opening the app); 11 "only this
semester" (synced switch on `pref:calendar`; winter 1 Oct–31 Mar, summer 1 Apr–30 Sep; filters lists, not the calendar); 12 activity heatmap
and streak in Progress (tasks from the stamp of their done mark, so history counts too; recordings from `activity`
day records tagged when finished, from now on; study time from the timer); 13 Android launcher shortcuts
("Add task", "Continue watching") and a Quick Settings tile that starts a 25 min focus block or stops the timer; 14 installable web app
(manifest, 192/512 icons, `sw.js` keeps the app's files network-first so it starts offline; API, auth and feed never cached); 15 export and import
of everything the user owns as one JSON file (`Backup` in shared; import merges as edits and never deletes). All of
Phase 4 has a first cut; still to check on real devices: offline playback, the tile and shortcuts, the installed web app.

**Top picks**
1. **Plan my week.** A "Plan my week" action in the calendar fills the free time of the shown week with work
   blocks: open tasks (their time estimate, else 1 h) and recordings to watch (time left at the user's playback
   speed). Deadlines go first, then important tasks, then the oldest recordings. Each block ends before its task's
   deadline. Long items split into blocks of at most 90 min. Blocks keep a 15 min gap around sessions, stay within
   working hours (9–20) and under a daily limit the user picks. The sheet shows the proposal by day; the user can
   leave out single blocks, then adds them as own events. These are linked to their task or recording (the
   `planFor` user field), take the course's colour and open it from the event details. Planning again replaces
   the earlier future blocks. The pure planner lives in `shared` (`StudyPlanner`) and has tests. Later: drag
   blocks in the week grid.
2. **Catch-up in hours.** The backlog shows time, not only a count: "4 h 20 min to watch, 2 h 55 min at 1.5×",
   from the speed the player remembers. A per-course breakdown with a bar for how much of each course is watched
   sits at the top of Lectures and on the course page.
3. **Offline recordings (Android).** Download a recording (Media3 `DownloadService`, HLS into a private cache)
   from the player or the lecture list. A downloaded recording plays without a network, and the player prefers
   the local copy. Downloads show progress, can be removed, and are removed automatically once watched (a
   setting). Position and watched marks still sync later through the outbox.

**Study and exams**
4. **Exam mode.** When an exam is less than 3 weeks away, its course card shows a countdown, the unwatched
   recordings before it and a revision checklist per lecture week (user-only `revision` records).
5. **What do I need?** In Progress: the grade needed in the exam for a target grade, with the Artemis bonus.
   Also switch the degree average to TUM's official rule (truncate after the first decimal).
6. **Study timer.** A focus or Pomodoro timer tied to a course. Sessions are user-only `session` records.
   Progress shows hours per course per week against the ECTS workload (1 ECTS ≈ 30 h).
7. **Quick add.** Natural-language input in the search palette: "DS sheet fri 14" → a task for that course, due
   Friday 14:00 (`CourseMatcher` picks the course).
8. **Recurring own events and tasks, and subtasks.** A repeat rule (weekly, every 2 weeks, until a date) on own
   events and tasks, and a checklist inside a task.

**UI and quality of life**
9. **ICS feed out.** A private, token-protected calendar URL from the server with deadlines, exams and own events
   (hidden sessions removed), to subscribe to in Google or Apple Calendar.
10. **Morning digest.** One notification each morning: today's sessions, what is due, catch-up time. Per-device
    switch and time.
11. **Semester rollover.** A semester switcher that archives last semester's courses, tasks and recordings.
12. **Activity heatmap and streak** in Progress: recordings watched and tasks done per day.
13. **Android extras.** App shortcuts ("Add task", "Continue last recording") and a Quick Settings tile for the
    study timer.
14. **Web PWA.** Service worker, offline cache and installable web app (the "web later" from the platform table).
15. **Export and backup.** All user data as one JSON file, and import from it.
