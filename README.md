# Invictus

Run a campus event from registration to certificates. The built-in hackathon supports team signups, project revisions and judging. Other campus activities use individual registrations.

[Set up the first admin](#set-up-the-first-admin) · [Workflow tests](src/test/java/college/invictus/EventWorkflowTest.java) · [Build results](https://github.com/aquasimp/Invictus/actions/workflows/verify.yml)

## Three cases worth trying

| What happens | What Invictus does | Evidence |
| --- | --- | --- |
| Two people try to claim the last team seat | The first successful join fills it. The other request cannot overbook. | [Concurrent join test](src/test/java/college/invictus/PrivateEventTest.java#L180) |
| A team edits a scored submission | The first review stays with its revision. Every judge must score the replacement. | [Revision test](src/test/java/college/invictus/EventWorkflowTest.java#L100-L124) |
| An organiser scans the same QR pass twice | The second scan returns a duplicate result and keeps the original check-in time. | [Check-in test](src/test/java/college/invictus/EventWorkflowTest.java#L90-L98) |

![Invictus public hackathon overview workspace](docs/overview.png)

## Set up the first admin

Requires JDK 21 and Node.js 24 with npm (Maven builds the React bundle in `frontend/` during `generate-resources` and packages it into the Spring Boot JAR).

On first startup against a database without an admin account, supply an unused email and a password between 12 characters and 72 UTF-8 bytes:

PowerShell:

```powershell
$env:INVICTUS_ADMIN_EMAIL = Read-Host "Admin user ID (email)"
$secret = Read-Host "Admin password" -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

macOS / Linux:

```bash
export INVICTUS_ADMIN_EMAIL="admin@example.edu"
read -s INVICTUS_ADMIN_PASSWORD && export INVICTUS_ADMIN_PASSWORD
./mvnw spring-boot:run
```

Open `http://localhost:8080`, sign in with that admin email, and create organiser and judge accounts from **Administration**. Use a fresh `INVICTUS_DB` path when starting a clean rehearsal or event.

### Configuration

See [`.env.example`](.env.example) for placeholders:

| Variable | Default / Purpose |
| --- | --- |
| `PORT` | `8080` |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus` (single file-backed database holding all events) |
| `INVICTUS_DB_PASSWORD` | Optional H2 password (empty by default) |
| `INVICTUS_ADMIN_EMAIL` | First admin user ID created when no admin exists |
| `INVICTUS_ADMIN_PASSWORD` | First admin password (12+ chars, max 72 UTF-8 bytes) |
| `INVICTUS_SECURE_COOKIES` | `false` for local HTTP; set `true` behind HTTPS |

## Stack

- **Backend:** Java 21, Spring Boot 4.2.0 (`webmvc`, `thymeleaf`, `jdbc`), Spring Security crypto, H2, ZXing 3.5.3 (QR passes), OpenPDF 3.0.7 (certificates), Jakarta Mail / Angus (draft `.eml` export)
- **Views & UI:** Thymeleaf templates with CSS theme selector (`style.css`, `appearance.js`), plus Vite 7 / React 19 / TypeScript / Tailwind 4 controls under `frontend/` (`src/components/ui`)
- **Build & CI:** Maven Wrapper, `exec-maven-plugin` running `npm ci` + `npm run build` in `frontend/`, GitHub Actions workflow [`.github/workflows/verify.yml`](.github/workflows/verify.yml) on Temurin JDK 21 and Node 24

## How it works

- **Role hierarchy:** `Account` is a sealed abstract base permitting `Organiser`, `Participant`, and `Judge`; `Admin` extends `Organiser`. `actor.deskPath()` dispatches each signed-in user to their workspace.
- **Row locking & cutoffs:** `EventGate` and parent-event row locks serialize hackathon joins, submissions, check-ins, and campus activity signups so concurrent requests cannot exceed capacity. Deadlines are checked against an injected server `Clock` (displayed in IST) strictly after acquiring the lock.
- **Revision-bound judging:** Every accepted submission creates a timestamped revision receipt, and stale concurrent edits are rejected. `Scorecard` enforces 0-10 bounds across impact (40%), execution (40%), and originality (20%) and binds each review to a specific revision.
- **Ranking & exports:** `CommonPanelRanking` (implementing `RankingPolicy`) uses exact integer cross-products to rank by weighted mean, then mean impact, then mean execution, assigning shared competition ranks on exact ties. Publication requires every judge on the panel to have scored every current revision, commits atomically, and freezes edits. QR check-ins record the timestamp once; certificates can be verified by reference or exported as PDFs and MIME `.eml` drafts.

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

## Constraints

- Single-node, file-backed H2 database (`./data/invictus`); not configured for multi-instance deployment or external RDBMS pooling.
- No SMTP delivery: email export produces downloadable `.eml` drafts rather than sending mail.
- No self-service password reset or email verification; admins reset staff and user passwords directly from **Manage access**.
- Campus event activities use individual registrations (even when asking a short-answer team name); full team rosters, judging, and certificates apply only to the built-in Campus Hackathon.
- Licensed under [Apache-2.0](LICENSE) (`frontend/public/ASTRYX-LICENSE.txt` covers the bundled Astryx assets).
