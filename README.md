# Invictus Event Manager

**Run a college hackathon from registration to verified certificates.**

Invictus gives participants a place to form teams and submit projects, judges a queue of current revisions, and organisers a way to check attendance and publish results. Campus clubs can also run individual signups for workshops, competitions and cultural events.

[Quick start](#quick-start) · [Event workflow](#event-workflow) · [Architecture](#architecture) · [Tests](#tests-and-checks) · [Build status](https://github.com/aquasimp/Invictus/actions/workflows/verify.yml)

## Interface preview

![Invictus dashboard in the Pastel palette showing the activity chart and submission gauge](https://raw.githubusercontent.com/aquasimp/Invictus/50296dca826c192936c970ad3331f7adc20f006b/docs/dashboard.jpg)

The [React redesign](https://github.com/aquasimp/Invictus/tree/50296dca826c192936c970ad3331f7adc20f006b) adds interactive charts, a 14-day activity export, animated team folders and four colour palettes. The dashboard above shows an empty event before the first signup.

<details>
<summary>View the redesigned sign-in screen</summary>

![Invictus sign-in in dark mode with the particle figure and its 12 controls](https://raw.githubusercontent.com/aquasimp/Invictus/50296dca826c192936c970ad3331f7adc20f006b/docs/sign-in.jpg)

The figure responds to focus and looks down when the password field is active. The animation uses focus events without reading credentials.

</details>

## Quick start

Choose the version you want to run. Both builds use Node.js 24 with npm and the included Maven wrapper.

| Version | Java | What you get |
| --- | --- | --- |
| [Main](https://github.com/aquasimp/Invictus/tree/main) | JDK 21 | [Current workspace](docs/overview.png), team registration, judging and certificates |
| [React redesign](https://github.com/aquasimp/Invictus/tree/50296dca826c192936c970ad3331f7adc20f006b) | JDK 25 | The interface pictured above, form studio and social sign-in options |

To try the redesign from a fresh clone, run `git switch codex/event-forms-and-registration` before starting the app. For the default version, stay on `main`.

On first startup against a database without an admin account, supply an unused email and a password between 12 characters and 72 UTF-8 bytes.

**Windows PowerShell**

```powershell
$env:INVICTUS_ADMIN_EMAIL = Read-Host "Admin user ID (email)"
$secret = Read-Host "Admin password" -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

**macOS or Linux with Bash**

```bash
export INVICTUS_ADMIN_EMAIL="admin@example.edu"
read -s INVICTUS_ADMIN_PASSWORD && export INVICTUS_ADMIN_PASSWORD
./mvnw spring-boot:run
```

Open [localhost:8080](http://localhost:8080), sign in with that admin email, and create organiser and judge accounts from **Administration**. Use a fresh `INVICTUS_DB` path when starting a clean rehearsal or event.

## Event workflow

| Role | Responsibilities |
| --- | --- |
| Admin | Create staff accounts, manage access and configure the event. |
| Organiser | Set deadlines, check QR passes, monitor review coverage and publish results. |
| Participant | Register, join a team, submit a project and download a certificate. |
| Judge | Review each current submission and score impact, execution and originality. |

### What happens when plans change?

| What happens | What Invictus does | Evidence |
| --- | --- | --- |
| Two people try to claim the last team seat | The first successful join fills it. The other request cannot overbook. | [Concurrent join test](src/test/java/college/invictus/PrivateEventTest.java#L180) |
| A team edits a scored submission | The first review stays with its revision. Every judge must score the replacement. | [Revision test](src/test/java/college/invictus/EventWorkflowTest.java#L100-L124) |
| An organiser scans the same QR pass twice | The second scan returns a duplicate result and keeps the original check-in time. | [Check-in test](src/test/java/college/invictus/EventWorkflowTest.java#L90-L98) |

## Architecture

Spring Boot 4.2 serves the application and enforces event rules. Thymeleaf renders the pages, and React 19 adds interactive controls written in TypeScript. Maven runs the Vite build and bundles the frontend into a single executable JAR.

- **Registration** uses database locks to protect the last available seat. The server checks deadlines after acquiring the lock. Times are displayed in IST.
- **Judging** weights impact at 40%, execution at 40% and originality at 20%. Each score belongs to a specific project revision.
- **Publication** requires every panel judge to score every current revision. Ties are resolved by mean impact, then mean execution. Teams still tied share the same rank.
- **Certificates** can be verified by reference and exported as PDFs or downloadable email drafts.

<details>
<summary>Java class diagram</summary>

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
    Organiser <|-- Admin
    Account <|-- Participant
    Account <|-- Judge
    class RankingPolicy {
        <<interface>>
        +rank(entries) List
    }
    RankingPolicy <|.. CommonPanelRanking
    PublicationService --> RankingPolicy
    PublicationService --> EventGate
    CompetitionService --> EventGate
    CompetitionService ..> Scorecard
    Scorecard ..> EventRuleException
    RuleAdvice ..> EventRuleException
    CertificateEmail --> CertificatePdf
```

</details>

## Configuration

See [`.env.example`](.env.example) for the available settings.

| Variable | Default / Purpose |
| --- | --- |
| `PORT` | `8080` |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus` (single file-backed database holding all events) |
| `INVICTUS_DB_PASSWORD` | Optional H2 password (empty by default) |
| `INVICTUS_ADMIN_EMAIL` | First admin user ID created when no admin exists |
| `INVICTUS_ADMIN_PASSWORD` | First admin password (12+ chars, max 72 UTF-8 bytes) |
| `INVICTUS_SECURE_COOKIES` | `false` for local HTTP; set `true` behind HTTPS |

## Tests and checks

Build and test the full app (runs `frontend/` build plus unit, concurrency, and HTTP workflow tests):

```bash
./mvnw clean verify        # Windows: .\mvnw.cmd clean verify
```

To check only the React controls:

```bash
cd frontend
npm ci --no-audit --no-fund
npm run build
```

Key test classes live under `src/test/java/college/invictus/`: `domain/RankingTest` (tie-breaking and shared ranks), `EventWorkflowTest` (cutoffs, revisions, publication, certificates), `PrivateEventTest` (concurrent team joins), `CampusEventsTest`, and `WebFlowTest` (end-to-end HTTP flow). The packaged JAR is `target/invictus-1.0.0.jar`.

## Deployment notes

- Single-node, file-backed H2 database (`./data/invictus`). It is not configured for multi-instance deployment or external RDBMS pooling.
- No SMTP delivery: email export produces downloadable `.eml` drafts rather than sending mail.
- No self-service password reset or email verification. Admins reset staff and user passwords directly from **Manage access**.
- Campus event activities use individual registrations (even when asking a short-answer team name). Full team rosters, judging, and certificates apply only to the built-in Campus Hackathon.
- Licensed under [Apache-2.0](LICENSE) (`frontend/public/ASTRYX-LICENSE.txt` covers the bundled Astryx assets).
