# TumPlanner

A study planner for students at the Technical University of Munich. TumPlanner brings TUMonline, TUM Live, Artemis
and Moodle into one app: your timetable, lecture recordings, deadlines and exams in one place, with progress
tracking and planning on top. It runs on Android, desktop (Linux, Windows, macOS) and the web, works offline and
syncs through a small self-hosted server.

> TumPlanner is an independent project. It is not affiliated with or endorsed by the Technical University
> of Munich.

## Features

<p align="center">
  <img src="docs/screenshots/today.png" alt="Today on a phone: the lecture on now, counters, upcoming exams" width="23%">
  <img src="docs/screenshots/calendar.png" alt="Calendar agenda with lectures, a tutorial and Artemis deadlines" width="23%">
  <img src="docs/screenshots/tasks.png" alt="Tasks grouped into important, today and the next seven days" width="23%">
  <img src="docs/screenshots/lectures.png" alt="Lectures: hours behind per course and recordings to watch" width="23%">
</p>
<p align="center">
  <img src="docs/screenshots/desktop-today.png" alt="Today on desktop: schedule, exams, catch-up and due soon side by side" width="49%">
  <img src="docs/screenshots/desktop-calendar.png" alt="Calendar week grid on desktop" width="49%">
</p>
<p align="center"><sub>Rendered from made-up demo data.</sub></p>

- **Today:** the day's sessions with rooms (NavigaTUM links), deadlines due soon, recordings to continue, exam
  countdowns and a morning summary.
- **Calendar:** agenda, day and week views of TUMonline sessions and exams, Artemis and Moodle deadlines and your
  own (repeating) events. Hide single sessions, series or whole courses. Subscribe to it from any calendar app via a
  private iCalendar link.
- **Tasks:** Artemis exercises, Moodle deadlines and your own tasks in one list, with time estimates, checklists,
  repeats, notes and quick add (`DS sheet 4 fri 14 !`).
- **Lectures:** TUM Live recordings per course with an in-app player: resume, speed, chapters, skip silence,
  bookmarks, keyboard shortcuts. Watch progress syncs back to TUM Live. Offline downloads on Android.
- **Planning:** the backlog in hours at your playback speed, "Plan my week" to fill free time with work blocks, exam
  prep per course and a study timer.
- **Progress:** ECTS towards your degree, grade average, study time per course and an activity heatmap.
- **Android extras:** home-screen widgets, launcher shortcuts and a Quick Settings tile for the study timer.
- **Notifications:** deadline reminders, a morning summary and news about recordings, exercises and logins; the bell
  in every header lists the last 30 days of them, synced across your devices.
- **Customize:** focus lengths and Pomodoro-style breaks for the study timer, working hours and block lengths for
  planning, study targets per course, calendar view, week start and 12/24 h clock, player skip and autoplay, what
  Today shows, task defaults, your own reminder times (per task too), widget contents and an accent colour. Synced
  across your devices; theme, accent and notifications stay per device.
- **Your data:** offline-first with sync across devices, plus export and import of everything you own as one JSON
  file.

Your TUM password is never stored. TumPlanner uses TUMonline tokens, calendar export links and, for TUM Live, a
session cookie from TUM's own login page. See [docs/integrations.md](docs/integrations.md) for how each source is
connected.

## Install

Download the Android APK or a desktop installer (`.deb`, `.msi`, `.dmg`, unsigned) from [Releases](../../releases).
Besides the versioned releases, every push to `main` publishes a dev build as a prerelease; the newest 10 are kept.

