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
- [ ] 7. Walk through every role in a browser, inspect phone layout, finish README and viva guide, run a clean package, verify the archive and commit.

## Run and test
From the root use `.\mvnw.cmd spring-boot:run` on Windows or `./mvnw spring-boot:run` on macOS/Linux. Open http://localhost:8080. Run `.\mvnw.cmd test` or `./mvnw test`. With a populated Maven cache use `-o`. Data belongs under the ignored `data/` directory. Phase 1 supplies the runner and resolves final settings.

## Current status
Phases 1–6 are complete and committed (`5260437`). For Phase 7, `README.md` (with setup, architecture, route map, and viva defense guide) is written, `.\mvnw.cmd clean package` built `target/invictus-1.0.0.jar`, all 11 JUnit tests pass (`RankingTest`, `EventWorkflowTest`, `PrivateEventTest`, `WebFlowTest`), and the packaged JAR passed the full end-to-end Phase 7 workflow (register, team creation, submission + revision, organiser check-in, closing, scoring as both judges, publication, PDF/EML/ZIP collection, public verification, and restart persistence) on a disposable file-backed H2 database. The default `data/` directory remains clean so the next startup seeds a fresh open event.

## Next three steps
1. Enable Chrome remote debugging (`chrome://inspect/#remote-debugging`) and run the live browser walkthrough across every role and phone (`390x844`) viewport.
2. Tick Phase 7 complete in `PLAN.md` once the visual Chrome inspection finishes.

## Known issues
- Live Chrome DevTools inspection (`browser` subagent) is blocked until Google Chrome is running with remote debugging enabled (`DevToolsActivePort` was not found). Email remains a downloadable RFC 822 MIME draft for delivery by the organiser's mail client.
- Git metadata is Invictus.git in this workspace. Use ordinary git commands from the root.
