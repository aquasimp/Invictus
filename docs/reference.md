# Invictus reference

[Back to the project](../README.md)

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

When two teams have the same weighted mean, mean impact breaks the tie, followed by mean execution. Still-equal teams share a competition rank (two joint first places are followed by third). See [RankingTest.java](../src/test/java/college/invictus/domain/RankingTest.java).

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

### Dashboard and interactions

- The dashboard adapts [Corbel by Code and Chill](https://21st.dev/@codeandchill/components/corbel-sales-dashboard). Its activity chart and CSV cover 14 calendar days in IST, including today. The chart counts dated registrations, check-ins and each team's first submission. Revisions do not count again. Totals can include older records without dates. Turning off **Show hackathon statistics** also removes the chart data and export from the public page.
- Select a day with the pointer or arrow keys. Switch the gauge between team submissions and participant check-ins. The heatmap compares daily totals and the donut shows the share of recorded actions in each category. These counts measure actions, so one participant can contribute both a registration and a check-in.
- The palette button in the header switches between Mono (default), Pastel, Ocean and Sage. The palette persists separately from the light, dark and system setting. The dashboard has a floating desktop dock. The sidebar button hides that dock and switches other pages to compact navigation. Phones keep the navigation drawer.
- On desktop, open **Poses** to choose one of 12 animations. Selecting a pose or pressing Escape closes the menu. Phones and touch tablets use automatic reactions only. Voice and Speaking use simulated levels without microphone input.
- Sign-in and registration load [Particle Agent by @movin](https://21st.dev/@movin/components/particle-agent) on demand. Focusing the email field opens the figure’s eyes. Focusing the password field makes it look down and close its eyes. The animation responds to focus without reading field values. Reduced motion uses still poses, and browsers without WebGL show a dotted pattern.
- The team directory and detail page use the same React folder. Focus or hover to fan out the member cards. A tap opens the team directly. Only the member count is passed to the illustration.

### Component structure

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

On macOS or Linux, run `./mvnw clean verify`. Maven installs frontend dependencies (`npm ci`), runs `tsc --noEmit && vite build`, executes the Java tests (capacity contention, cutoffs, judge coverage, publication, exports, social sign-in mocks, and full HTTP flows), and packages `target/invictus-1.0.0.jar`. See [CI workflow](../.github/workflows/verify.yml).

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
3. Sidebar collapse, chart keyboard controls, CSV export, `Ctrl+K` page finder, countdown timer, mobile drawer Escape dismissal, particle poses, password visibility and overflow checks across public pages.
4. Destructive `ConfirmDialog` exact-name locking and Escape dismissal, organiser and judge sessions, `SectionIndex`, React `LeaderboardView` without `/live.js`, mobile overflow at 360px and 404 error recovery.

### Local preview with disposable data

```powershell
$env:INVICTUS_ADMIN_EMAIL = 'preview@example.org'
$secret = Read-Host 'Temporary admin password (12+ characters)' -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
java -jar .\target\invictus-1.0.0.jar --server.address=127.0.0.1 --server.port=8181 '--spring.datasource.url=jdbc:h2:mem:invictusPreview;DB_CLOSE_DELAY=-1' --server.servlet.session.cookie.secure=false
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