The apps need a TumPlanner server to sign in to and sync with. There is no public one: run your own (see
[Self-hosting](#self-hosting)) and enter its address on the sign-in screen.

You don't have to install anything else: the server stack also serves the web app. Open your server's address in
a browser and, if you like, install it as a PWA ("Install app" in Chrome or Edge, "Add to Home Screen" on iOS and
Android). It then runs in its own window, works offline and syncs like the other apps. The one gap: the web app
can't connect TUM Live by itself, so you need the Android or desktop app once for that (see
[docs/integrations.md](docs/integrations.md)).

On Arch Linux and derivatives, `packaging/arch/install.sh` installs the desktop app as the pacman package
`tumplanner` (`--ci` uses the newest prerelease instead of building).

## Self-hosting

The server, the web app and a self-hosted Supabase (Postgres and Auth) run as one Docker Compose stack, on amd64 and
arm64. In an empty folder on a machine with Docker:

```sh
curl -fsSLO https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy/setup.sh && sh setup.sh
docker compose up -d
```

`setup.sh` asks for your address and generates the secrets. The stack can get its own HTTPS certificate, or sit
behind nginx, Caddy, Traefik, a Cloudflare Tunnel or Tailscale. See [deploy/README.md](deploy/README.md), including
[Security](deploy/README.md#security) (who may use your server, and why it should be HTTPS: on plain `http://` the
apps warn that the connection is not encrypted) and [Troubleshooting](deploy/README.md#troubleshooting).

## Development

Requirements: JDK 25, the Android SDK with platform `android-37.1`, and Docker (for the dev database and the
Testcontainers tests).

Sign-in uses Supabase Auth. For development, point `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` at a free
[Supabase](https://supabase.com) project, or at the address of a stack from [deploy/](deploy/README.md).

```sh
cp .env.example .env                # fill in DATABASE_PASSWORD, SECRETS_ENCRYPTION_KEY and the Supabase values
git config core.hooksPath .githooks # optional: gitleaks pre-commit hook
docker compose up -d postgres
./gradlew build                     # ktlint, detekt, all tests, Android debug build
set -a; . ./.env; set +a; ./gradlew :server:run
```

| Target | Command |
|---|---|
| Desktop | `./gradlew :composeApp:run` |
| Web | `./gradlew :composeApp:wasmJsBrowserDevelopmentRun` (http://localhost:8081, the origin in `ALLOWED_ORIGINS`) |
| Android | `./gradlew :androidApp:installDebug`, then `adb reverse tcp:8080 tcp:8080` so the device reaches the local server |

Debug builds of Compose stutter on real phones; use `installRelease` to judge performance. `./gradlew ktlintFormat`
fixes most style issues.

**Screenshots.** `./gradlew :composeApp:screenshots` renders the README screenshots (phone and desktop, dark theme)
from made-up demo data into `docs/screenshots`, without an account or network. The data is in
`composeApp/src/desktopTest/kotlin/app/tumplanner/screenshots/DemoData.kt`.

**Configuration.** The server reads its settings from the environment (see [.env.example](.env.example)). The apps
bake in `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` and `APP_API_URL` at build time, from the environment or `.env`.
Only public values belong there. Android and desktop users can also enter another server on the sign-in screen.

**Local data** lives in `~/.local/share/tumplanner` (Linux), `%APPDATA%\TumPlanner` (Windows),
`~/Library/Application Support/TumPlanner` (macOS), app-private storage on Android and `localStorage` on the web.

See [docs/architecture.md](docs/architecture.md) for the modules, package layout, sync design and the REST API.

**Releasing.** Set `app.version` in `gradle.properties`, commit, then push a matching tag:
`git tag v0.2.0 && git push origin v0.2.0`. CI builds, tests and publishes the release with the APK, the installers,
the server images and a list of the commits since the previous release.

## Contributing

Issues and pull requests are welcome. Please run `./gradlew build` before opening a pull request; CI runs the same
checks plus a gitleaks secret scan. Never commit real credentials: `.env` files are gitignored.

## License

[GPL-3.0](LICENSE). The bundled Roboto Flex font is under the
[SIL Open Font License](composeApp/src/commonMain/composeResources/files/licenses/RobotoFlex-OFL.txt).
