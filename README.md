# Invictus

**A Java workspace for running a college hackathon from registration to final certificate.** Organisers run the event desk, participants build teams and submit projects, and judges review the same set of current submissions.

![Invictus event overview with the sprint status, attendance, team counts and schedule](docs/overview.png)

[Run the demo](#quick-start) · [Class diagram](#class-diagram) · [OOP choices](#oop-choices) · [15 viva questions](#15-likely-viva-questions)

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

Open [Invictus](http://localhost:8080), select **Sign in** and choose a demo role.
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

To launch a **private campus event** without demo participants or `/demo` quick logins:

```powershell
$env:INVICTUS_DEMO="false"
$env:INVICTUS_ORGANISER_PASSWORD = [Net.NetworkCredential]::new("", (Read-Host "Organiser passphrase" -AsSecureString)).Password
$env:INVICTUS_DB="jdbc:h2:file:./data/live-event"
java -jar target/invictus-1.0.0.jar
```

Sign in at `/login` using email `organiser@invictus.test` and your configured passphrase.

To start another demo while retaining the previous event, choose a fresh file name in `INVICTUS_DB` before restarting. Each database holds one event.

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

### Class diagram

```mermaid
classDiagram
    class Account {
        <<abstract>>
        -long id
        -String name
        -String email
        +deskPath() String
    }
    Account <|-- Organiser
    Account <|-- Participant
    Account <|-- Judge
    Workspace ..> Account : resolves signed-in role
    class RankingPolicy {
        <<interface>>
        +rank(entries) List
    }
    RankingPolicy <|.. CommonPanelRanking
    PublicationService --> RankingPolicy : ranks current revisions
    PublicationService --> EventGate : locks event
    CompetitionService --> EventGate : checks cutoff
    CompetitionService ..> Scorecard : records review
    Scorecard ..> EventRuleException : rejects invalid dimensions
    RuleAdvice ..> EventRuleException : renders rejection
    CertificateEmail --> CertificatePdf : attaches credential
```

### OOP choices

| Concept | Where to read the code | Why Invictus uses it |
| --- | --- | --- |
| Inheritance | [Account and its three permitted roles](src/main/java/college/invictus/domain/Account.java) | A shared identity carries the same fields for all roles. Each subclass supplies its own workspace. |
| Polymorphism | [AccountController](src/main/java/college/invictus/web/AccountController.java) | After authentication, the controller calls `actor.deskPath()`. Java dispatches to the signed-in role. |
| Encapsulation | [Scorecard](src/main/java/college/invictus/domain/Scorecard.java) | Its constructor enforces score bounds and required feedback. Its scoring method owns the weights. |
| Interface and Strategy | [RankingPolicy](src/main/java/college/invictus/domain/RankingPolicy.java) and [CommonPanelRanking](src/main/java/college/invictus/domain/CommonPanelRanking.java) | Both the live board and publication use the same injected ranking algorithm. |
| Composition | [CertificateEmail](src/main/java/college/invictus/export/CertificateEmail.java) | The mail draft uses the PDF generator to attach the same certificate a participant can download. |
| Custom exception | [EventRuleException](src/main/java/college/invictus/domain/EventRuleException.java) and [RuleAdvice](src/main/java/college/invictus/web/RuleAdvice.java) | A service can reject an event rule and roll back the transaction. The web layer turns the reason into an actionable response. |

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

### 15 likely viva questions

1. **Where does Invictus use inheritance?** `Organiser`, `Participant` and `Judge` extend the sealed `Account` class. Each inherits identity and supplies its role-specific workspace.
2. **Where does runtime polymorphism occur?** After login, `actor.deskPath()` sends an organiser to `/organiser`, a judge to `/judge` and a participant to `/participant`. The caller holds an `Account` reference.
3. **What does a scorecard encapsulate?** Three integer scores between 0 and 10 plus feedback. Its constructor validates them and `weighted()` produces the total out of 100.
4. **Why make ranking an interface?** Both the leaderboard and publication depend on `RankingPolicy`. A different rubric ordering can implement the same contract.
5. **Why a custom exception?** `EventRuleException` describes recoverable problems such as a full team or expired cutoff. Spring rolls back the transaction and `RuleAdvice` returns a readable explanation.
6. **What happens when two people claim the last team place?** Both transactions lock the event row before checking capacity. The second sees the first join and rejects the extra participant.
7. **Which clock decides whether a project arrived in time?** The server samples its injected `Clock` after obtaining the event lock. A receipt must be strictly earlier than the deadline. The interface displays the timestamp in IST.
8. **How are deadline disputes resolved?** Every accepted revision has a timestamped receipt. A deadline change records the former and new cutoff, the organiser and a reason in the event feed.
9. **How do you protect a teammate’s recent edit?** Submission forms carry the revision the author saw. A stale, conflicting edit is rejected. An identical retry in the open window returns the existing receipt.
10. **Why does a revision need fresh reviews?** Each scorecard references a particular project revision. Old evidence stays attached to the version the judge actually saw.
11. **How do you compare teams with different review counts?** Provisional standings use mean scores. Integer cross-products compare means exactly. Final publication requires every judge to have reviewed every current project.
12. **How are ties resolved?** Compare the weighted mean, then mean impact, then mean execution. Teams still equal share a competition rank, so two joint first places are followed by third.
13. **How does check-in handle a duplicate scan?** A QR carries an opaque reference. The organiser’s update writes the check-in time only when it is empty, so repeated scans retain the original time.
14. **Why is publication transactional?** The eligibility decisions, certificate records and publication timestamp commit together. A repeat request returns the existing issuance count and all later edits are closed.
15. **How do you demonstrate these rules?** `RankingTest` checks ties, `EventWorkflowTest` checks cutoff and issuance rules, `PrivateEventTest` races two joins, and `WebFlowTest` exercises the journey over HTTP. Run `./mvnw verify`.
