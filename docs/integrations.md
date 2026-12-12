# TUM integrations

How TumPlanner gets data from TUM's systems, what it stores, and why. Findings are from the services' source code,
official docs and the live servers (November 2026). None of these APIs is documented for third parties, so paths can
change; each connector sits behind one class in `server/src/main/kotlin/app/tumplanner/server/connectors/`.

## Summary

| Source | How TumPlanner connects | What the server stores | Re-login |
|---|---|---|---|
| TUMonline | Token web services (`wbservicesbasic.*`, XML); the personal iCal feed as a fallback | API token you confirm in TUMonline, or the feed URL | No, until you revoke the token |
| TUM Live | GoCast API v2 (JSON) | Session cookie from the in-app login window | About weekly (7-day session) |
| Artemis | Calendar subscription per course (iCal) | One subscription URL per course | No |
| Moodle | Calendar export (iCal) | Export URL | No |

## Your TUM password is never stored

TUM's rules forbid storing your TUM password in third-party apps or services (Benutzungsrichtlinien §4 (3) 3 a, see
TUM IT "Weitergabe von Zugangsdaten"). A silent re-login would also fail as soon as 2FA asks for a code. So
TumPlanner uses tokens and secret links where they exist, and otherwise only session cookies:

- **In-app login window** (TUM Live): Android uses the system WebView, desktop a JavaFX WebView. You log in on TUM's
  own pages; the app only takes the `jwt` session cookie and hands it to the server. The password never passes
  through TumPlanner's code. The web app cannot read another site's cookies, so you connect TUM Live from the
  Android or desktop app once; the web app then uses the same server-side session.
- **Storage:** tokens, links and cookies are encrypted with AES-GCM (`SECRETS_ENCRYPTION_KEY`) before they reach the
  database.
- **Connector status:** `OK` → `DEGRADED` (errors, with backoff) → `NEEDS_REAUTH`. Data stays visible meanwhile.
- **Data safety:** items that disappear at the source are archived, not deleted. A sync that suddenly returns almost
  nothing counts as an error.
- **Polling is gentle:** TUMonline and the calendar feeds every 2–3 hours, TUM Live every 30 minutes, plus a manual
  "sync now".

## TUMonline (campus.tum.de)

- **API:** `https://campus.tum.de/tumonline/wbservicesbasic.<name>?pToken=<token>`, XML responses. The TUM Campus App
  (`TUM-Dev/campus_flutter`) uses the same API.
- **Token flow:** `wbservicesbasic.requestToken?pUsername=<TUM ID>&pTokenName=<name>` creates an inactive token
  (32 hex characters). You confirm it in TUMonline's token management and choose what it may read; the server polls
  `isTokenConfirmed` until then. No password and no 2FA prompt.
- **`kalender`** covers the current semester. Each `<event>` has `nr`, `status`, `url` (`lv.detail?cLvNr=<LV number>`),
  `title`, `description`, `dtstart`/`dtend` (`yyyy-MM-dd HH:mm:ss`, Berlin time) and `location`.
  - Title format: `<name> (<module code>) <type>`, for example `Diskrete Strukturen (IN0015) VO`. Tutorials carry
    `Übungen zu …` and group suffixes. Exams carry type `FA` and no module code.
  - `description` holds `fix; Abhaltung;` (a normal session) or `fix; Prüfungstermin;` (an exam), optionally followed by
    free text such as `Videoübertragung aus MW 0001`.
  - One slot appears once per room (video overflow rooms, up to 7 halls for an exam). The connector merges them into
    one event per slot.
  - `location` ends with the room code in parentheses (`5602.EG.001`), which the app links to NavigaTUM.
- **Other endpoints:** `veranstaltungenEigene` (your courses), `veranstaltungenDetails` / `veranstaltungenTermine`
  (`pLVNr`), `noten` (grades), `id` (identity). Courses and grades are not used yet.
- **Errors** come back as `<error><message>…</message></error>` with HTTP 200.
- **Fallback:** the personal iCal feed from the calendar's "Veröffentlichen" button. `cal.tum.app` (TUM-Dev
  CalendarProxy) shows useful clean-ups: short course names, one event per slot, better locations.

## TUM Live (live.rbg.tum.de, GoCast)

- **API:** GoCast's v1 REST API is gone; v2 is Protobuf/Connect with JSON under `/api/v2`
  (`TUM-Dev/gocast`, branch `dev`).
  - `GET /courses/enrolled`: your courses for a semester.
  - `getCourseBySlug`: the lectures of a course.
  - `GET /streams/{slug}/{id}/watch`: signed HLS playlist URLs, downloads, attachments and your progress.
  - `GET /progress`: watch progress for many streams at once.
  - `PATCH /progress/{stream_id}` with `{progress, watched?}`: saves progress and sets or clears the watched mark.
  - Bookmarks, sections (chapters), subtitles.
- TUM Live stores progress and a "watched" flag per lecture, so the app writes both back and stays in sync with the
  website. Marks made offline are forwarded by the server and then cleared, so TUM Live stays the source of truth.
- **Auth:** the TUM login form or TUM SSO (SAML, with 2FA) sets a `jwt` session cookie valid for 7 days. API keys
  exist only for integrations a course admin approves.
- **Playback:** the server fetches the signed stream URLs with the stored session; clients stream straight from
  `edge.live.rbg.tum.de` (HLS, MPEG-TS H.264/AAC, signature in the query, valid for hours,
  `Access-Control-Allow-Origin: *`). Players: Media3 ExoPlayer on Android, libmpv on desktop (pitch-preserving
  speed), `<video>` with hls.js on the web.

## Artemis (artemis.tum.de)

- TumPlanner holds **no Artemis session**: a second browser session on Artemis can look like cheating during online
  exams. Instead it reads Artemis' official calendar subscription, one per course:
  `/api/calendar/courses/{id}/calendar-events-ics?token=…`.
- You paste each course's link in that course's settings. Exercise due dates become tasks; exams and tutorial
  sessions become events, tagged with the course so no name matching is needed.
- What this leaves out: scores, submission state, lecture units and slides. Those would need the session.
- For reference: Artemis has no personal access tokens for students. Its session lasts 3 days by default, 10 with
  "remember me" and 30 with a passkey.

## Moodle (www.moodle.tum.de)

- The Moodle mobile web service is disabled at TUM (`tool_mobile_get_public_config` reports
  `enablemobilewebservice: 0`), so students cannot get an API token. Login is Shibboleth only.
- TumPlanner uses the calendar export (Moodle calendar → "Export calendar"), a built-in Moodle feature. The URL
  carries its own `authtoken`, so no session or password is involved. It contains deadlines of assignments, quizzes
  and other dated activities.
- Files and announcements are **not** read: the only way would be scraping Moodle's HTML with your SSO session.

## Not built yet

- **Obsidian:** read-only index of a vault (Syncthing copy on the server, or the local folder on desktop).
- **GoodNotes:** its Auto Backup (iOS/iPadOS) can copy notebooks as PDF to a WebDAV folder, which the server could
  index per course.
- **Free extras without login:** NavigaTUM (rooms, maps; already used for links) and the TUM Eat API (Mensa menus).
