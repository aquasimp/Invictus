# Invictus implementation handoff

## Goal in three lines
Run a college hackathon from registration and team matching through event-day check-in and project submission.
Give judges a common rubric and organisers an auditable, publishable result with verifiable individual certificates.
Make the Java object model, tests and server-rendered interface easy to run, demonstrate and defend in a viva.

## Final feature list
- Public event overview, event schedule, announcements, live provisional standings and published results.
- Participant registration and sign-in, skill profiles, solo directory, open teams, create/join/leave with a four-person limit.
- Individual check-in pass with QR and manual reference, idempotent organiser check-in and downloadable attendance CSV.
- Team project links, pitch and immutable revision receipts. Use server time for the cutoff, show the deadline and preserve deadline changes with a reason.
- Judge work queue, one current scorecard per judge and revision, common weighted rubric, feedback, review coverage and deterministic shared ranks.
- Organiser overview, announcements, deadline control, roster, scoring progress, publication gate and issued certificate register.
- Persistent individual PDF certificates for eligible checked-in contributors, public verification and downloadable addressed email drafts with PDF attachments.
- Seeded organiser, participants, judges, teams, projects and scores. Optional demo access can be disabled. Responsive pages, core tests, one-command runner and viva README.

## Architecture and package layout
Single Spring Boot MVC application in package `college.invictus`, Java 21, Maven, embedded Tomcat and file-backed H2. Server-rendered HTML with shared components, local CSS and minimal browser scripting. Use Spring JDBC for explicit SQL, transactions and constraints.
- `domain` holds role-specific account subclasses, value objects, rubric, ranking policy and business exceptions.
- `service` holds event, team, submission, scoring and credential workflows with injected Clock. Centralise writes and enforce role, event-state and ownership checks.
- `data` holds schema, JDBC mapping and repeat-safe demo provisioning.
- `web` holds HTTP endpoints, session access, server-side rendering and form handling.
- `export` holds PDF, check-in QR, CSV and mail generation.
- `src/main/resources` holds schema, configuration and static design assets. Tests live under `src/test/java/college/invictus`.

## Decisions and reasons
- One campus event and one common panel keep operation and judging comparable. Each judge scores every current project before results can be published.
- Average rubric scores at full precision. Use impact then execution for ties and share rank when those also match. Display coverage for partial judging.
- A revision supersedes earlier reviews. Preserve old receipts and reviews, and count only the latest revision. Freeze edits after publication.
- Use local persistence, downloadable files and email previews so the full demonstration works without third-party accounts.
- Start with a seeded public workspace overview. Role access is explicit. Dates are stored as instants and displayed in Asia/Kolkata.
- The first four phases used cached dependencies. Maven Central is reachable again. Use ZXing for passes and Jakarta Mail for portable email drafts. Retain the H2 CSV writer and OpenPDF.
- Keep Java focused on event rules and HTTP orchestration. Move HTML into Thymeleaf templates so the views can be read and edited independently of the role workflows.

## Phases
- [x] 1. Runnable foundation: Maven runner, schema, demo event, shared layout and public overview.
- [x] 2. Registration and team operations: role sessions, event-day roster, QR passes, team matching and CSV.
- [x] 3. Project and judging workflows: receipts, deadlines, announcements, scorecards and provisional standings.
- [x] 4. Finalisation: publication checks, immutable certificate records, PDF, verification and email preview.
- [x] 5. Harden event timing and exports, exercise the domain and persistence rules with automated tests, and run the app.
- [x] 6. Move the server-rendered pages into Thymeleaf, improve day-of navigation and check each page on a running build.
- [x] 7. Walk through every role in a browser, inspect phone layout, finish README and viva guide, run a clean package, verify the archive and commit.

## Run and test
From the root use `.\mvnw.cmd spring-boot:run` on Windows or `./mvnw spring-boot:run` on macOS/Linux. Open http://localhost:8080. Run `.\mvnw.cmd test` or `./mvnw test`. With a populated Maven cache use `-o`. Data belongs under the ignored `data/` directory.


## Current status

All seven implementation phases are complete. The Java 21 Maven wrapper passed a clean verify with 11 tests. The packaged app ran through registration, joining and leaving a team, creation, two submission revisions, repeat check-in, two-judge scoring, final publication, and credential collection in real Chromium. The browser checked desktop and 390 × 844 phone layouts. The final event issued eight eligible certificates in the disposable run. The public verification page, CSV, PDF, email draft and ZIP were checked. The local demo uses a separate, open file-backed H2 event.

README.md includes the overview screenshot, setup commands, private-event configuration, routing, Mermaid class diagram, OOP map, demonstration script and 15 viva questions. The GitHub destination is https://github.com/aquasimp/Invictus on main. The verification workflow runs the Maven build on Temurin 21.

## Next three steps

1. For a demonstration, start the app with the wrapper command above and open the overview. Choose a role under Sign in.
2. To rehearse publication without closing the main demo, use a separate database, e.g. set INVICTUS_DB=jdbc:h2:mem:invictusRehearsal for that run. Follow the seven-step README walkthrough.
3. For future changes, run the full Maven verify lifecycle and repeat the affected role journey. Keep the server receipt, common-panel and certificate eligibility rules covered.

## Known issues and operating limits

- A deployment serves one campus event. Use a new database for a new event and retain the prior file for verification.
- The organiser downloads an addressed MIME draft and sends it from a mail client. The app sends no SMTP messages.
- The current workspace uses a .git pointer to Invictus.git. Normal Git commands work here and in a standard GitHub clone.
