# Invictus

A Java 21 and Spring Boot application for running a college hackathon from QR check-in to final certificates. Each team submits a timestamped revision. Judges review that exact revision, and the organiser can see who still owes a scorecard before publishing the results.

![Invictus event overview, showing attendance, submissions and the event schedule](docs/overview.png)

[Class diagram](#class-diagram) · [OOP choices](#oop-choices) · [15 viva questions](#15-likely-viva-questions)

## Run the seeded event

Install JDK 21. The Maven wrapper downloads the build tools and dependencies on first use.

```bash
./mvnw spring-boot:run
```

On Windows PowerShell, run `.\mvnw.cmd spring-boot:run`. Open [Invictus](http://localhost:8080), select **Sign in**, then open **Explore the demo** and choose a role. The first startup seeds an open event with teams, solo participants and partially reviewed projects. The H2 file keeps the event between restarts.

## Rehearse the event

| Role | What to try |
| --- | --- |
| Participant | Register, collect a QR pass, find teammates by skill, submit a project and revise it. Both receipts remain visible. |
| Organiser | Check in a participant twice, post an announcement and close submissions with a reason. Review missing scorecards and unusually wide score differences. |
| Judge | Score each current project for impact (40%), execution (40%) and originality (20%). Use the second demo judge to complete the common panel. |
| Organiser and participant | Publish after the cutoff and full review coverage. Checked-in team members can download an individual PDF. Anyone with its reference can verify the award. The organiser can also export all PDFs or download addressed email drafts. |

When two teams have the same weighted mean, mean impact and then mean execution break the tie. Teams still equal share a place. The [ranking tests](src/test/java/college/invictus/domain/RankingTest.java) cover both ordinary and shared ranks.

## Configuration and tests

| Setting | Default or purpose |
| --- | --- |
| `PORT` | `8080` |
| `INVICTUS_DB` | `jdbc:h2:file:./data/invictus`. Use a new database name for a separate event or rehearsal. |
| `INVICTUS_DB_PASSWORD` | Optional H2 database password. |
| `INVICTUS_DEMO` | Defaults to `true`. Set to `false` for a private event. |
| `INVICTUS_ORGANISER_PASSWORD` | For a new private database, set a passphrase of at least 12 characters and sign in as `organiser@invictus.test`. |
| `INVICTUS_GOOGLE_CLIENT_ID` | OAuth client ID for a Google Web application. |
| `INVICTUS_GOOGLE_CLIENT_SECRET` | OAuth client secret. Set both Google credentials to enable the button. |
| `INVICTUS_GOOGLE_REDIRECT_URI` | Defaults to `http://localhost:8080/login/oauth2/code/google` and follows `PORT`. For hosting, use the public HTTPS URL with the same callback path. |
| `INVICTUS_SECURE_COOKIES` | Set to `true` when the public site uses HTTPS. Defaults to `false` for local HTTP. |

Run `./mvnw clean verify` (Windows: `.\mvnw.cmd clean verify`). The executable is `target/invictus-1.0.0.jar`. Tests cover team capacity under contention, cutoff timing, judge coverage, publication, exports and the HTTP journey. [CI workflow](.github/workflows/verify.yml)

### Enable Google sign-in

Create a **Web application** OAuth client in Google Auth Platform. Register `http://localhost:8080/login/oauth2/code/google` as an authorised redirect URI for local testing, then supply the client ID and secret as environment variables before starting Invictus. If your Google app is in testing mode, add the Google accounts you plan to use as test users. The redirect URI must match the application's configured URL exactly. [Google OpenID Connect setup](https://developers.google.com/identity/openid-connect/openid-connect)

The login page displays **Continue with Google** even before setup. It becomes clickable once both OAuth credentials are set and the server restarts.

First-time Google users can register as participants while submissions are open. Existing participants with the same email confirm their Invictus password once to link accounts. Organisers and judges use their assigned Invictus credentials. Returning Google participants can sign in after registration closes.

### Theme selector

Invictus renders reusable UI with Thymeleaf fragments in `src/main/resources/templates/fragments.html`. Shared styles are in `src/main/resources/static/style.css`, and `appearance.js` stores the selection and follows the device theme in System mode. The glass selector uses native radios and has no npm dependencies. Browsers that support the View Transition API crossfade the page when the palette changes. Reduced-motion settings switch the theme immediately.

<details>
<summary>Using the original selector in a separate React app</summary>

To use the original TSX component in a separate frontend, run `npx shadcn@latest init -t vite` and follow the prompts for the Vite React and TypeScript template. The template sets up Tailwind. In an existing Vite React TypeScript app, install `tailwindcss` and `@tailwindcss/vite`, add the Tailwind plugin to `vite.config.ts`, and import Tailwind from `src/index.css` before running `npx shadcn@latest init`. [shadcn Vite setup and alias configuration](https://ui.shadcn.com/docs/installation/vite)

Run `npm install styled-components` in that frontend for the supplied TSX. With `@` mapped to `src`, place `glass-radio-group.tsx` in `src/components/ui`. That folder matches the `@/components/ui/glass-radio-group` import and the shadcn UI alias. The style entry point is `src/index.css` in the Vite template and is configured in `components.json`.

</details>

## The Java design

Spring MVC controllers build view models for Thymeleaf. Services own transactions and call JDBC repositories. `EventGate` locks the single event row before a mutation so a concurrent check-in, revision or publication sees a consistent event state. Export classes generate QR passes, CSV, PDF and MIME email drafts.

Password sign-in and registration live in `AccountController`. `GoogleOAuthConfiguration` handles the provider exchange and `GoogleAccountController` handles the return to Invictus and password confirmation for existing accounts. Shared UI styles live in `style.css`. The sign-in layout uses `auth.css`, and the event overview loads its own `overview.css` and `countdown.js`.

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
