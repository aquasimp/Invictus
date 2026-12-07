# Invictus — College Hackathon Operations Platform

Invictus is a self-contained Spring Boot 4 / Java 21 web application for running a campus hackathon end to end: participant registration and team matching, QR-assisted event-day check-in, versioned project submissions, common-panel rubric judging, atomic result publication, and verifiable individual PDF certificates.

All state is stored locally in file-backed H2 via Spring JDBC, and all views are server-rendered with Thymeleaf and static CSS/SVG assets with zero external CDN or third-party service dependencies.

---

## Quick Start

### Prerequisites
- **Java 21** (JDK 21)
- Maven Wrapper (`mvnw.cmd` on Windows, `./mvnw` on macOS/Linux)

### Run locally (seeded demo mode)
From the project root:

```powershell
# Windows (PowerShell / Command Prompt)
.\mvnw.cmd spring-boot:run
```

```bash
# macOS / Linux
./mvnw spring-boot:run
```

Open **http://localhost:8080**.  
With cached Maven dependencies, you can add `-o` for offline runs (`.\mvnw.cmd -o spring-boot:run`).

On first launch against an empty database, `SeedData` creates an open 24-hour event window (`opens_at = now - 2h`, `deadline = now + 22h`) with seeded teams, solo builders, submitted projects, partial judge reviews, announcements, and one-click demo logins on `/login`.

### Run the automated tests
```powershell
.\mvnw.cmd test
```

### Build and run the packaged JAR
```powershell
.\mvnw.cmd clean package
java -jar target/invictus-1.0.0.jar
```

---

## Configuration & Private Event Mode

Settings live in `src/main/resources/application.properties` and can be overridden with environment variables:

| Environment Variable | Default | Purpose |
| :--- | :--- | :--- |
| `PORT` | `8080` | Embedded Tomcat HTTP port |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus` | H2 JDBC URL (`./data` is git-ignored) |
| `INVICTUS_DB_PASSWORD` | *(empty)* | Database password |
| `INVICTUS_DEMO` | `true` | Enables demo seed data & `/demo` quick sign-in buttons |
| `INVICTUS_ORGANISER_PASSWORD` | *(empty)* | Organiser login password (`>= 12` chars required when `INVICTUS_DEMO=false`) |

To launch a **private / production-like event** without demo participants or `/demo` quick logins:

```powershell
$env:INVICTUS_DEMO="false"
$env:INVICTUS_ORGANISER_PASSWORD="change-to-a-strong-passphrase"
$env:INVICTUS_DB="jdbc:h2:file:./data/live-event"
java -jar target/invictus-1.0.0.jar
```

Sign in at `/login` using email `organiser@invictus.test` and your configured passphrase.

To reset to a fresh seeded demo event at any time, stop the application and delete the `data/` directory (`Remove-Item -Recurse -Force data` on Windows or `rm -rf data` on macOS/Linux).

---

## Architecture & Package Layout

Everything lives under `college.invictus`:

- **`domain`** — Pure Java event model and policies with no web/SQL coupling:
  - `Account` (sealed class permitting `Organiser`, `Participant`, `Judge`) keeps credentials out of views/sessions and routes each role via `deskPath()`, `deskLabel()`, and `roleLabel()`.
  - `Scorecard` validates `0–10` integer scores (`impact`, `execution`, `originality`), enforces non-empty feedback (`<= 600` chars), and computes `weighted() = impact * 4 + execution * 4 + originality * 2` (`/ 100`).
  - `RankingPolicy` & `CommonPanelRanking` compare teams using exact rational cross-products (`total * otherCount`) so partially reviewed projects rank accurately without floating-point drift. Ties break on mean `impact`, then mean `execution`, then case-insensitive team name; fully tied teams receive identical competition ranks (`1, 1, 3, ...`) and unreviewed projects get rank `0`.
  - `Rules` normalizes text, rejects control characters, validates emails via RFC 822 (`InternetAddress`), and restricts project links strictly to `https://` URLs without `userinfo`.
  - `EventRuleException` represents recoverable business rule violations mapped to HTTP `422` in `RuleAdvice`.

