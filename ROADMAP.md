# UniPlaner — Roadmap

A personal study planner for TUM: pulls tasks/deadlines from **Artemis** and **Moodle**, announcements/mentions from **Moodle** and **Zulip**, lectures/exams from **TUMonline**, and notes from an **Obsidian vault**, and turns them into one plan.

Targets: **Android**, **Web (wasmJs)** and **Desktop (Windows, macOS, Linux; Compose Multiplatform JVM)**, all from one shared UI codebase, with a **Ktor** backend.
Single user first (just you). Multi-user is out of scope until the end.

---

## 1. Key architecture decisions

| Topic | Decision | Why |
|---|---|---|
| Project layout | Gradle multi-module: `shared` (models, API client, domain), `composeApp` (UI; targets `android`, `wasmJs`, `desktop`/JVM), `androidApp` (thin Android application module; AGP 9 forbids the Android application plugin in a multiplatform module, so `composeApp` is a KMP library), `server` (Ktor). ~90% of code in `commonMain`; platform code only behind `expect/actual` (storage, notifications, sign-in, file access) | One set of DTOs, UI and API client for everything |
| Keeping clients in sync | **The server is the single source of truth.** All three clients talk to the same Ktor API and the same DB, so data is identical everywhere. Real-time updates via a server-sent-events/WebSocket channel (or polling fallback) so a change on one device shows on the others within seconds. Offline clients (Android, desktop) queue changes and replay them, with the conflict rules from "Sync strategy" below | Edit on phone, see it on the laptop |
| Keeping versions in sync | One repo and one `shared` module, so UI and logic changes land on all platforms together. Web updates instantly on deploy; Android and desktop need releases, so the API is versioned (`/v1`) and the server supports the previous version for a while; clients show "please update" when too old. Feature flags from the server for staged rollouts | Old app builds must not break when the server changes |
| Platform parity | Same features everywhere by default. Intentional differences, listed in "Platform matrix" below | Avoid three diverging apps |
| Backend | Ktor 3 + kotlinx.serialization + Exposed + Koin. Database = **Supabase Postgres** (EU region, Frankfurt); local Postgres via Docker for dev | Ktor stays the only API and the only DB client; Supabase just hosts the data and auth |
| Supabase scope | Use: **Auth** (Google provider), **managed Postgres** (dashboard; backups only on paid plans, so run your own `pg_dump` regardless), optionally **Storage** (cached Moodle files, exports). Skip: PostgREST/auto API, Realtime, Edge Functions, RLS-driven clients | One backend to reason about; avoids duplicating logic between Ktor and Supabase |
| Offline (**decision, default: offline-first on Android + desktop**) | SQLDelight local DB is the UI's source; screens read from it, and a sync engine pushes/pulls. Built from Phase 1, not retrofitted. Web is online-only at first | Planner must work on the train/in the Mensa; retrofitting offline is expensive |
| Auth (own app) | **Supabase Auth with the Google provider.** Client signs in with Google via Supabase → gets a Supabase JWT (access + refresh, auto-refreshed) → sends it as `Authorization: Bearer` to Ktor → Ktor verifies it against Supabase's JWKS (signature, `iss`, `aud`, `exp`) and uses `sub` as the user id. Allow-list your account at first | You do save personal data (tokens for Artemis/Moodle/Zulip, notes metadata, grades), so real auth is required. Supabase gives sessions, refresh, revocation and Google OAuth without hand-rolling token issuing |
| Why Supabase over DIY | Saves: own JWT issuing, refresh/revocation, Google ID-token verification, DB hosting + backups, user table. Costs: vendor dependency, free tier pauses after a week of inactivity (fine for daily use, or pay ~$25/mo Pro), Kotlin client lib on wasmJs must be checked | Worth it for a solo dev. Fallback if wasmJs support is poor: do the Google OAuth/PKCE flow in the app via Supabase's REST endpoints (`/auth/v1/...`) directly |
| Privacy | Every row keyed by `user_id` (Supabase `auth.users.id`); connector secrets (Artemis/Moodle/Zulip tokens) encrypted by Ktor with AES-GCM before they hit the DB, key in server env, never in Supabase; EU region for GDPR | You're storing data from a German university context; keep secrets out of the DB in plaintext |
| Other people's content | Zulip messages and Moodle forum posts are written by other people. Store **metadata + a short snippet + permalink**, fetch full text on demand, and expire cached bodies after N days (default 90). Only follow streams/forums you pick | GDPR / respect for others; less data to leak |
| Your notes | Server stores the vault index (title, tags, links, headings) and note text for search in your own DB. Folders can be excluded with a `.plannerignore` file. Any LLM feature (Claude API) is **opt-in per folder** and shows what will be sent | Search needs text; private notes need a way out |
| TUM credentials | Store **tokens/API keys only, never your TUM password**. Check TUM IT terms for automated access; poll gently (per-connector rate limits, no scraping of HTML pages). Moodle file caching is personal use only, never shared | Avoid account trouble and copyright issues |
| Artemis | Server-side connector that polls Artemis' REST API | Browser can't call Artemis directly (CORS); secrets stay server-side |
| TUMonline | Import the personal **iCal feed** (lectures, exams) | Official, stable, no scraping |
| Moodle | Server-side connector using the **Moodle Web Services REST API** (`/webservice/rest/server.php`) with a mobile-app token | Official API: courses, assignments, forum posts, files, calendar events, grades |
| Zulip | Server-side connector using the **Zulip REST API** (API key per bot/user, real-time event queue) | Zulip has a documented, stable API: streams/channels, topics, messages, search, mentions |
| Connector design | Common `Connector` interface: `sync()`, `status()`, emits normalized `Task` / `Event` / `Item` (announcement, message, file) records. Each connector has a state machine: `ok` → `degraded` (transient errors, backoff) → `needs_reauth` (token expired/revoked; user gets a notification and a "reconnect" button; sync pauses instead of hammering the server). Items that disappear at the source are **archived, never hard-deleted**, so a flaky API response can't wipe your tasks; a sync run that returns suspiciously little data (e.g. 0 courses) is treated as an error | Artemis, Moodle, Zulip, TUMonline, Obsidian all plug in the same way, and a broken source never damages your data |
| Obsidian | **Server-side indexer reading a synced copy of the vault** (Syncthing or a git repo), plus optional direct read on Android via Storage Access Framework | Web can't read your disk; a synced copy works for both clients |
| Obsidian write-back | **Read-only by default.** Optional (Phase 4): the server writes only into a dedicated `Planner/` folder. Editing your existing notes (e.g. ticking a checkbox) is opt-in and only allowed on the desktop client that has the vault locally, never by the server | Avoid corrupting your vault and avoid Syncthing conflict copies from two writers |
| Hosting (**decision, default**) | One small **EU VPS** (e.g. Hetzner) running Docker Compose: Ktor server + Caddy (TLS) + Syncthing (vault copy). Alternative: home server behind Tailscale/Cloudflare Tunnel. Needed from Phase 2 on (background sync, notifications, phone access), not only Phase 8. Box hardening: SSH keys only, firewall (only 80/443 + Syncthing), fail2ban, unattended security updates, full-disk encryption or at least an encrypted volume for the vault copy and backups (it holds your private notes), non-root containers | Server must be reachable from phone/web all the time |
| Background jobs | In-process scheduler in Ktor (coroutines + a `jobs` table for state/retry/backoff, or Quartz/db-scheduler): per-connector interval, rate limit, jitter, exponential backoff, "sync now" trigger; secrets decrypted only inside the job | Sync, reminders and digests all need it |
| DB migrations | Flyway, versioned SQL files in `server/`, run on startup and in CI | Reproducible schema across dev/test/prod |
| Time & dates | Store instants in UTC plus the user's zone (default `Europe/Berlin`); iCal events keep their `TZID` and `RRULE`; due dates without time = end of day local; test around DST changes | Calendars are the classic bug source |

