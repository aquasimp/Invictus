# Invictus Event Manager

A Java 21 and Spring Boot application for organising college events. Each published event has one page for its schedule and every activity registration. The built-in Campus Hackathon also supports team submissions, judging and certificates.

[Class diagram](#class-diagram) · [OOP choices](#oop-choices) · [15 viva questions](#15-likely-viva-questions)

## Set up the first admin

Install JDK 21 and Node.js 24 with npm. Maven builds the React controls and packages them with the Spring Boot application. The packaged JAR runs on Java. On the first startup, Invictus creates the admin from the credentials you supply. In PowerShell, enter an unused email address and choose a password with at least 12 characters.

```powershell
$env:INVICTUS_ADMIN_EMAIL = Read-Host "Admin user ID (email)"
$secret = Read-Host "Admin password" -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

On macOS or Linux, export the two variables and run `./mvnw spring-boot:run`. Sign in using the admin email as your user ID, then use **Administration** to create organiser and judge accounts with their initial passwords. Staff can change those passwords from **My account**. Admin resets and staff access changes end the affected account’s existing sessions. [Open Invictus](http://localhost:8080)

The app uses the environment credentials only when a database has no admin. For an existing database, use an email that is free and the app adds the admin alongside existing accounts and events. An admin can set a password for an account that previously used Google sign-in by finding the person in **Manage access**. To start a live event with an empty database, set `INVICTUS_DB` to a new file path.

## Rehearse the event

| Role | What to try |
| --- | --- |
| Participant | Register, collect a QR pass, open a team folder, submit a project and revise it. Both receipts remain visible. |
| Organiser | Check in a participant twice, post an announcement and close submissions with a reason. Review missing scorecards and unusually wide score differences. |
| Judge | Score each current project for impact (40%), execution (40%) and originality (20%). Create at least two judge accounts for the common panel. |
| Organiser and participant | Publish after the cutoff and full review coverage. Checked-in team members can download an individual PDF. Anyone with its reference can verify the award. The organiser can also export all PDFs or download addressed email drafts. |

When two teams have the same weighted mean, mean impact and then mean execution break the tie. Teams still equal share a place. The [ranking tests](src/test/java/college/invictus/domain/RankingTest.java) cover both ordinary and shared ranks.

## Hackathon team folders

The **Teams** directory opens each roster in its own glass folder. Guests and participants see team names, participant names and colleges. Invictus serves email, skills and check-in information only to signed-in organisers and judges. Previous contact-sharing preferences no longer publish email addresses. Organisers can edit the team name, track and skills wanted until results are published.

Participants can add or update their college in **My workspace**. The theme-aware folder layout uses Thymeleaf and `src/main/resources/static/team-folders.css`, adapted from the supplied Glass Folder Cards design.

At hackathon registration, participants can start solo, join an open team, or create a team within the configured size limits. Copy the team folder link to preselect the team for a friend. Invite-only teams also require the six-character code shown on the team intake page.

## Run hackathons, cultural programmes and sports

1. In **Administration**, choose **Create hackathon** or **Create other event**. Pick a category or enter your own. Use **Continue directly to registration setup** to prefill a standalone activity, or create several activities such as singing, dance, javelin throw and shot put under one programme.
2. In the activity editor, set the schedule and registration window in IST. Registration opens at publication and closes at the activity start unless you set narrower dates. Choose team or individual registration, capacity, screening, waitlists and response edits. Each team uses one place. Pending and approved entries occupy capacity.
3. For team entries, set the minimum and maximum including the leader. Hackathons allow up to six people. Other activities allow up to ten. Enable **Collect member names, emails and colleges** for an editable roster. Email addresses must be distinct within the activity, and college is optional. The optional female-member requirement includes the leader and relies on the roster supplied by the participant.
4. Add registration questions. Enable **Accept file submissions** for a separate upload window, deadline, allowed formats, size limit (1–25 MB), instructions and replacement policy. Supported formats include PDF, PowerPoint, Word, XLSX, images, ZIP, CSV, TXT, MP3, WAV and MP4. Approved entrants can submit from the event or **My registrations**. The leader uploads for a team. A replacement supersedes the previous file.
5. Admins can add banner artwork and a PDF under **Banner & brochure**. Publish, then copy the registration link. For example, *Build India* gets `/build-india` and the next event with that name gets `/build-india-2`. Published links work before sign-in. Sign-in and account creation return entrants to the selected registration. Renaming keeps the original link. Deleted links stay retired. Use a publicly reachable Invictus host for sharing off campus.
6. Open **View roster** to review registrations, download files, check attendance and export CSV. Admins manage all events. Organisers manage their own campus events. Under **Administration → Homepage & access**, select a published event for the first banner or switch it off, show or hide the judged competition and its statistics, and enable or disable organiser accounts globally.
7. Pause registration to keep the page live, or unpublish to hide the event and keep records. Permanent deletion requires an admin and the exact name. Deleting a campus event removes its activities, entries, uploads, announcements and certificates. Deleting the last activity returns the event to drafts.

**Judged hackathon** uses the shared project gallery, judges, ranking and team folders for one competition at a time. Its rules and team limit live under **Event & deadline**. Members can resize their team in **Team intake** before the first submission if edits are allowed. If a female member is required, a participant confirms this at signup or in **My workspace** before submission. Admins can delete the judged competition and start another in **Administration**. This permanently removes the judged competition's teams, registrations, files, reviews, scores and certificates while preserving accounts and separate campus events.

## Design and test a registration form

Open **Form studio** for hackathon registration, team intake or project submission. Campus activities have the same editor under **Registration questions**. Adding custom fields replaces the single-question input for that activity.

- Add questions individually or start with a template. A form can have up to 40 fields, including section headings. For checkboxes, set a minimum or maximum number of choices if needed.
- Use **Conditional logic** to show follow-up questions. Hidden answers are omitted from submissions. For a required upload, removing a previous file requires a replacement.
- Use **Preview** and **Check answers** to try the browser validations. Preview files stay local. The server checks content and other rules on an actual submission.
- Save each stage before switching tabs. **Import / export** lets you copy and reload the form definition as JSON. **Undo** reverses the last structural edit before further changes.

## Configuration and tests

| Setting | Default or purpose |
| --- | --- |
| `PORT` | `8080` |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus`. One database holds multiple campus events. Use a different database name for an isolated rehearsal. |
| `INVICTUS_DB_PASSWORD` | Optional H2 database password. |
| `INVICTUS_ADMIN_EMAIL` | User ID for the first admin in this database. |
| `INVICTUS_ADMIN_PASSWORD` | Password for the first admin. Use at least 12 characters and at most 72 UTF-8 bytes. |
| `INVICTUS_SECURE_COOKIES` | Set to `true` when the public site uses HTTPS. Defaults to `false` for local HTTP. |

Run `./mvnw clean verify` (Windows: `.\mvnw.cmd clean verify`). The executable is `target/invictus-1.0.0.jar`. Tests cover team capacity under contention, cutoff timing, judge coverage, publication, exports and the HTTP journey. [CI workflow](.github/workflows/verify.yml)

### Browser regression test

After building the JAR, run the following commands from the repository root. The test starts its own loopback-only Java process with a fresh in-memory H2 database and temporary admin credentials.

```sh
cd frontend
npx playwright-core install chromium
npm run test:ui
```

For WebKit, install it with `npx playwright-core install webkit` and set `UI_BROWSER=webkit` before running the same test.

The browser test exercises the form editor, preview, registration retries, uploads, team intake, theme changes, shared activity links, campus signups and roster selection.

### Deploy a development demo to Zoho Catalyst

Invictus serves its pages and React controls from Spring Boot. In the Catalyst **Development** environment, use **Serverless → Compute → AppSail → Deploy from Console**. [AppSail console guide](https://docs.catalyst.zoho.com/en/serverless/help/appsail/catalyst-managed-runtimes/deploy-from-console/)

Build the upload ZIP from PowerShell with JDK 21 and Node.js 24 installed.

```powershell
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw 'Invictus build failed.' }
Compress-Archive -Path .\target\invictus-1.0.0.jar -DestinationPath .\target\invictus-appsail.zip -Force
```

Select **Catalyst-Managed Runtime → Java 21 → Java SE**, upload `target/invictus-appsail.zip`, and enter `java -jar invictus-1.0.0.jar` as the startup command. You can keep AppSail's default port of `9000`. Invictus reads the port Catalyst supplies through `X_ZOHO_CATALYST_LISTEN_PORT`. [Runtime configuration](https://docs.catalyst.zoho.com/en/serverless/help/appsail/catalyst-managed-runtimes/key-concepts/)

Add these environment variables in AppSail before deploying.

| Variable | Value |
| --- | --- |
| `INVICTUS_ADMIN_EMAIL` | The email you want to use for the first admin |
| `INVICTUS_ADMIN_PASSWORD` | Your own password of at least 12 characters and at most 72 UTF-8 bytes |
| `INVICTUS_SECURE_COOKIES` | `true` |
| `INVICTUS_DB` | `jdbc:h2:mem:invictus;DB_CLOSE_DELAY=-1` |

After deploying, open the **AppSail URL** shown on the service's Overview page and sign in with the admin credentials you set. The Slate URL belongs to the static deployment. [AppSail URLs](https://docs.catalyst.zoho.com/en/serverless/help/appsail/console/overview/)

The demo's in-memory database starts fresh on each instance. For a live event using the existing H2 setup, run Invictus on a single Java server with a persistent disk and put `INVICTUS_DB` on that disk. [AppSail instance lifecycle](https://docs.catalyst.zoho.com/en/serverless/help/appsail/appsail-basics/)

The Slate app in `deployment/slate` forwards page requests, assets, and form submissions to the AppSail service. For a new backend URL, update `appSailOrigin` in `next.config.mjs` and re-upload the Slate ZIP. Include `package.json`, `package-lock.json`, `next.config.mjs`, and `pages/` at the root of the ZIP. Slate builds it with **Next.js**, **Node 22**, and the `.next` build path. [Slate direct upload](https://docs.catalyst.zoho.com/en/slate/help/direct-upload/)

### Theme selector

Invictus renders reusable UI with Thymeleaf fragments in `src/main/resources/templates/fragments.html`. Shared styles are in `src/main/resources/static/style.css`, and `appearance.js` stores the selection and follows the device theme in System mode. The glass selector uses native radios and has no npm dependencies. Browsers that support the View Transition API crossfade the page when the palette changes. Reduced-motion settings switch the theme immediately.

<details>
<summary>Using the original selector in a separate React app</summary>

To use the original TSX component in a separate frontend, run `npx shadcn@latest init -t vite` and follow the prompts for the Vite React and TypeScript template. The template sets up Tailwind. In an existing Vite React TypeScript app, install `tailwindcss` and `@tailwindcss/vite`, add the Tailwind plugin to `vite.config.ts`, and import Tailwind from `src/index.css` before running `npx shadcn@latest init`. [shadcn Vite setup and alias configuration](https://ui.shadcn.com/docs/installation/vite)

Run `npm install styled-components` in that frontend for the supplied TSX. With `@` mapped to `src`, place `glass-radio-group.tsx` in `src/components/ui`. That folder matches the `@/components/ui/glass-radio-group` import and the shadcn UI alias. The style entry point is `src/index.css` in the Vite template and is configured in `components.json`.

</details>

### React controls

Reusable TypeScript components live in `frontend/src/components/ui`, with the `@/components/ui` alias used by shadcn. Tailwind utilities and the Invictus palette are wired through `frontend/src/controls.css`. The Astryx selector, date wheel, teammate counter, team capacity and event filters mount on the corresponding Thymeleaf pages. Run `npm ci` and `npm run build` from `frontend/` to check the controls independently.

### Liquid glass logo reveal

The logo uses a transparent CSS lens and the Invictus mark. It animates when it enters the viewport and when a pointer enters the logo. Reduced-motion settings show the steady mark.

## The Java design

Spring MVC controllers build view models for Thymeleaf. Services own transactions and call JDBC repositories. Campus event mutations lock the parent event row so concurrent registrations respect each activity's capacity. `EventGate` coordinates check-in, revisions and publication for the built-in hackathon. Export classes generate QR passes, CSV, PDF and MIME email drafts.

Password sign-in and registration live in `AccountController`. `AdminController` manages staff access and password resets. The live judging panel follows judge access, and publishing freezes its membership. Shared UI styles live in `style.css`. The sign-in layout uses `auth.css`, and the event overview loads its own `overview.css` and `countdown.js`.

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
