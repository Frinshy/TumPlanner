# TumPlanner

A study planner for students at the Technical University of Munich. TumPlanner brings TUMonline, TUM Live, Artemis
and Moodle into one app: your timetable, lecture recordings, deadlines and exams in one place, with progress
tracking and planning on top. It runs on Android, desktop (Linux, Windows, macOS) and the web, works offline and
syncs through a small self-hosted server.

> TumPlanner is an independent student project. It is not affiliated with or endorsed by the Technical University
> of Munich.

## Features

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
- **Your data:** offline-first with sync across devices, plus export and import of everything you own as one JSON
  file.

Your TUM password is never stored. TumPlanner uses TUMonline tokens, calendar export links and, for TUM Live, a
session cookie from TUM's own login page. See [docs/integrations.md](docs/integrations.md) for how each source is
connected.

## Install

Download the Android APK or a desktop installer (`.deb`, `.msi`, `.dmg`, unsigned) from [Releases](../../releases).
Besides the versioned releases, every push to `main` publishes a dev build as a prerelease; the newest 10 are kept.

The apps need a TumPlanner server to sign in to and sync with. There is no public one: run your own (see
[Self-hosting](#self-hosting)) and enter its address on the sign-in screen. The web app comes with the server.

On Arch Linux and derivatives, `packaging/arch/install.sh` installs the desktop app as the pacman package
`tumplanner` (`--ci` uses the newest prerelease instead of building).

## Self-hosting

The server, the web app and a self-hosted Supabase (Postgres and Auth) run as one Docker Compose stack behind your
own TLS reverse proxy. See [deploy/README.md](deploy/README.md).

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