### Sync strategy (offline-first, all clients)

**Goal:** any client can be offline for minutes or weeks, edit freely, and later sync without losing data, duplicating records or needing a manual fix. Every client converges to the same state.

**Model: server-authoritative log + client outbox** (not a CRDT; single user, low write volume, field-level merging is enough).

1. **Identity & versions**
   - Every record: `id` (UUID, client-generated, so offline creation works), `server_seq` (monotonic number assigned by the server on every change), `deleted_at` (tombstone; no hard deletes until retention expires).
   - **Never trust device clocks.** Ordering uses the server's `server_seq` for the change feed, and a **hybrid logical clock (HLC)** per field for conflict resolution (client stamps `(hlc, device_id)`; the server clamps timestamps that are too far in the future).
2. **Client local DB = what the UI shows.** UI state = last known server state + pending outbox mutations applied on top. Screens never wait for the network.
3. **Outbox (the offline queue)**
   - Every user edit becomes a **mutation**: `{mutation_id (UUID), entity, entity_id, op: create | patch(fields) | delete, base_seq, field HLCs, client_seq}` stored in the local DB in the same transaction as the local change (so a crash can't lose an edit).
   - Mutations are **field-level patches**, not whole objects, so two devices editing different fields never clash.
   - Consecutive patches to the same entity are **coalesced** while still pending.
   - Sent **in `client_seq` order** (so parent is created before child), in batches, with **idempotency by `mutation_id`**: the server remembers applied ids, so retries after a timeout or crash are safe (at-least-once delivery, exactly-once effect).
   - Retry with exponential backoff + jitter; survives app restarts; stays in the DB across sessions.
4. **Sync cycle** (on start, on reconnect, on SSE ping, periodically, on "sync now"): **push the outbox → receive per-mutation results → pull `GET /v1/changes?since=<cursor>` (paginated) → apply → store new cursor.** Pull alone is idempotent, so a half-finished sync is simply repeated.
5. **Per-mutation result** from the server: `applied`, `merged` (some fields lost to newer edits, returns the winning values), `rejected` (with reason, e.g. validation, forbidden, source-owned field). The client rolls its local state forward to the server's answer.
6. **Conflict rules (deterministic, same result no matter which device syncs first)**
   - **Source-owned fields** (Artemis/Moodle/…): only the connector writes them; client edits to them are refused (UI shows them read-only).
   - **User-owned scalar fields** (priority, estimate, title of manual tasks): per-field last-write-wins by HLC.
   - **Sets** (tags, linked notes): add/remove operations merged as an observed-remove set, so concurrent adds from two devices both survive.
   - **Ordering** (subtasks, manual order): fractional indexing keys so inserts don't conflict.
   - **Completion:** "done" is sticky; a stale "open" patch from an offline device cannot reopen a task completed later elsewhere (HLC decides, ties go to done).
   - **Long text** (task description, quick-capture notes): if both sides changed it, the server keeps the newest version and stores the other as a **conflict copy** surfaced in a "Sync conflicts" list; nothing is silently dropped.
   - **Edit vs. delete:** delete wins; the editing device is told "deleted on another device" with a one-tap restore within the retention window (30 days).
7. **Cursor safety & full resync**
   - Cursor = `server_seq`, not a timestamp (no clock-skew gaps).
   - Tombstones are kept ≥ 90 days. If a client's cursor is older than the retention window, or the schema/protocol version is incompatible, it **pulls a full snapshot** and re-applies its outbox on top instead of failing.
   - Client DB migrations: if a migration fails, keep the outbox, rebuild everything else from a snapshot.
8. **Long offline periods**
   - Auth tokens may expire offline: edits keep queuing; on reconnect refresh the token; if the refresh fails, prompt for login **without wiping the outbox**.
   - Offline cache window (so the app is useful with no network): all courses, open tasks + tasks from the last 30 days, events from −2 to +8 weeks, note metadata; files and note bodies on demand and pinned for offline.
   - **Reminders** are also scheduled locally (OS alarms/notifications) so they fire offline; the server dedupes by `reminder_id` when both fire.
9. **Server-side data (connectors)** never goes through client outboxes. Connector sync writes source-owned fields directly with new `server_seq`, so every client just receives it via the normal pull.
10. **Live updates:** SSE/WebSocket "changed" ping, then the client pulls. A missed ping is harmless because the cursor catches up.
11. **Visibility to the user:** sync status chip (synced · N pending · offline · error), last-synced time, manual "sync now", per-item "pending" indicator, a conflict/rejected-changes screen, and a debug log + "export outbox" for support.
12. **Web:** starts online-only (in-memory cache, retry on failure); 🔵 adds the same outbox in IndexedDB so edits survive reload and connection loss.

**Explicitly not doing:** CRDTs (Automerge/Yjs) for everything: too heavy for this data. Real-time collaborative text editing is out of scope. **Alternative to evaluate in the Phase 0 spike:** a ready-made sync engine (e.g. PowerSync or ElectricSQL on Postgres). Default stays the custom log + outbox above because it keeps Ktor as the only backend and the logic is small; switch only if the spike shows the engine supports Android, desktop JVM and wasmJs and fits the Ktor setup.

**How we prove it works:** deterministic simulation tests (property-based): N simulated clients with random create/edit/delete operations, random network partitions, clock skew, duplicate/reordered/dropped requests, and app kills mid-sync, then assert **all clients and the server converge to the identical state** and no acknowledged edit is lost. These run in CI from the first sync commit.

### Platform matrix
| Capability | Android | Web | Desktop (Win/Mac/Linux) |
|---|---|---|---|
| Offline + local DB | ✅ SQLDelight | 🟣 later (PWA cache) | ✅ SQLDelight (SQLite JDBC) |
| Google sign-in | Credential Manager | OAuth redirect (PKCE) | System browser + loopback redirect (PKCE) |
| Notifications | FCM/local | Web Notifications | OS native (tray + toasts) |
| Direct Obsidian vault read | 🟣 via SAF | ❌ (server index only) | ✅ read the local vault folder directly, no Syncthing needed on this machine |
| Quick-add | Share sheet / tile | Command palette | Global hotkey + tray icon |
| Install/update | Play Store/APK | Instant | Installer + auto-update |

### Tech stack & engineering conventions
- **Client architecture:** unidirectional data flow (MVVM/MVI) with KMP `ViewModel`s exposing `StateFlow`; repositories read the local DB (offline-first) and expose Flows; UI is stateless composables. Navigation: Compose Navigation (type-safe routes) or Decompose, chosen in Phase 0.
- **Libraries (verify current versions in Phase 0):** Kotlin 2.x, Ktor client/server, kotlinx.serialization, kotlinx.coroutines, kotlinx.datetime, SQLDelight, Koin, Coil 3 (images), Kermit/Napier (logging), multiplatform-settings or DataStore (prefs), Flyway + Exposed (server), Kotest/JUnit + Turbine (tests). Pin versions in the Gradle version catalog.
- **API conventions:** REST + JSON, `/v1` prefix, OpenAPI as the contract, RFC 9457 `application/problem+json` errors, cursor pagination, idempotency keys on writes, ISO-8601 UTC timestamps, no breaking changes within a version.
- **Performance budgets:** web bundle (wasm + assets) size target and cold-start time measured in CI; Android cold start < 2 s on a mid-range phone with baseline profiles + R8; Today view renders from local DB without a network call.
- **Code quality:** ktlint/detekt, warnings as errors, PR checklist (tests, migration, API change documented, a11y checked), conventional commits, semantic versioning, changelog.
- **Data safety rules:** no destructive sync writes (archive, don't delete), DB migrations are forward-only and tested on a copy of production data, every schema change reviewed for sync impact.

### Design system: Material 3 Expressive
Goal: look like a current Google app (Material 3 Expressive), on Android and web alike.

- **Theme:** `MaterialExpressiveTheme` with `MotionScheme.expressive()` (springy, physics-based motion), expressive typography (larger, bolder, emphasized type styles for headlines), and the expanded shape scale.
- **Colour:** dynamic colour (Material You) on Android 12+; a seeded, hand-picked scheme on web and older Android. One colour per course, derived harmonically from the theme so course colours never clash. Full dark mode and high-contrast variants.
- **Shape:** rounded, varied shapes, shape morphing on state changes (e.g. checkbox/FAB/button press, task completion), expressive shape library for course avatars and empty states.
- **Components to use:** `ButtonGroup` / connected button groups (view switchers), split buttons, `FloatingToolbar` and the expressive FAB menu (quick-add), `LoadingIndicator` and wavy progress indicators (sync, Pomodoro, semester progress), expressive navigation bar/rail, `SearchBar`, `ModalBottomSheet`, swipe-to-complete list items, large top app bars.
- **Adaptive layout:** window size classes: bottom bar (phone) → navigation rail (tablet/web) → permanent drawer + list-detail / three-pane layout on wide web. Use `NavigationSuiteScaffold` and `ListDetailPaneScaffold` (adaptive library).
- **Motion:** shared-element/container transforms between list and detail, predictive back on Android, spring-based press feedback, satisfying task-complete animation (checkbox morph + strike + haptic).
- **Haptics & polish:** haptic feedback on complete/drag (Android), skeleton/wavy loading instead of spinners, thoughtful empty and error states with illustrations.
- **Accessibility:** 48dp min touch targets, contrast checks, font scaling, TalkBack/keyboard navigation, reduced-motion setting.
- **Caveat:** Expressive APIs are newer and partly `@ExperimentalMaterial3ExpressiveApi`; Compose Multiplatform's `material3` artifact trails Jetpack's. Spike in Phase 0 which components exist in CMP for wasmJs; for missing ones write thin custom composables in `commonMain` (or `expect/actual`) that follow the same spec, and swap to the official ones when they land. Keep all design tokens (colours, shapes, type, motion) in one `ui/theme` package.

### Risks to verify early (Phase 0 spikes)
1. **Artemis auth.** Artemis has no stable public API. Check whether TUM's instance allows a token/credential flow from a server (JWT login endpoint vs. SSO/SAML only). *This is the biggest unknown — spike it before anything else.* Fallbacks: manual cookie/JWT paste, or a browser extension that forwards the token.
2. **Artemis endpoints** you need: courses with dashboard data, exercises + due dates, participation/scores, lectures, exams. Read them from the web client's network tab; they can change between releases, so isolate them behind one `ArtemisClient` interface with contract tests.
3. **Compose Web (wasmJs)** — browser support, bundle size, text input/IME quirks, no `java.*` APIs. Keep UI in `commonMain`, platform stuff behind `expect/actual`.
4. **Desktop packaging.** Build installers with Compose's `jpackage` tasks (`.msi`/`.exe`, `.dmg`, `.deb`/`.rpm`/AppImage). macOS builds must run on a Mac (use a GitHub Actions macOS runner) and need an Apple Developer account (~$99/yr) for signing + notarization, otherwise Gatekeeper blocks the app. Windows needs a code-signing certificate to avoid SmartScreen warnings (or accept the warning for personal use). Bundled JRE makes installers ~50-100 MB. Auto-update needs a tool (e.g. Conveyor) or a self-written update check. Verify the desktop OAuth loopback redirect works with Supabase's allowed redirect URLs.
5. **Supabase auth on wasmJs.** Check that `supabase-kt` (auth module) runs on the Kotlin/Wasm target; if not, call Supabase's `/auth/v1` endpoints directly with Ktor client and handle the PKCE redirect yourself. Verify the Android and Web Google client IDs and the allowed redirect origins (localhost + your domain). Note this only logs you into *UniPlaner*; Artemis/Moodle/Zulip still need their own credentials/tokens.
6. **Supabase connection mode.** Ktor is a long-lived server, so connect Exposed/HikariCP through Supabase's **session-mode pooler** (or the direct connection if IPv6 is available). Transaction-mode pooling breaks prepared statements; if you ever need it, disable them in the driver. Keep the pool small to stay within the free-tier connection limits. Use plain local Postgres in Docker for dev and tests.
7. **Moodle token.** TUM's Moodle logs in via SSO. Check whether the "Moodle mobile app" token flow works for you (`/login/token.php` or the app's SSO launch that returns a token) and which web-service functions are enabled (`core_enrol_get_users_courses`, `mod_assign_get_assignments`, `mod_forum_get_forum_discussions`, `core_calendar_get_calendar_events`, `core_course_get_contents`). Fallback: iCal calendar export + manual token paste.
8. **Zulip instance.** Confirm which Zulip realm(s) you use (TUM departments/courses may run separate ones) and generate an API key per realm. Respect the realm's rules: read-only usage, modest polling, prefer the event queue over polling.
9. **Vault sync path** — decide Syncthing vs. git before writing the indexer. With the read-only default there is a single writer (your devices), so no conflicts from the server.
10. **Supabase JWT key type.** New projects sign with an asymmetric key (verify via JWKS); older ones use a shared HS256 secret. Check which yours uses before writing the Ktor verifier.
11. **Web session storage.** Wasm cannot set an httpOnly cookie itself, and `supabase-kt` keeps the session in localStorage by default. Decide: (a) accept localStorage with a strict CSP, or (b) a Ktor `/auth/session` endpoint that exchanges the Supabase token for a server-set httpOnly cookie. Default: (b).
12. **TUM rules.** Read TUM's IT/usage terms for Artemis, Moodle and Zulip automated access before shipping connectors (see "TUM credentials").
13. **Sync correctness.** The sync engine is the riskiest part of the code base: data loss or duplicates would destroy trust. Keep it small, in one `shared` module, fully covered by the simulation tests, and don't add features that bypass the outbox.
14. **Single points of failure.** If Supabase or the VPS is down, clients keep working from their local DB (Android/desktop) and queue edits; the web client shows a clear "offline" state. Accept this for a personal tool; document the restore procedure.
15. **Unverified external APIs.** Artemis, Moodle and Zulip endpoints, TUMonline iCal, TUM Live, NavigaTUM and TUM Eat API are written from memory; each is verified in its spike and recorded as a test fixture.

---

## 2. Domain model (core entities)

- `Semester`, `Course` (name, module no., ECTS, colour, links to Artemis course / TUMonline / vault folder)
- `Task` (title, due, estimate, status, priority, source = Artemis | manual | vault, parent/subtasks, recurrence, tags)
- `Event` (lecture, tutorial, exam, custom; from iCal or manual)
- `Item` (inbox entry from any source: Moodle announcement/forum post/file, Zulip message/mention, with source link, course link, read/triaged state)
- `Resource` (lecture slides, exercise sheets, files from Moodle/Artemis/TUM Live with download state)
- `Note` (vault path, title, tags, links, headings, mtime, course link)
- `StudySession` (planned/actual time block, course/task)
- `Grade` / `ExamEntry` (ECTS, grade, weight)
- `Source` / `SyncState` (connector config, last sync, errors, cursors)
- `User` / `Settings` (zone, language, theme, default reminders, followed streams, vault folder mapping)
- `ConnectorAccount` (per source: base URL, encrypted token, status, last error, rate limits)
- `ExternalRef` (`source`, `external_id`, `url`; unique per user, attached to Task/Event/Item/Resource: the key for upserts and de-duplication)
- `Reminder` (task/event, fire time, channel, delivered state)
- `Attachment` (file/link on a task or note, storage location)
- **Field ownership:** each synced Task field is either *source-owned* (title, due date, release date, submission status, score: overwritten by sync) or *user-owned* (priority, estimate, personal notes, "done by me", tags: never touched by sync).

---

## 3. Roadmap

Legend: 🟢 MVP · 🔵 v1 · 🟣 later/nice-to-have

### Phase 0 — Foundations & spikes
- 🟢 Gradle multi-module setup (version catalog, `shared`, `composeApp`, `androidApp`, `server`)
- 🟢 CI (build all targets, tests, ktlint/detekt)
- 🟢 Testing foundation: unit tests in `shared`, Ktor `testApplication`, Testcontainers Postgres, recorded HTTP fixtures (Artemis/Moodle/Zulip/iCal) for connector tests
- 🟢 **Decide hosting** (VPS vs. home server), set up the server box, domain + TLS, so phones can reach the backend from Phase 1 on
- 🟢 Decide scope of MVP v0 (see "Release scope")
- 🟢 `git init` + private remote (the folder is not a repo yet), `.gitignore` (`.env`, keys, local DBs), secret scanning (gitleaks) in CI + pre-commit, Dependabot/Renovate, branch + commit conventions, short ADR files (`docs/adr/`) for the decisions in section 1
- 🟢 Observability basics: structured JSON logging with correlation/request ids, error tracking for server and apps (Sentry or self-hosted GlitchTip), crash reporting on Android/desktop
- 🟢 Spike: minimal sync prototype (two simulated clients, outbox, offline edit on both sides, reconnect, converge) and a short comparison with PowerSync/ElectricSQL; pick custom vs. engine before Phase 1
- 🟢 Spike: authenticate against Artemis from Ktor, fetch courses + exercises
- 🟢 Spike: parse TUMonline iCal feed
- 🟢 Spike: index a sample vault (frontmatter, tags, wikilinks)
- 🟢 Spike: wasmJs "hello" calling the Ktor API (CORS, serialization)
- 🟢 Spike: Supabase Google sign-in end to end on Android and web → Ktor verifies the Supabase JWT via JWKS → Exposed reads/writes a `user_id`-scoped row in Supabase Postgres
- 🟢 Docker Compose for server + Postgres, `.env` for secrets
- 🟢 Spike: desktop target runs the same `commonMain` UI; Google sign-in via system browser + loopback redirect; build a Linux package locally and a Windows/macOS build in CI
- 🟢 API versioning (`/v1`), OpenAPI spec generated from the Ktor routes, minimum-client-version check
- 🟢 Design: Material 3 Expressive theme (colour, type, shape, motion tokens), navigation skeleton, adaptive layout (phone / tablet / desktop web)
- 🟢 Spike: which M3 Expressive components work in Compose Multiplatform on Android and wasmJs (ButtonGroup, FloatingToolbar, LoadingIndicator, wavy progress, MotionScheme.expressive)
- 🔵 Component gallery screen (debug only) showing all themed components in light/dark/dynamic colour

### Phase 1 — Core planner (manual, no integrations)
- 🟢 Server: DB schema + Flyway migrations, CRUD for courses, tasks, events; every synced entity has `ExternalRef` (source, external_id) and field ownership flags from day one
- 🟢 Time zone handling: UTC instants + `Europe/Berlin`, DST tests, all-day vs. timed items
- 🟢 Security baseline (before the server is reachable from the internet): HTTPS only + HSTS, strict CORS allow-list (your web origin only), CSRF protection if cookie sessions are used (`SameSite=Lax/Strict` + token), rate limiting (stricter on auth endpoints), request size limits, input validation, security headers + CSP for the web bundle, no secrets/PII in logs, least-privilege DB user
- 🟢 Auth via Supabase + Google:
  - Create Supabase project (Frankfurt), enable Google provider; Google Cloud project, OAuth consent screen, client IDs (Android + Web), redirect URLs for localhost + your domain
  - Client: `supabase-kt` (Auth + Compose Auth) for Android and web; Android uses native Google sign-in (Credential Manager), web uses the OAuth redirect/PKCE flow. Session persisted and auto-refreshed by the library
  - Server: Ktor `Authentication` plugin with JWT verification against Supabase JWKS (cached), `user_id = sub`, allow-list by email/`sub` (can be removed later)
  - Every table has `user_id`; every query filters by it (enforced in a repository base class, plus optionally Postgres RLS as defense in depth)
  - Logout / revoke session, "sign out everywhere"
  - Secure token storage per platform (Android Keystore / EncryptedSharedPreferences; desktop OS keychain; web: server-set httpOnly cookie via `/auth/session`, see risk 11)
  - Account deletion + data export endpoint (GDPR-friendly)
- 🔵 Sign-in UX: expressive welcome screen, silent re-login, account chip in settings
- 🟢 Shared API client + repository layer
- 🟢 UI: Today view, task list (filter/sort/search), task detail, course list
- 🟢 UI: Calendar (day/week/month agenda)
- 🟢 Subtasks, priorities, estimates, tags
- 🟢 Dark/light theme, dynamic colour on Android, German + English strings
- 🔵 Expressive motion pass: container transforms, predictive back, shape-morphing task completion, haptics
- 🟢 Sync engine, server side: `server_seq` on every change, `POST /v1/sync/push` (batch of mutations, idempotent by `mutation_id`, per-mutation results), `GET /v1/changes?since=` (paginated), snapshot endpoint, tombstones + retention, HLC clamp, per-field merge rules (see "Sync strategy")
- 🟢 Sync engine, client side (shared module): outbox table, coalescing, ordered batches, retry/backoff, rebase of UI state over pending mutations, cursor handling, full-resync fallback, token-expired-offline handling
- 🟢 Sync status UI (chip, pending indicator, "sync now"), conflict/rejected-changes screen, restore-deleted action
- 🟢 Simulation tests: multi-client, partitions, clock skew, duplicates/reordering, kill mid-sync → convergence asserted (runs in CI)
- 🔵 Live cross-device updates (SSE/WebSocket ping → pull)
- 🔵 Offline cache windowing + "pin for offline" for files and notes
- 🔵 Web outbox in IndexedDB
- 🟢 Local DB (SQLDelight) on Android and desktop as the UI's source + offline queue + replay on reconnect (offline-first, built now rather than retrofitted)

### Phase 2 — Artemis integration
- 🟢 Connector settings screen (credentials/token, test connection)
- 🟢 Course sync → map Artemis courses to local `Course`
- 🟢 Exercise sync → tasks with due dates, type (programming / quiz / text / modeling), release date
- 🟢 Show Artemis status on tasks: submitted / not submitted, score, result
- 🟢 Deep link "Open in Artemis"
- 🟢 Server job scheduler (per-connector interval, rate limit, retry/backoff, `jobs` table) + manual "sync now" + sync log
- 🟢 Deadline reminders (default: 1 day and 2 hours before; per-task override), delivered by the server scheduler (FCM to Android, Web Push, SSE → desktop notification); Android WorkManager as local fallback when offline
- 🟢 Upsert by `ExternalRef`; sync overwrites only source-owned fields (see "Field ownership")
- 🟢 Contract tests against recorded Artemis fixtures
- 🔵 Exam/lecture info and lecture-unit completion (where exposed)
- 🔵 Detect changes (new exercise, changed deadline) → notification
- 🔵 Score history per course (chart)
- 🟣 Artemis course "channels"/announcements digest (if API allows)

### Phase 2b — Moodle integration
- 🟢 Connector settings (token, test connection), enrolled-course sync mapped to local `Course`
- 🟢 Assignments → tasks with due dates and submission status
- 🟢 Course announcements/forum posts → Inbox items (with "make task" action)
- 🟢 Course content tree: sections, files, links; "Open in Moodle" deep links
- 🔵 Download/cache slides and exercise sheets; new-file notifications ("new slides uploaded")
- 🔵 Moodle calendar events (quiz open/close, deadlines) → events
- 🔵 Grades pulled into the grade tracker
- 🔵 Link downloaded PDFs to a course note in the vault (`![[slides.pdf]]` or a stub note)
- 🟣 Quizzes/H5P availability reminders

### Phase 2c — Zulip integration
- 🟢 Connector settings (realm URL, email + API key), subscribed-stream sync
- 🟢 Map streams/topics to courses (config + auto-suggest by name)
- 🟢 Mentions, DMs and unread counts for followed streams → Inbox
- 🟢 Follow list: pick streams/topics that matter (tutor announcements, course channels); ignore the rest
- 🟢 Message viewer (read-only first) with link "Open in Zulip"
- 🔵 Real-time updates via Zulip event queue (long-poll), with polling fallback
- 🔵 Turn a message into a task or a vault note (quote + permalink)
- 🔵 Search across Zulip, Moodle, Artemis and notes in one place
- 🔵 Keyword alerts (e.g. "deadline", "verschoben", "Klausur", "Prüfung") in followed topics
- 🟣 Reply/send from the app (opt-in, needs write scope)
- 🟣 Weekly digest of important messages per course

### Phase 2d — Unified Inbox (needed by Moodle and Zulip)
- 🟢 `Item` storage + inbox screen: everything new from Artemis, Moodle, Zulip, TUMonline, vault
- 🟢 Triage actions: make task / link to course / save as note / ignore; read/unread state synced across devices
- 🟢 Per-source and per-course filters, "mark all read"
- 🔵 Rules: auto-route items by keyword/stream/course; mute noisy sources
- 🔵 Retention: expire cached message bodies after N days (see "Other people's content")

### Phase 3 — TUMonline calendar & exams
- 🟢 iCal import (lectures, tutorials, exams) with periodic refresh; handle `TZID`, `RRULE`/`EXDATE`, cancelled and moved events
- 🟢 Auto-link events to courses (by module number/title)
- 🔵 Exam countdown + exam planner (registration deadlines, rooms)
- 🔵 Room/location display + link to NavigaTUM
- 🟣 TUM Live links per lecture (recording / stream)
- 🟣 Mensa menu widget (TUM Eat API — public)

### Phase 4 — Obsidian integration
- 🟢 Vault sync path (Syncthing/git → server directory), file watcher
- 🟢 Indexer: markdown parse, frontmatter, tags, headings, `[[wikilinks]]`, backlinks
- 🟢 Map vault folders/tags → courses (config + `course:` frontmatter)
- 🟢 Notes tab: browse per course, full-text search (Postgres `tsvector`, German + English dictionaries); honour `.plannerignore`
- 🟢 Markdown renderer in Compose (headings, lists, code, tables, wikilinks, checkboxes; images/LaTeX later)
- 🟢 Pull tasks from notes: `- [ ] text 📅 2026-12-01` (Obsidian Tasks syntax) and `#todo` → planner tasks
- 🔵 `obsidian://open?vault=…&file=…` deep links from tasks/courses
- 🔵 Link notes to tasks/events (suggested by course + date: "lecture notes of 12 Nov")
- 🔵 Write-back (opt-in): create daily/lecture note from template into `Planner/` only
- 🟣 Tick the checkbox in the source note when a task is completed: desktop client only, on the local vault, never server-side (see "Obsidian write-back")
- 🔵 Read-only note viewer on web & Android; quick-capture appends to `Planner/Inbox.md` (inside the allowed write folder)
- 🟣 Direct on-device vault read on Android (SAF) as an alternative to server sync
- 🟣 Graph view of notes per course
- 🟣 Mermaid/LaTeX rendering

### Phase 5 — Smart planning
- 🔵 Per-course hub page: tasks, events, Moodle files, Zulip stream, Artemis course, notes: all in one screen
- 🔵 Cross-source de-duplication (same deadline in Artemis, Moodle and Zulip → one task with multiple source links)
- 🟢 Weekly planner: drag tasks onto time slots (time-blocking)
- 🔵 Auto-schedule suggestions: fit tasks around lectures using deadlines + estimates + free time
- 🔵 Workload view: hours needed vs. available per week, overload warnings
- 🔵 Recurring tasks (weekly sheets, lecture review)
- 🔵 Pomodoro / focus timer with session logging; time spent per course
- 🔵 Spaced-repetition reminders for exam prep (review notes by topic on a schedule)
- 🟣 Exam study plan generator (backwards from exam date, topics from lecture/notes outline)
- 🟣 Flashcards from vault notes (Anki-style `Q:: A` or `#flashcard`)
- 🟣 LLM helpers (Claude API): summarise notes, generate quiz questions, estimate task effort

### Phase 6 — Progress, grades, insight
- 🔵 ECTS & grade tracker per semester, weighted average, projected final grade
- 🔵 Study-plan overview (Bachelor/Master module catalogue progress)
- 🔵 Stats dashboard: hours per course, tasks completed, streaks, Artemis score trends
- 🟣 Semester retrospective / export (CSV/PDF)

### Phase 7 — Notifications & platform polish
- 🟢 Basic deadline reminders already ship in Phase 2; here: daily agenda, quiet hours, per-course settings, snooze, notification actions (done / snooze)
- 🟢 Android push via FCM (needs a Firebase project; alternative UnifiedPush), WorkManager for local fallback
- 🔵 Web notifications (service worker / Notification API), email digest as fallback
- 🟢 Android platform details: `POST_NOTIFICATIONS` runtime permission (Android 13+), notification channels per type, exact alarms (`SCHEDULE_EXACT_ALARM`/inexact fallback) for local reminders, battery-optimisation guidance, boot-completed re-scheduling, Android Auto-Backup rules (exclude tokens/DB)
- 🔵 Android home-screen widget (today's tasks, next lecture)
- 🔵 Quick-add (share sheet to create a task, quick-settings tile)
- 🔵 Export calendar as iCal feed (to show in Google/Apple Calendar)
- 🔵 Command palette / keyboard shortcuts on web
- 🟣 PWA install, offline web cache
- 🟣 Accessibility pass (TalkBack, contrast, font scaling)

### Phase 7b — Desktop app (Windows, macOS, Linux)
- 🟢 Desktop `main()` with window management, min size, remembered size/position, adaptive wide layout
- 🟢 Google sign-in via system browser + loopback redirect; session stored in the OS keychain (Windows Credential Manager, macOS Keychain, libsecret on Linux)
- 🟢 Local SQLite cache + offline queue (shared with Android code where possible)
- 🔵 System tray icon with today's tasks and next lecture; native notifications
- 🔵 Global hotkey quick-add; keyboard shortcuts and command palette (shared with web)
- 🔵 Direct local Obsidian vault read + file watcher (no server sync needed for that machine); open notes via `obsidian://`
- 🔵 Installers: `.msi`, `.dmg`, `.deb`/AppImage built in CI on matching runners; code signing; auto-update; start on login (optional)
- 🟣 Menu bar mini-view on macOS, drag-and-drop files (PDFs) onto tasks/courses
- 🟣 Offline-first desktop as the "heavy" client (bulk edits, planning week view with multiple panes)

### Phase 8 — Hardening & ops
- 🟢 Backups: automated off-site `pg_dump` (nightly, encrypted, 30-day retention) + vault copy; Supabase's own daily backups only on paid plans, so never rely on them. **Test a restore into a fresh database regularly** (a backup you haven't restored is not a backup). Health checks, encryption-key backup in a password manager (losing the key = losing connector secrets)
- 🟢 Security review before opening to the internet beyond yourself: dependency audit, secret scan, pen-test checklist (OWASP ASVS L1 for the API), key rotation drill
- 🔵 Observability beyond the basics: metrics, dashboards, alerts (sync failing, connector token expired, job backlog), sync error dashboard (basic structured logging + error tracking start in Phase 0)
- 🔵 Broaden test coverage (UI tests, end-to-end sync tests across two simulated clients); the test foundation itself starts in Phase 0
- 🔵 Deployment hardening (the server itself exists since Phase 0): zero-downtime deploys (rolling restart / health-checked containers), rollback, release signing for Android, store/APK distribution
- 🔵 Release pipeline: one tag builds server image, web bundle, Android APK/AAB and desktop installers; shared version number; changelog
- 🟣 Multi-user (other TUM students): Supabase Auth + Google already works for any account and data is already `user_id`-scoped, so add per-user connectors/encryption keys and drop the allow-list; only if you want to share it

---

## 3b. Release scope

**MVP v0 (first thing you use daily):** Google login via Supabase, courses + manual tasks, Today view and task list, Artemis sync (exercises → tasks), deadline reminders, Android client (offline-first) + web client (online-only at first), deployed on your server.
**v1:** Moodle + Zulip + Inbox, TUMonline calendar, Obsidian notes/search, time-blocking planner, desktop app.
**v2:** Smart planning, grades/stats, spaced repetition, LLM helpers, multi-user.
(🟢/🔵/🟣 in the phase lists are priority within a phase; the scope above decides what ships when.)

## 3c. Rough effort and cost (solo dev, evenings/weekends; estimates, adjust after M0)

| Milestone | Effort |
|---|---|
| M0 spikes + foundations | 3-4 weeks |
| M1 (MVP v0) | 6-8 weeks |
| M1.5 + M2 | 8-10 weeks |
| M3 + M3.5 | 8-10 weeks |
| M4 | ongoing |

Running costs: VPS ~€5-10/mo, Supabase free (Pro ~$25/mo if needed), domain ~€10/yr, Google Play one-time $25 (or sideload APK), Apple Developer $99/yr only if you want a signed macOS build, Windows signing cert optional.

## 4. Suggested milestones

| Milestone | Contents | Result |
|---|---|---|
| **M0** | Phase 0 (spikes, CI, hosting, test foundation) | Artemis/Moodle/Zulip auth, Supabase, wasm, desktop and hosting questions answered |
| **M1 = MVP v0** | 🟢 of Phase 1 + 🟢 of Phase 2 (incl. scheduler + reminders) | Usable app: manual tasks + Artemis exercises + reminders on phone and web, offline-first on Android |
| **M1.5** | 🟢 of 2b + 2c + 2d | Moodle assignments/announcements and Zulip mentions land in the Inbox |
| **M2** | Phase 3 + 🟢 of 4 | Lectures in calendar, notes browsable and searchable, tasks pulled from vault |
| **M3** | Phase 5 (time-blocking, planning) + 7 (notification polish) | Daily driver: you plan the week in it |
| **M3.5** | Phase 7b (desktop) 🟢 + 🔵 | Windows/macOS/Linux installers, same data and UI as phone and web |
| **M4** | Remaining 🔵, Phase 6, 8 | Insights, grades, polished and deployed |
| **Later** | 🟣 items | Spaced repetition, LLM helpers, multi-user |

## 5. Suggested next steps
1. Confirm the four open decisions (defaults in brackets): hosting [EU VPS], offline-first on Android + desktop [yes], MVP v0 scope [as in "Release scope"], storage of others' content [metadata + snippets, expire after 90 days].
2. Create the Gradle skeleton with `shared`, `composeApp` (android, wasmJs, desktop) and `server` (M0), plus CI and the test foundation.
3. Do the **auth spikes** first (Artemis, Moodle token, Zulip API key, Supabase JWT). They decide how the connectors work. Zulip is likely the easiest, Artemis the riskiest.
4. Decide vault sync (Syncthing vs. git).
5. Then build Phase 1 vertically: one entity (Task) end to end (DB → Ktor → sync engine → local DB → Compose UI on Android + web + desktop) before adding the rest.
