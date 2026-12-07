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
- Persistent individual PDF certificates for eligible checked-in contributors, public verification and email delivery through a local preview outbox.
- Seeded organiser, participants, judges, teams, projects and scores. Optional demo access can be disabled. Responsive pages, core tests, one-command runner and viva README.

## Architecture and package layout
Single Spring Boot MVC application in package `college.invictus`, Java 21, Maven, embedded Tomcat and file-backed H2. Java-rendered HTML views with shared components, local CSS and minimal browser scripting. Use Spring JDBC for explicit SQL, transactions and constraints.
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
- Workspace started empty. Java 21, Maven 3.9.9, Spring Boot 4.2.0, H2 and OpenPDF are cached. Maven Central DNS is unavailable in this environment. Choose compatible available libraries and document any implementation adaptations.

## Phases
- [x] 1. Runnable foundation: Maven runner, schema, demo event, shared layout and public overview.
- [x] 2. Registration and team operations: role sessions, event-day roster, QR passes, team matching and CSV.
- [x] 3. Project and judging workflows: receipts, deadlines, announcements, scorecards and provisional standings.
- [x] 4. Finalisation: publication checks, immutable certificate records, PDF, verification and email preview.
- [ ] 5. Verification and handoff: automated tests, browser journey for all roles, README and final clean build.

## Run and test
From the root use `.\mvnw.cmd spring-boot:run` on Windows or `./mvnw spring-boot:run` on macOS/Linux. Open http://localhost:8080. Run `.\mvnw.cmd test` or `./mvnw test`. With a populated Maven cache use `-o`. Data belongs under the ignored `data/` directory. Phase 1 supplies the runner and resolves final settings.

## Current status
All event stages now run. Finalisation requires the deadline to pass and two or more common-panel judges to review every current project. Publication snapshots checked-in contributors, freezes writes and issues verifiable credentials in one transaction. Verified a full HTTP publication journey through PDF, EML with attached PDF, public reference lookup and organiser batch ZIP.

## Next three steps
1. Add unit and integration tests for access, roster capacity, deadline edges, revisions, judging, ties, publication and exports.
2. Start a separate QA event and click through participant, judge and organiser in a real browser. Inspect desktop and mobile rendering.
3. Write README with Mermaid, OOP map, 15 viva answers and run instructions. Run final tests, commit phase 5 and package the project.

## Known issues
- Browser pass and automated tests are pending. Email is a downloadable MIME draft for delivery by the organiser's mail client; no SMTP credentials are needed.
- Git metadata is Invictus.git in this workspace. Build with the included wrapper, using -o here.
