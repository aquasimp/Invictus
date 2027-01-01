# Invictus Explore

## Try both sides locally

Build the JAR with Java 25 and Node 24 using `./mvnw verify` or `.\mvnw.cmd verify`. From the repository root, run `npm --prefix frontend run preview:explore`. This binds a new Java process to a loopback port and prints its address and disposable credentials. Use separate browser profiles for the host and participant. Stop the process with Ctrl+C to discard the demo.

The preview uses six fictional opportunities, three opt-in profiles and a sample project. The sample meeting and project URLs point to example.org. A normal launch uses the configured H2 database. It includes six original practice tracks and four portfolio briefs. Only real organiser posts, published events and participant submissions populate the rest of that installation.

## Participant tour

1. Open **Explore** and create an account. This registration returns you to the selected page without enrolling you in a hackathon. You can join a hackathon later from **My workspace**.
2. Save a listing. **My activity** combines your saved deadlines, confirmed sessions and approved campus activities. Download an individual calendar file with a 30-minute reminder. Times in the interface use IST.
3. Add a profile headline and comma-separated skills. Recommendations compare exact skill tags ignoring case. Passing a practice track with 3/3 adds its skill to recommendations. Retaking a track preserves the best score. These are self-study results.
4. Choose a brief under **Learn & practice**. Save an HTTPS demo or repository link with a summary. Your work stays private unless you enable a public profile and explicitly share that project. Public entries appear in **Showcase**. Editing the work resets its votes.
5. Open **Team up**, enter up to ten target skills and choose one to five open seats. The team builder checks combinations of filtered profiles, maximises coverage and breaks ties by using fewer seats. A match starts as a request. After acceptance the pair can exchange private messages. Joining an official event team still uses event registration.
6. Use **My activity** to create inbox alerts for words such as “Design” or “Remote”. New listings match against the title, company, type, location, mode and skills. The inbox shows the latest 40 updates. Chat checks for updates every five seconds while visible.
7. Apply with a pitch and optional résumé or portfolio link. Competition entries require a link. A free booking immediately reserves a seat. Paid bookings hold a seat during checkout and release the meeting link after payment verification. Cancel before the start to release a booking and request a full refund. The service checks session overlaps against existing bookings and approved campus activities. If an activity has no end time, only its start instant is known.
8. Open **Inbox** or **My activity** to see the host’s latest instructions and accept or turn down an offer.

## Host tour

**Host studio** is available to organisers and admins. Admins can manage every listing. An organiser can review only their own listings. Admin controls over organiser access apply to Explore as well.

- Create a job, internship, scholarship, competition, workshop or mentorship slot. Publish one listing per session. Online sessions require a private HTTPS meeting link. It appears for booked participants and the authorised reviewers of their bookings.
- Specify eligibility in plain language for participants and reviewers. An optional practice prerequisite and a separate one-attempt timed assessment are enforced by the server. Set 1–12 multiple-choice questions, a time limit and a pass mark. The listing deadline caps the attempt. Refreshing keeps the original deadline. Only submitted choices are graded. No camera monitoring or automated identity verification is performed.
- **Team up** lets a host send a public profile one invitation per open listing. Candidates choose whether to apply.
- In blind review, the initial queue hides the system's name, email and work URL fields. Applicants should omit identifying information from their free text. Shortlisting reveals the contact fields. Next steps include interview, offer, acceptance, withdrawal and decline. Interview details and offer terms are messages to the applicant.
- Listings are fixed after publication. Close intake to pause new applications, then reopen before the deadline. Close intake and cancel future bookings individually to cancel a session. The original campus and hackathon editors remain available for event registration forms, uploads, schedules, team entries, judging and certificates.

## Data and verification

New tables are created idempotently by `src/main/resources/schema.sql`. Career records are independent of the active judged event. Profiles are private by default. Making a profile private hides its shared projects and clears pending teammate requests. Established conversations remain available until closed. The profile print view includes the saved profile, badges and public work.

The current deployment model is a single Spring Boot process with a persistent H2 volume. Explore uses the same server sessions, CSRF token and access checks as the rest of the app. The catalogue loads into the browser for filtering. Plan server-side pagination and load testing before a large rollout. Alerts are in-app only. Hosts supply their own meeting links. The [hiring platform guide](platform.md) covers AI interviews, code execution, proctoring, payments, delivery retries and the recruiting event feed.

Run the Java suite with `./mvnw verify`. After packaging, run `npm --prefix frontend run test:ui` for Chromium. Set `UI_BROWSER=webkit` for WebKit. Both use temporary in-memory databases. The career regression tests are in [CareerPlatformTest](../src/test/java/college/invictus/CareerPlatformTest.java) and [explore.test.mjs](../frontend/tests/explore.test.mjs).