- **`data`** — Explicit SQL schema (`src/main/resources/schema.sql`), JDBC repositories (`EventStore`, `Directory`, `ProjectStore`, `CertificateStore`), and idempotent `SeedData`. All timestamps are stored as epoch milliseconds and formatted in `Asia/Kolkata` (`IST`) by `EventTime`.

- **`service`** — Transactional workflows using an injected `java.time.Clock`:
  - `EventGate` acquires a pessimistic row lock (`select id from event_state where id=1 for update`) so concurrent joins, submissions, deadline edits, and publication serialize safely.
  - `PeopleService` manages registration, BCrypt authentication (`10–72` UTF-8 bytes), skill profiles & opt-in email visibility, team creation/join/leave (4-seat cap, roster lock after first submission, automatic cleanup of empty teams), idempotent check-in, and judge provisioning.
  - `CompetitionService` handles optimistic revision submissions (`expected` version check + double-submit idempotency), immutable receipts (`INV-<teamId>-R<revision>`), latest-revision-only scorecard upserts, announcements, and audited deadline updates / immediate closing.
  - `PublicationService` computes `Readiness` (open-window/empty-submissions/minimum-2-judges/missing-scorecard blockers, eligible checked-in contributor counts, absent team members, and per-team `PanelProgress` including waiting judge names and `>= 20`-point score-split flags) and atomically generates UUID-backed `certificate` records while locking `published_at`.

- **`export`** — Local, offline-safe artifact generators:
  - `PassQr` renders 232x232 PNG QR codes via ZXing encoding only the opaque pass reference.
  - `RosterCsv` exports participant attendance via H2 `Csv`, neutralizing leading spreadsheet formula triggers (`=`, `+`, `@`, `-`).
  - `CertificatePdf` generates A4 landscape certificates via OpenPDF using the bundled `LiberationSans-Regular.ttf` fallback font.
  - `CertificateEmail` creates RFC 822 `.eml` drafts (`X-Unsent: 1`) with the PDF attached via Jakarta Mail (`angus-mail`).

- **`web`** — Thin Spring MVC controllers (`OverviewController`, `AccountController`, `ParticipantController`, `TeamController`, `ProjectsController`, `JudgeController`, `OrganiserController`, `EventController`, `ResultsController`), `Workspace` (session identity & role enforcement), `RequestBoundary` (CSP `default-src 'self'`, `X-Content-Type-Options`, `Cache-Control: no-store`, synchronizer `_csrf` token validation on every `POST`), `RuleAdvice`, and Thymeleaf templates under `src/main/resources/templates/`.

---

## Routes & Role Workflows

- **Public**: `/` (overview), `/teams` (directory & search), `/projects` (latest revisions gallery), `/leaderboard` (auto-reloads every 30s via `live.js` until published), `/schedule`, `/announcements`, `/certificates`, `/verify?code=...`, `/register`, `/login`.
- **Participant**: `/participant` (QR pass, skill profile, contact opt-in toggle), `/participant/pass.png`, `/teams/create|join|leave`, `/submission` (submit/revise project, inspect receipts & post-publication panel feedback).
- **Judge**: `/judge` (work queue with `Scored` / `To review` status), `/judge/project/{id}` (rubric anchors + scorecard form for latest unpublished revision).
- **Organiser**: `/organiser` (QR/manual check-in, add judge, attendance table & `/organiser/roster.csv`), `/organiser/event` (announcements, audited deadline extension, close submissions), `/organiser/results` (panel coverage, split alerts, publication gate), `/organiser/publish`, `/certificates/{code}.eml`, `/organiser/certificates.zip`.

---

## Viva Walkthrough & Defense Guide

