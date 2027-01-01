# Invictus Event Manager

**Campus events and hackathons, from registration to verified certificates.**

Invictus gives each campus event a shareable page with a schedule and activity signups. For a judged hackathon, teams can submit revisions, judges can review the current work, and organisers can check scoring coverage before publishing results.

[Quick start](#quick-start) · [Event workflow](#event-workflow) · [Architecture](#architecture) · [Build and test](#build-and-test) · [Configuration](#configuration) · [Build status](https://github.com/aquasimp/Invictus/actions/workflows/verify.yml)

## Interface preview

![Invictus dashboard with the Pastel palette, activity chart and submission gauge](docs/dashboard.jpg)

<details>
<summary>View the sign-in screen</summary>

![Invictus sign-in in dark mode with the particle figure and its Poses button](docs/sign-in.jpg)

The figure reacts to field focus without reading credentials. On desktop, **Poses** opens a choice of 12 animations. Phones and touch tablets use automatic reactions.

</details>

## Quick start

Install **JDK 25** and **Node.js 24** with npm. Use the included Maven wrapper from the repository root. Maven builds React and packages it with Spring Boot in a single executable JAR.

For the first run, choose an unused admin email and a password of at least 12 characters and at most 72 UTF-8 bytes.

**Windows PowerShell**

```powershell
$env:INVICTUS_ADMIN_EMAIL = Read-Host "Admin user ID (email)"
$secret = Read-Host "Admin password" -AsSecureString
$env:INVICTUS_ADMIN_PASSWORD = [pscredential]::new($env:INVICTUS_ADMIN_EMAIL, $secret).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

**macOS or Linux with Bash**

```bash
read -rp "Admin email: " INVICTUS_ADMIN_EMAIL
read -rsp "Admin password: " INVICTUS_ADMIN_PASSWORD
echo
export INVICTUS_ADMIN_EMAIL INVICTUS_ADMIN_PASSWORD
./mvnw spring-boot:run
```

Open [localhost:8080](http://localhost:8080) and sign in. In **Administration**, create organiser and judge accounts. Bootstrap credentials apply only when the database has no admin. Changing those variables later will not reset an existing account.

## Event workflow

| Role | First action | Where it leads |
| --- | --- | --- |
| Admin | Create staff accounts and configure homepage visibility | A published event page with a link to share |
| Organiser | Set deadlines, team rules, forms and scoring criteria | Registration, QR check-in, review coverage and publication |
| Participant | Register and create or join a team | A submission receipt, revision history and a downloadable certificate |
| Judge | Open the review queue | Weighted scores and written feedback on current submissions |

The dashboard shows 14 calendar days of activity in IST. Each team contributes its first submission once. Revisions do not inflate the chart. Export the daily totals as CSV or select a day to inspect its count.

Use the palette button to choose **Mono**, **Pastel**, **Ocean** or **Sage**. The system, light and dark settings work independently. Both preferences persist in the browser.

### What happens when plans change?

| What happens | What Invictus does | Evidence |
| --- | --- | --- |
| Two people try to claim the last team seat | The first successful join fills it. The other request cannot overbook. | [Concurrent join test](src/test/java/college/invictus/PrivateEventTest.java#L180) |
| A team edits a scored submission | The first review stays with its revision. Every judge must score the replacement. | [Revision test](src/test/java/college/invictus/EventWorkflowTest.java#L100-L124) |
| An organiser scans the same QR pass twice | The second scan returns a duplicate result and keeps the original check-in time. | [Check-in test](src/test/java/college/invictus/EventWorkflowTest.java#L90-L98) |

## Architecture

| Layer | Responsibility |
| --- | --- |
| [Java domain](src/main/java/college/invictus/domain) | Account roles, competition rules and ranking policies |
| [Spring services](src/main/java/college/invictus/service) | Registration, team management, submissions and judging |
| [Web layer](src/main/java/college/invictus/web) | Routing, session checks and authorised data for Thymeleaf and React |
| [React 19 frontend](frontend/src) | TypeScript components, dashboards, form controls and WebGL interactions |
| [Data and exports](src/main/java/college/invictus/data) | H2 persistence, with [PDF and CSV generation](src/main/java/college/invictus/export) |

See the [class diagram and OOP examples](docs/java-design.md) for the relationship between roles, policies and services.

## Configuration

Use [`.env.example`](.env.example) as a reference when setting environment variables. The default port is `8080`. Set `INVICTUS_DB` to a separate database path for rehearsals and `INVICTUS_SECURE_COOKIES=true` when serving over HTTPS.

See [configuration and tests](docs/reference.md#configuration-and-tests) for the full settings and [participant sign-in](docs/reference.md#participant-sign-in-with-google-github-and-x) for optional OAuth providers.

## Build and test

| Task | Windows PowerShell | macOS or Linux |
| --- | --- | --- |
| Build and run Java tests | `.\mvnw.cmd clean verify` | `./mvnw clean verify` |
| Launch the packaged app | `java -jar target/invictus-1.0.0.jar` | `java -jar target/invictus-1.0.0.jar` |

After packaging, run the [Playwright scenarios](docs/reference.md#browser-regression-tests) in Chromium and WebKit. They use disposable H2 databases and cover all four roles, file uploads, responsive navigation, palette selection and the 12 particle states.

## Deployment

The JAR runs on Java 25 without Node.js. The default H2 database lives under `./data`. Use a single Java instance with persistent storage for a live event. A static frontend host alone cannot run sign-in, uploads or judging.

- [Environment variables and OAuth](docs/reference.md#configuration-and-tests)
- [Disposable local preview](docs/reference.md#local-preview-with-disposable-data)
- [Zoho Catalyst development deployment](docs/reference.md#deploy-a-development-demo-to-zoho-catalyst)
- [Dashboard and Particle Agent credits](docs/reference.md#dashboard-and-interactions)

## License

Invictus uses the [Apache 2.0 license](LICENSE). The bundled Astryx assets have a [separate license](frontend/public/ASTRYX-LICENSE.txt).
