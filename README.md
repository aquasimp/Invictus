# Invictus Event Manager

A Java 25, Spring Boot 4, and React 19 application for running college events. Each published event gets one shareable page for its schedule and activity registrations. The built-in Campus Hackathon also supports team folders, custom multi-stage forms, project submissions, common-panel judging, live standings, and verifiable PDF certificates.

[Setup](#set-up-the-first-admin) · [Frontend architecture](#frontend-architecture) · [Configuration and tests](#configuration-and-tests) · [Class diagram](#class-diagram) · [OOP choices](#oop-choices) · [15 viva questions](#15-likely-viva-questions)

## Set up the first admin

Install JDK 25 and Node.js 24 with npm. Maven builds the React frontend and packages it inside the Spring Boot JAR. The packaged JAR runs on Java alone.

On first startup, Invictus creates the admin account from the credentials in your environment. Choose an unused email and a password of at least 12 characters (at most 72 UTF-8 bytes).

```powershell
$env:INVICTUS_ADMIN_EMAIL = Read-Host "Admin user ID (email)"
$secret = Read-Host "Admin password" -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

On macOS or Linux, export `INVICTUS_ADMIN_EMAIL` and `INVICTUS_ADMIN_PASSWORD` and run `./mvnw spring-boot:run`. Open [http://localhost:8080](http://localhost:8080), sign in with the admin email, and use **Administration** to create organiser and judge accounts. Staff can change their password from **Sign-in methods**. Password resets and access changes immediately end the affected account's existing sessions.

The app reads the bootstrap admin variables only when the database has no admin. Against an existing database without an admin, supply a free email and the new admin is added alongside existing records. Admins can set a password for an account that previously used social sign-in under **Manage access**. To start fresh with a separate file database, point `INVICTUS_DB` at a new path.

## Participant sign-in with Google, GitHub, and X

Register a web application with each provider you want to enable using the exact callback URL for the origin where users open Invictus.

| Provider | Environment variables | Local callback |
| --- | --- | --- |
| [Google](https://developers.google.com/identity/openid-connect/openid-connect) | `INVICTUS_GOOGLE_CLIENT_ID`, `INVICTUS_GOOGLE_CLIENT_SECRET` | `http://localhost:8080/login/oauth2/code/google` |
| [GitHub OAuth App](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps) | `INVICTUS_GITHUB_CLIENT_ID`, `INVICTUS_GITHUB_CLIENT_SECRET` | `http://localhost:8080/login/oauth2/code/github` |
| [X OAuth 2.0 web app](https://docs.x.com/fundamentals/authentication/oauth-2-0/user-access-token) | `INVICTUS_TWITTER_CLIENT_ID`, `INVICTUS_TWITTER_CLIENT_SECRET` | `http://localhost:8080/login/oauth2/code/twitter` |

Set each pair in the server environment and restart Invictus. A button appears on **Sign in** and **Join Invictus** only when both values are set. Keep secrets outside source control. On a hosted deployment, set `INVICTUS_OAUTH_ORIGIN` to the public HTTPS origin without a trailing slash, register matching callbacks, and set `INVICTUS_SECURE_COOKIES=true`. Per-provider overrides are `INVICTUS_GOOGLE_REDIRECT_URI`, `INVICTUS_GITHUB_REDIRECT_URI`, and `INVICTUS_TWITTER_REDIRECT_URI`.

Google requires a verified email. GitHub reads the [verified primary email](https://docs.github.com/en/rest/users/emails) with the `user:email` scope. For X, enable email access with scopes `users.read`, `tweet.read`, and `users.email` so the profile includes `confirmed_email`.

New participants confirm their display name and complete the relevant registration form. Existing participants can link another provider with the same verified email under **My account -> Sign-in methods**. Staff and admin accounts always use passwords. Provider IDs are stored and access tokens are discarded right after sign-in.

## Roles and core flows

| Role | Actions |
| --- | --- |
| Participant | Register, collect a QR entry pass, browse campus events, create or join a hackathon team folder, submit and revise projects with timestamped receipts, and download certificates. |
| Organiser | Run check-in (duplicate scans keep the original timestamp), manage schedules and announcements, configure forms and screening, review coverage and score splits, export CSV/ZIP files, and publish results. |
| Judge | Work through the assigned review queue and score current revisions with weighted criteria (default: 40% impact, 40% execution, 20% originality) and required written feedback. |
| Admin | Control homepage banners and global organiser access, manage staff accounts and password resets, launch or delete the judged hackathon, and manage all campus events. |

When two teams have the same weighted mean, mean impact breaks the tie, followed by mean execution. Still-equal teams share a competition rank (two joint first places are followed by third). See [RankingTest.java](src/test/java/college/invictus/domain/RankingTest.java).

## Hackathon team folders

The **Teams** directory displays each team roster in a theme-aware glass folder (`src/main/resources/static/team-folders.css`).

- Guests and participants see only team names, participant names, and colleges.
- Email addresses, skills, and check-in timestamps are served only to signed-in organisers and judges.
- Participants can update their college from **My workspace**.
- Organisers can edit team name, track, and skills wanted until results are published.
- At signup, participants can start solo, join an open team, or create a team within the configured limits. Invite-only teams require the six-character code shown on the team intake page.

## Campus events, cultural programmes, and sports

1. In **Administration**, pick **Create hackathon** or **Create other event**. Choose a preset category or enter a custom one. Check **Continue directly to registration setup** for a standalone competition, or add multiple activities (singing, dance, javelin throw, shot put) under one programme.
2. In the activity editor, set IST timings and optional registration windows. Registration opens at publication and closes at activity start unless narrowed. Choose individual or team mode, capacity, screening, waitlists, and whether entrants may edit responses. Pending and approved entries both consume capacity.
3. For team activities, set min and max size including the leader (up to 6 for hackathons, up to 10 for other events). Enable **Collect member names, emails and colleges** for an editable roster with distinct emails per activity. The optional female-member rule counts the leader.
4. Add custom questions and optionally enable **Accept file submissions** with its own window, deadline, formats, size limit (1 to 25 MB), instructions, and replacement policy. Supported types: PDF, PPT, PPTX, DOC, DOCX, XLSX, PNG, JPG, JPEG, WEBP, ZIP, CSV, TXT, MP3, WAV, and MP4.
5. Admins can attach banner artwork and a brochure PDF under **Banner & brochure**. Publishing creates a stable short link (for example `/build-india`, then `/build-india-2` for a second event with the same title). Links work before sign-in, and login/signup return entrants to the selected activity. Renaming preserves the link; deleted links stay retired.
6. Use **View roster** for quick pass-code check-in, search, status filtering, screening, bulk actions, awards, response summaries, CSV exports, and ZIP downloads. Admins control the first homepage banner (automatic, off, judged hackathon, or any published event), hackathon visibility, stats visibility, and global organiser access under **Administration -> Homepage & access**.
7. Pause registration to keep the page public, unpublish to hide the event while keeping records, or permanently delete via exact-name confirmation (admin only). Deleting the judged hackathon preserves accounts and independent campus events.

## Form studio

Open **Form studio** for hackathon registration, team intake, and project submission, or use **Registration questions** inside any campus activity editor.

- Up to 40 fields per form, including section headers, single choice, dropdown, checkboxes (with optional min/max selection count), linear scale, consent, email, phone, HTTPS URL, date, time, number, and file upload.
- Conditional logic shows or hides follow-up questions and omits hidden answers on submit. Circular dependencies are rejected on import and save.
- **Preview** lets you test client validations with local-only files before saving.
- **Import / export** reads and writes the form definition as JSON. **Undo** reverts the last structural change.

## Frontend architecture

The UI uses React 19, strict TypeScript, Vite 7, Tailwind CSS v4, Lucide icons, Framer Motion, and `@astryxdesign/core` for enhanced selects. Production bundles build to `target/classes/static/invictus-ui/controls.js` and `controls.css`.

- `frontend/src/components/primitives/`: shared typed components (`PageHeader`, `StatusBadge`, `ScreeningBadge`, `MetricCard`, `MetricsGrid`, `EmptyState`, `AlertBanner`, `ActionBar`, `SectionCard`, `ConfirmDialog`, `DataTable`, `EventCard`, `Timeline`, `TabsBar`, and `SkeletonBlock`).
- `frontend/src/app/`: shell navigation, mobile drawer with focus trap and Escape dismissal, `Ctrl`/`Cmd+K` page finder, `SectionIndex` with active tracking, typed `DashboardView`, `HackathonOverview`, `LeaderboardView` (30s visibility-aware polling, abort cleanup, score-change highlight, and final lock), and destructive confirmation modal enhancers for `/admin` and `/organiser/events/{slug}`.
- `frontend/src/components/ui/`: lazy-loaded controls (`AstryxSelector`, `DateWheelField`, `TeammateSelector`, `EventFilter`, `TeamRoster`, and `FormBuilder`).
- Explicit typed JSON contracts: Spring controllers emit escaped payloads (`shellPayload`, `homePayload`, `hackathonPayload`, `eventsPayload`, `leaderboardPayload`) using Jackson `JsonMapper` so React never scrapes nested markup and never receives sensitive account/session data on public routes.
- Theme support: System, Light, and Dark modes persist via `invictus-theme`. `appearance.js` applies the resolved theme synchronously in `<head>` to avoid a flash of unstyled content and switches smoothly with CSS color transitions (instant under `prefers-reduced-motion: reduce`).
- Native progressive layers retained intentionally:
  - Thymeleaf SSR markup remains as an accessible fallback, preserves CSP (`script-src 'self'`), and satisfies server HTTP integration tests.
  - `dynamic-forms.js` remains the single owner of conditional field evaluation, file dropzones, editable member slots (`[data-members][data-min][data-max]`), bulk select-all, and `X-Invictus-Form` / `X-CSRF-Token` submission retries that keep attached files intact.
  - `page-loading.js` manages cross-page loading skeletons and dispatches `invictus:close-drawer` so the React drawer closes during navigation.
  - `static/live.js` and `static/workspace.js` are no longer loaded by `leaderboard.html` or `workspace.html`; their files remain on disk only because `WebFlowTest` verifies `GET /live.js` returns 200.

## Configuration and tests

| Setting | Default or purpose |
| --- | --- |
| `PORT` | `8080` |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus` (use a different path or in-memory URL for isolated rehearsals) |
| `INVICTUS_DB_PASSWORD` | Optional H2 database password |
| `INVICTUS_ADMIN_EMAIL` | User ID for the first admin when the database has none |
| `INVICTUS_ADMIN_PASSWORD` | Password for the first admin (12+ chars, max 72 UTF-8 bytes) |
| `INVICTUS_SECURE_COOKIES` | `false` locally; set `true` behind HTTPS |
| `INVICTUS_OAUTH_ORIGIN` | Public origin for OAuth callbacks when hosted |

### Build and Java tests

Run from the repository root (PowerShell with Java 25 and Node 24 on `PATH`):

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress verify
```

On macOS or Linux: `./mvnw clean verify`. Maven installs frontend dependencies (`npm ci`), runs `tsc --noEmit && vite build`, executes all 32 Java tests (capacity contention, cutoffs, judge coverage, publication, exports, social sign-in mocks, and full HTTP flows), and packages `target/invictus-1.0.0.jar`. See [CI workflow](.github/workflows/verify.yml).

### Browser regression tests

After packaging the JAR, run Playwright against an isolated loopback server with in-memory H2 and temporary admin credentials:

```powershell
cd frontend
npx.cmd playwright-core install chromium webkit
$env:UI_BROWSER = 'chromium'; npm.cmd run test:ui
$env:UI_BROWSER = 'webkit'; npm.cmd run test:ui
Remove-Item Env:UI_BROWSER
```

The four scenarios cover:
1. Form studio import/cycles/preview, dynamic registration retries with files, team intake, campus activity creation, shared links, editable responses, clipboard fallback, event filtering, and light/dark theme persistence.
2. Admin sharing a hackathon, growing a 6-member team with eligibility checks, file submission, deleting the judged hackathon, and confirming separate campus events remain intact.
3. Workspace navigation, dashboard metrics, `Ctrl+K` page finder, countdown timer, mobile drawer Escape dismissal, password visibility toggle, and overflow checks across public pages.
4. Destructive `ConfirmDialog` exact-name locking and Escape dismissal, `SectionIndex`, React `LeaderboardView` without `/live.js`, mobile overflow at 360px, and 404 error recovery.

### Local preview with disposable data

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:INVICTUS_ADMIN_EMAIL = 'preview@example.org'
$secret = Read-Host 'Temporary admin password (12+ characters)' -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
java -jar .\target\invictus-1.0.0.jar --server.address=127.0.0.1 --server.port=8181 '--spring.datasource.url=jdbc:h2:mem:helium;DB_CLOSE_DELAY=-1' --server.servlet.session.cookie.secure=false
```

Open [http://127.0.0.1:8181/](http://127.0.0.1:8181/). Stop with `Ctrl+C`.

### Deploy a development demo to Zoho Catalyst

In Catalyst **Development**, open **Serverless -> Compute -> AppSail -> Deploy from Console**. [AppSail console guide](https://docs.catalyst.zoho.com/en/serverless/help/appsail/catalyst-managed-runtimes/deploy-from-console/)

```powershell
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw 'Invictus build failed.' }
Compress-Archive -Path .\target\invictus-1.0.0.jar -DestinationPath .\target\invictus-appsail.zip -Force
```

Select **Catalyst-Managed Runtime -> Java 25 -> Java SE**, upload `target/invictus-appsail.zip`, and set the startup command to `java -jar invictus-1.0.0.jar`. Invictus reads `X_ZOHO_CATALYST_LISTEN_PORT`, so port `9000` works out of the box.

Set these environment variables in AppSail:

| Variable | Value |
| --- | --- |
| `INVICTUS_ADMIN_EMAIL` | Admin login email |
| `INVICTUS_ADMIN_PASSWORD` | Password (12+ chars, max 72 UTF-8 bytes) |
| `INVICTUS_SECURE_COOKIES` | `true` |
| `INVICTUS_DB` | `jdbc:h2:mem:invictus;DB_CLOSE_DELAY=-1` |

The in-memory database resets on instance restart. For a live event with persistent H2 storage, run on a single Java host with a persistent disk and point `INVICTUS_DB` at that path. The proxy app in `deployment/slate` forwards requests to AppSail; update `appSailOrigin` in `next.config.mjs` when changing the backend URL and zip `package.json`, `package-lock.json`, `next.config.mjs`, and `pages/` at the archive root (Next.js, Node 22, `.next`).

## The Java design

Spring MVC controllers construct authorized view models and escaped JSON payloads. Services own transactions and call JDBC repositories. Campus event mutations lock the parent event row so concurrent signups enforce capacity accurately. `EventGate` coordinates check-in, submission revisions, and publication for the built-in hackathon. Export classes generate QR passes, CSV rosters, OpenPDF certificates, and MIME email drafts.

Password sign-in and registration live in `AccountController`, OAuth flows live in `SocialController` and `SocialProviders`, and `AdminController` manages staff accounts, passwords, and homepage configuration. Live judging follows judge access, and publication freezes panel membership.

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
| Inheritance | [Account and its permitted roles](src/main/java/college/invictus/domain/Account.java) | Shared identity fields across roles; each subclass defines its own workspace. |
| Polymorphism | [AccountController](src/main/java/college/invictus/web/AccountController.java) | After authentication, `actor.deskPath()` dispatches to the signed-in role. |
| Encapsulation | [Scorecard](src/main/java/college/invictus/domain/Scorecard.java) | Constructor validates bounds and feedback; scoring method owns rubric weights. |
| Interface and Strategy | [RankingPolicy](src/main/java/college/invictus/domain/RankingPolicy.java) and [CommonPanelRanking](src/main/java/college/invictus/domain/CommonPanelRanking.java) | Both the live leaderboard and final publication use the same ranking contract. |
| Composition | [CertificateEmail](src/main/java/college/invictus/export/CertificateEmail.java) | Email drafts compose the PDF generator to attach the exact downloadable certificate. |
| Custom exception | [EventRuleException](src/main/java/college/invictus/domain/EventRuleException.java) and [RuleAdvice](src/main/java/college/invictus/web/RuleAdvice.java) | Services reject rule violations and roll back transactions; the web layer renders actionable feedback. |

### 15 likely viva questions

1. **Where does Invictus use inheritance?** `Organiser`, `Participant`, and `Judge` extend the sealed `Account` class (`Admin` further extends `Organiser`), inheriting identity fields while supplying role-specific workspace paths.
2. **Where does runtime polymorphism occur?** After login, `actor.deskPath()` routes an admin to `/admin`, an organiser to `/organiser`, a judge to `/judge`, and a participant to `/participant` through an `Account` reference.
3. **What does a scorecard encapsulate?** Three integer scores between 0 and 10 plus required feedback. Its constructor enforces bounds and `weighted()` computes the total out of 100.
4. **Why make ranking an interface?** Both the live board and final publication depend on `RankingPolicy`, so tie-break or rubric ordering can change behind the same contract.
5. **Why a custom exception?** `EventRuleException` represents recoverable rule rejections such as a full team or expired cutoff. Spring rolls back the transaction and `RuleAdvice` renders an actionable page.
6. **What happens when two people claim the last team place?** Both transactions lock the parent event row before checking capacity. The second reads the committed state and rejects the overflow entry.
7. **Which clock decides whether a project arrived in time?** The server samples its injected `Clock` after taking the event lock. Receipts must be strictly before the deadline; the UI formats times in IST.
8. **How are deadline disputes resolved?** Every accepted revision carries a timestamped receipt. Deadline edits record the old cutoff, new cutoff, organiser, and reason in the event feed.
9. **How do you protect a teammate's recent edit?** Submission forms include the expected revision number. Conflicting stale edits are rejected, while identical retries in the open window return the original receipt.
10. **Why does a revision need fresh reviews?** Scorecards reference a specific project revision so prior evidence remains attached to the version the judge reviewed.
11. **How do you compare teams with different review counts?** Provisional standings use mean scores via exact integer cross-products. Final publication requires every judge to review every current project.
12. **How are ties resolved?** Compare weighted mean, then mean impact, then mean execution. Still-equal teams share a rank, so two joint first places are followed by third.
13. **How does check-in handle a duplicate scan?** Each QR encodes an opaque reference. The update writes the check-in timestamp only when null, keeping the first scan time.
14. **Why is publication transactional?** Eligibility decisions, certificate records, and the publication timestamp commit atomically. Repeat requests return the existing count and lock further edits.
15. **How do you demonstrate these rules?** `RankingTest` checks ties, `EventWorkflowTest` checks cutoffs and issuance, `PrivateEventTest` races two joins, `SocialSignInTest` checks mocked OAuth flows, and `WebFlowTest` exercises HTTP journeys. Run `./mvnw verify`.