### Live End-to-End Demo Script (~5 minutes)
1. **Public Overview (`/`)**: Show live sprint badge, summary counters, IST timeline, and announcements.
2. **Participant Registration & Pass (`/register` → `/participant`)**: Register a new participant, note automatic sign-in, inspect the QR pass image (`/participant/pass.png`) and alphanumeric pass code, and toggle *"Show my email to signed-in builders"* on the skill profile.
3. **Team Discovery & Formation (`/teams`)**: Point out opted-in solo builders (`mailto:` links) vs opted-out privacy protection, search by track/skill, then create a team (e.g. `Beacon Lab`). Notice `Team submission` automatically appears in the sidebar.
4. **Submission & Revision (`/submission`)**: Submit Revision 1 (`INV-<team>-R1`) with an `https://` link, then submit Revision 2 (`INV-<team>-R2`). Explain that team membership is now locked and older receipts remain preserved in history.
5. **Organiser Check-in & Cutoff (`/login` → `Enter as Organiser` → `/organiser`, `/organiser/event`)**: Check in the new participant using their pass code (repeat check-in to demonstrate idempotency retaining the original timestamp), download `Invictus-attendance.csv`, post an announcement, and close submissions with a reason.
6. **Common-Panel Judging (`/judge` → `/judge/project/{id}`)**: Sign in as Judge 1 (`Dev Shah`) and Judge 2 (`Nila Rao`) to score remaining current projects. Deliberately enter a `>= 20`-point difference on one project, then return to **Results gate** (`/organiser/results`) as Organiser to show waiting judge status and the split-score discussion alert.
7. **Atomic Publication & Verification (`/organiser/results` → `/certificates` → `/verify`)**: Finish any remaining scorecards, tick confirmation, and publish. Download a PDF (`/certificates/{code}.pdf`), an offline `.eml` draft (`/certificates/{code}.eml`), and the bulk ZIP (`/organiser/certificates.zip`), verify the code publicly at `/verify`, and confirm that unchecked-in contributors did not receive certificates and all edits/reviews are frozen.

### Key Questions You Can Defend
1. **How do you prevent race conditions when two participants claim the 4th team seat simultaneously?**  
   Every mutating transaction calls `EventGate.locked()` / `accepting()`, which executes `select id from event_state where id=1 for update` on H2 inside `@Transactional`. Concurrent joins serialize at the database lock, so the second transaction sees `places() == 0` and throws `EventRuleException`. (`PrivateEventTest#concurrentJoinsCannotOverbookTheFourthSeat`)
2. **Why store timestamps as epoch milliseconds in UTC and format in `Asia/Kolkata`?**  
   All deadline comparisons (`accepting()`) use an injected UTC `Clock` on the server—client clocks are never trusted—while `EventTime` renders consistent IST (`UTC+05:30`) timestamps for campus operations. (`EventWorkflowTest#cutoffIsExclusiveAuditedAndCannotBeBackdated`)
3. **How do you prevent ties from suffering floating-point rounding bugs or unequal-panel bias?**  
   `CommonPanelRanking` compares rational means via integer cross-multiplication (`b.total() * aCount` vs `a.total() * bCount`) and applies the exact same cross-multiplication to `impact` and `execution` tie-breakers. (`RankingTest`)
4. **How do revisions interact with judge reviews?**  
   Revisions insert a new row into `project` with `revision = current + 1`. `ProjectStore.current()` selects `max(revision)` per team, and `review` keys on `(project_id, judge_id)`, so previous receipts and reviews stay intact in history while judges must explicitly score the new revision before publication is permitted.
5. **How is the app protected against XSS, CSRF, open redirects, and CSV formula injection?**  
   - Thymeleaf `th:text` escapes all output by default; `Rules` strips control chars and requires `https://` URLs with no userinfo.
   - `RequestBoundary` applies strict CSP (`default-src 'self'`), `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, and verifies a session-bound `_csrf` token on every `POST`.
   - `RosterCsv` prefixes leading `=`, `+`, `@`, or `-` characters with `'` before CSV serialization.
6. **Why does QR scanning not auto-check-in when scanned by a regular camera?**  
   The QR code encodes only the opaque pass token (`PassQr`), not an action URL. Only an authenticated `Organiser` submitting `POST /organiser/check-in` with a valid CSRF token can record attendance.
