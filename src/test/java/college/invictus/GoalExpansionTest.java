package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.CertificateStore;
import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.data.ProjectStore;
import college.invictus.domain.CampusEvent.CampusBulletin;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.*;
import college.invictus.service.CampusEventService;
import college.invictus.service.FormService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

@org.springframework.context.annotation.Import(TestRoster.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "invictus.admin-email=" + TestRoster.EMAIL,
      "invictus.admin-password=" + TestRoster.PASSWORD,
      "spring.datasource.url=jdbc:h2:mem:goalExpansionTest"
    })
class GoalExpansionTest {
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");
  private static final DateTimeFormatter IST =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

  @Autowired Directory directory;
  @Autowired EventStore events;
  @Autowired ProjectStore projects;
  @Autowired CertificateStore certs;
  @Autowired CampusEventService campusEvents;
  @Autowired FormService forms;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;
  @Autowired JsonMapper json;
  @Value("${local.server.port}") int port;

  @Test
  void newFormFieldTypesTimeAgreementAndRegexValidation() {
    var timeField = new Field(
        "slot_time", FieldType.TIME, "Preferred demo time", "", "",
        true, List.of(), false, null, null, null, null, null, null, null);
    var agreeField = new Field(
        "code_of_conduct", FieldType.AGREEMENT, "Accept event code of conduct", "Required for participation", "",
        true, List.of(), false, null, null, null, null, null, null, null);
    var codeField = new Field(
        "repo_tag", FieldType.SHORT_TEXT, "Release Tag", "", "TEAM-001",
        true, List.of(), false, 4, 20, null, null, null, null, null,
        "^TEAM-[0-9]{3}$", "Must match TEAM-123");

    var schema = FormSchema.validateSchema(List.of(timeField, agreeField, codeField));
    assertThat(schema.get(2).pattern()).isEqualTo("^TEAM-[0-9]{3}$");
    assertThat(schema.get(2).patternHint()).isEqualTo("Must match TEAM-123");

    assertThatThrownBy(() -> new Field(
        "bad", FieldType.SHORT_TEXT, "Broken", "", "",
        false, List.of(), false, null, null, null, null, null, null, null,
        "[unclosed", ""))
        .isInstanceOf(EventRuleException.class)
        .hasMessageContaining("Invalid regex pattern");

    var missingAgree = new MockHttpServletRequest();
    missingAgree.setParameter("cf_slot_time", "14:30");
    missingAgree.setParameter("cf_repo_tag", "TEAM-042");
    assertThatThrownBy(() -> forms.collectFromRequest(
        schema, missingAgree, Map.of(), null, 1L, null, null))
        .isInstanceOf(EventRuleException.class)
        .hasMessageContaining("Accept event code of conduct");

    var badCodeReq = new MockHttpServletRequest();
    badCodeReq.setParameter("cf_slot_time", "14:30");
    badCodeReq.setParameter("cf_code_of_conduct", "yes");
    badCodeReq.setParameter("cf_repo_tag", "invalid-tag");
    assertThatThrownBy(() -> forms.collectFromRequest(
        schema, badCodeReq, Map.of(), null, 1L, null, null))
        .isInstanceOf(EventRuleException.class)
        .hasMessageContaining("Must match TEAM-123");

    var badTimeReq = new MockHttpServletRequest();
    badTimeReq.setParameter("cf_slot_time", "25:99");
    badTimeReq.setParameter("cf_code_of_conduct", "yes");
    badTimeReq.setParameter("cf_repo_tag", "TEAM-042");
    assertThatThrownBy(() -> forms.collectFromRequest(
        schema, badTimeReq, Map.of(), null, 1L, null, null))
        .isInstanceOf(EventRuleException.class)
        .hasMessageContaining("Preferred demo time");

    var validReq = new MockHttpServletRequest();
    validReq.setParameter("cf_slot_time", "14:30");
    validReq.setParameter("cf_code_of_conduct", "yes");
    validReq.setParameter("cf_repo_tag", "TEAM-042");
    var answers = forms.collectFromRequest(schema, validReq, Map.of(), null, 1L, null, null);
    assertThat(answers.get("slot_time").text()).isEqualTo("14:30");
    assertThat(answers.get("code_of_conduct").text()).isEqualTo("Agreed");
    assertThat(answers.get("repo_tag").text()).isEqualTo("TEAM-042");

    var summaries = FormSchema.summarize(schema, List.of(answers));
    assertThat(summaries).hasSize(3);
    assertThat(summaries.get(1).breakdown()).anySatisfy(b -> {
      assertThat(b.label()).isEqualTo("Agreed");
      assertThat(b.count()).isEqualTo(1);
    });
  }

  @Test
  void hackathonScheduleInviteTeamsLogisticsBulkScreeningAndAwardsFlow() throws Exception {
    var organiser = browser();
    signInStaff(organiser, "organiser");

    // 1. Custom rubric weights (50/30/20) + Schedule CRUD + Starter Agenda
    var eventHtml = page(organiser, "/organiser/event");
    var cfgResp = postForm(organiser, "/organiser/event/config", eventHtml, Map.ofEntries(
        Map.entry("title", "Invictus Sprint"),
        Map.entry("venue", "Innovation Hall"),
        Map.entry("description", "Campus hackathon portal"),
        Map.entry("tracksText", "Civic tech, AI Systems, Open innovation"),
        Map.entry("minTeamSize", "1"),
        Map.entry("maxTeamSize", "4"),
        Map.entry("screeningMode", "AUTO_ACCEPT"),
        Map.entry("deckPolicy", "OPTIONAL"),
        Map.entry("maxDeckMb", "15"),
        Map.entry("impactLabel", "Impact"),
        Map.entry("impactWeight", "50"),
        Map.entry("executionLabel", "Engineering"),
        Map.entry("executionWeight", "30"),
        Map.entry("originalityLabel", "Creativity"),
        Map.entry("originalityWeight", "20")
    ));
    seeOther(cfgResp);

    seeOther(postForm(organiser, "/organiser/schedule/starter", page(organiser, "/organiser/event"), Map.of()));
    var addSession = postForm(organiser, "/organiser/schedule", page(organiser, "/organiser/event"), Map.of(
        "startsAt", IST.format(clock.instant().plus(Duration.ofHours(3))),
        "endsAt", IST.format(clock.instant().plus(Duration.ofHours(4))),
        "title", "Architecture Mentor Clinic",
        "kind", "Mentoring",
        "location", "Lab 204",
        "description", "One-on-one architecture feedback"
    ));
    seeOther(addSession);

    String schedulePage = page(organiser, "/schedule");
    assertThat(schedulePage)
        .contains("Architecture Mentor Clinic")
        .contains("Lab 204")
        .contains("Impact (50%)")
        .contains("Engineering (30%)")
        .contains("Creativity (20%)");

    long extraSessionId = events.schedule().stream()
        .filter(s -> s.title().equals("Architecture Mentor Clinic"))
        .findFirst().orElseThrow().id();
    seeOther(postForm(organiser, "/organiser/schedule/" + extraSessionId + "/delete",
        page(organiser, "/organiser/event"), Map.of()));
    assertThat(page(organiser, "/schedule")).doesNotContain("Architecture Mentor Clinic");

    // 2. Invite-only Hackathon team creation + invite code enforcement
    var alice = browser();
    seeOther(postForm(alice, "/register", page(alice, "/register"), Map.of(
        "name", "Alice Mercer",
        "email", "alice@college.test",
        "password", "AliceStrongPass1",
        "college", "Northbridge College",
        "skills", "Backend, LLM",
        "team", "",
        "teammates", "3",
        "teamName", "Cipher Guild",
        "track", "AI Systems",
        "inviteOnly", "true"
    )));

    long cipherId = directory.allTeamIntakes().stream()
        .filter(t -> t.name().equals("Cipher Guild"))
        .findFirst().orElseThrow().id();
    String inviteCode = directory.teamIntake(cipherId).orElseThrow().inviteCode();
    assertThat(inviteCode).hasSize(6);

    assertThat(page(alice, "/teams?openOnly=true")).doesNotContain("Cipher Guild");
    assertThat(page(alice, "/teams?q=Cipher&track=AI+Systems")).contains("Cipher Guild").contains("Invite only");

    var bob = browser();
    seeOther(postForm(bob, "/register", page(bob, "/register"), Map.of(
        "name", "Bob Carter",
        "email", "bob@college.test",
        "password", "BobStrongPass1",
        "college", "Northbridge College",
        "skills", "Frontend",
        "team", ""
    )));

    var wrongJoin = postForm(bob, "/teams/join", page(bob, "/teams/" + cipherId), Map.of(
        "team", String.valueOf(cipherId),
        "inviteCode", "WRONG1"
    ));
    assertThat(wrongJoin.statusCode()).isEqualTo(422);

    seeOther(postForm(bob, "/teams/join", page(bob, "/teams/" + cipherId), Map.of(
        "team", String.valueOf(cipherId),
        "inviteCode", inviteCode
    )));

    assertThat(directory.member(
        db.queryForObject("select id from account where email='bob@college.test'", Long.class)).teamId())
        .isEqualTo(cipherId);

    // Alice toggles invite mode off then back on
    seeOther(postForm(alice, "/teams/" + cipherId + "/invite", page(alice, "/teams/" + cipherId + "/intake"), Map.of(
        "enable", "false"
    )));
    assertThat(directory.teamIntake(cipherId).orElseThrow().inviteCode()).isEmpty();

    // 3. Organiser bulk screening + search/filter + logistics & award
    long aliceId = db.queryForObject("select id from account where email='alice@college.test'", Long.class);
    long bobId = db.queryForObject("select id from account where email='bob@college.test'", Long.class);

    seeOther(postFormMultiValues(organiser, "/organiser/responses/participants/bulk-screen",
        page(organiser, "/organiser/responses?tab=participants"),
        Map.of("status", "APPROVED", "note", "Verified college IDs"),
        Map.of("ids", List.of(String.valueOf(aliceId), String.valueOf(bobId)))));

    seeOther(postFormMultiValues(organiser, "/organiser/responses/teams/bulk-screen",
        page(organiser, "/organiser/responses?tab=teams"),
        Map.of("status", "APPROVED", "note", "Strong proposal"),
        Map.of("ids", List.of(String.valueOf(cipherId)))));

    assertThat(page(organiser, "/organiser/responses?tab=teams&q=Cipher&status=APPROVED&track=AI+Systems"))
        .contains("Cipher Guild");

    seeOther(postForm(organiser, "/teams/" + cipherId + "/logistics",
        page(organiser, "/teams/" + cipherId + "/intake"),
        Map.of(
            "booth", "Table A-4",
            "demoSlot", "15:30 IST",
            "mentorNotes", "Highlight agent verification metrics",
            "awardTitle", "Best AI Architecture"
        )));

    String demoCsv = page(organiser, "/organiser/responses/demo-schedule.csv");
    assertThat(demoCsv)
        .contains("Cipher Guild")
        .contains("Table A-4")
        .contains("15:30 IST")
        .contains("Best AI Architecture");

    // 4. Submit project, check filtered gallery, judge all projects, publish & verify awards/cert PDF
    seeOther(postForm(alice, "/submission", page(alice, "/submission"), Map.of(
        "expected", "0",
        "title", "Agent Audit Trail",
        "pitch", "Deterministic verification ledger for student AI agents.",
        "link", "https://example.org/agent-audit",
        "techStack", "Java, Spring Boot"
    )));

    assertThat(page(alice, "/projects?q=Audit&track=AI+Systems"))
        .contains("Agent Audit Trail")
        .contains("Best AI Architecture");

    // Mark Alice & Bob checked in and score all projects so publication gate passes cleanly
    long now = clock.millis();
    db.update("update account set checked_at=? where id in (?,?)", now - 10_000, aliceId, bobId);

    var judge1 = browser();
    signInStaff(judge1, "judge");
    var judge2 = browser();
    signInStaff(judge2, "judge2");

    for (var proj : projects.current()) {
      int s = proj.teamId() == cipherId ? 10 : 8;
      if (projects.reviews(proj.id()).stream().noneMatch(r -> r.judgeId() == 3L)) {
        seeOther(postForm(judge1, "/judge/project/" + proj.id(),
            page(judge1, "/judge/project/" + proj.id()),
            Map.of("impact", String.valueOf(s), "execution", String.valueOf(s),
                "originality", String.valueOf(s), "feedback", "Solid engineering")));
      }
      if (projects.reviews(proj.id()).stream().noneMatch(r -> r.judgeId() == 4L)) {
        seeOther(postForm(judge2, "/judge/project/" + proj.id(),
            page(judge2, "/judge/project/" + proj.id()),
            Map.of("impact", String.valueOf(s), "execution", String.valueOf(s),
                "originality", String.valueOf(s), "feedback", "Well tested prototype")));
      }
    }

    db.update("update event_state set deadline=? where id=1", now - 60_000L);
    seeOther(postForm(organiser, "/organiser/publish", page(organiser, "/organiser/results"),
        Map.of("confirm", "yes")));

    assertThat(page(organiser, "/leaderboard"))
        .contains("Best AI Architecture")
        .contains("impact (50%)");

    var aliceCert = certs.forPerson(aliceId).orElseThrow();
    assertThat(aliceCert.awardTitle()).isEqualTo("Best AI Architecture");
    assertThat(page(alice, "/verify?code=" + aliceCert.code()))
        .contains("Verified")
        .contains("Best AI Architecture")
        .contains("Alice Mercer");

    var pdfResp = getBytes(alice, "/certificates/" + aliceCert.code() + ".pdf");
    assertThat(pdfResp.statusCode()).isEqualTo(200);
    assertThat(new String(pdfResp.body(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
  }

  @Test
  void campusAnnouncementsQrPassStandaloneBulkAwardCertificatesAndDuplication() throws Exception {
    var organiser = browser();
    signInStaff(organiser, "organiser");

    // 1. Create & publish campus event + dynamic form activity + bulletin
    String eventStart = IST.format(clock.instant().plus(Duration.ofDays(2)));
    String eventEnd = IST.format(clock.instant().plus(Duration.ofDays(3)));
    String manageLoc = seeOther(postForm(organiser, "/organiser/events",
        page(organiser, "/organiser/events/new"), Map.of(
            "title", "TechFest Colloquium",
            "category", "Symposium",
            "description", "Annual technical fest & workshop week",
            "venue", "Auditorium Block",
            "startsAt", eventStart,
            "endsAt", eventEnd
        )));
    String slug = manageLoc.substring("/organiser/events/".length());

    var actSchema = List.of(
        new Field("slot", FieldType.TIME, "Arrival slot", "", "", true,
            List.of(), false, null, null, null, null, null, null, null),
        new Field("terms", FieldType.AGREEMENT, "Confirm lab safety rules", "", "", true,
            List.of(), false, null, null, null, null, null, null, null),
        new Field("badge_id", FieldType.SHORT_TEXT, "Lab Code", "", "CODE-01", true,
            List.of(), false, 4, 20, null, null, null, null, null,
            "^CODE-[0-9]{2}$", "Must match CODE-01")
    );
    seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities",
        page(organiser, "/organiser/events/" + slug + "/activities/new"), Map.of(
            "title", "Robotics Workshop",
            "description", "Hands-on microcontroller control lab",
            "venue", "Robotics Lab",
            "startsAt", eventStart,
            "endsAt", eventEnd,
            "participationMode", "INDIVIDUAL",
            "approvalMode", "INSTANT",
            "allowEditPresent", "true",
            "allowEdit", "true",
            "schemaJson", json.writeValueAsString(actSchema)
        )));

    seeOther(postForm(organiser, "/organiser/events/" + slug + "/publish",
        page(organiser, "/organiser/events/" + slug), Map.of()));

    seeOther(postForm(organiser, "/organiser/events/" + slug + "/announce",
        page(organiser, "/organiser/events/" + slug), Map.of(
            "title", "Bring laptop chargers",
            "body", "Extension boards will be at Lab Bench A through F."
        )));

    assertThat(page(organiser, "/")).contains("TechFest Colloquium");
    assertThat(page(organiser, "/events/" + slug))
        .contains("Bring laptop chargers")
        .contains("Extension boards will be at Lab Bench A through F.")
        .contains("Shareable form");

    long actId = campusEvents.publicPage(slug, null).activities().getFirst().id();

    // 2. Standalone shareable registration page, regex rejection, QR pass PNG & pass-code check-in
    var s1 = browser();
    seeOther(postForm(s1, "/register", page(s1, "/register?next=/events/" + slug), Map.of(
        "name", "Neha Kulkarni",
        "email", "neha@college.test",
        "password", "NehaStrongPass1",
        "next", "/events/" + slug
    )));
    var s2 = browser();
    seeOther(postForm(s2, "/register", page(s2, "/register?next=/events/" + slug), Map.of(
        "name", "Rohan Verma",
        "email", "rohan@college.test",
        "password", "RohanStrongPass1",
        "next", "/events/" + slug
    )));

    // Before registering, s2 must be blocked from pass.png
    assertThat(get(s2, "/events/" + slug + "/activities/" + actId + "/pass.png").statusCode())
        .isEqualTo(403);

    String standaloneHtml = page(s1, "/events/" + slug + "/activities/" + actId);
    assertThat(standaloneHtml).contains("Robotics Workshop").contains("Arrival slot");

    var badJoin = postForm(s1, "/events/" + slug + "/activities/" + actId + "/join", standaloneHtml, Map.of(
        "returnTo", "standalone",
        "cf_slot", "10:15",
        "cf_terms", "yes",
        "cf_badge_id", "WRONG"
    ));
    assertThat(badJoin.statusCode()).isEqualTo(422);

    String joinedLoc = seeOther(postForm(s1, "/events/" + slug + "/activities/" + actId + "/join",
        standaloneHtml, Map.of(
            "returnTo", "standalone",
            "cf_slot", "10:15",
            "cf_terms", "yes",
            "cf_badge_id", "CODE-07"
        )));
    assertThat(joinedLoc).endsWith("/events/" + slug + "/activities/" + actId);

    seeOther(postForm(s2, "/events/" + slug + "/activities/" + actId + "/join",
        page(s2, "/events/" + slug + "/activities/" + actId), Map.of(
            "returnTo", "standalone",
            "cf_slot", "11:00",
            "cf_terms", "yes",
            "cf_badge_id", "CODE-12"
        )));

    var qrResp = getBytes(s1, "/events/" + slug + "/activities/" + actId + "/pass.png");
    assertThat(qrResp.statusCode()).isEqualTo(200);
    assertThat(qrResp.headers().firstValue("Content-Type").orElse("")).contains("image/png");
    assertThat(qrResp.body()).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');

    assertThat(page(s1, "/participant/events"))
        .contains("Robotics Workshop")
        .contains("/pass.png");

    // 3. Organiser quick pass-code check-in, search filter, bulk status, award & certificates
    long nehaId = db.queryForObject("select id from account where email='neha@college.test'", Long.class);
    long rohanId = db.queryForObject("select id from account where email='rohan@college.test'", Long.class);
    String nehaPass = campusEvents.signups(
        new college.invictus.domain.Participant(nehaId, "Neha Kulkarni", "neha@college.test"))
        .getFirst().passCode();

    String rosterHtml = page(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/roster?q=Neha");
    assertThat(rosterHtml).contains("Neha Kulkarni").doesNotContain("Rohan Verma");

    seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/checkin-code",
        rosterHtml, Map.of("passCode", nehaPass)));

    seeOther(postFormMultiValues(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/bulk-status",
        rosterHtml, Map.of("status", "APPROVED", "note", "Checked lab safety"),
        Map.of("participants", List.of(String.valueOf(nehaId), String.valueOf(rohanId)))));

    seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/award",
        rosterHtml, Map.of("participant", String.valueOf(nehaId), "awardLabel", "Best Bot Design")));

    seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/certificates/issue",
        rosterHtml, Map.of()));

    var nehaCert = certs.campusForPerson(nehaId).getFirst();
    assertThat(nehaCert.code()).startsWith("CAM-");
    assertThat(nehaCert.awardTitle()).isEqualTo("Best Bot Design");

    assertThat(page(s1, "/verify?code=" + nehaCert.code()))
        .contains("Verified")
        .contains("Neha Kulkarni")
        .contains("Best Bot Design")
        .contains("TechFest Colloquium");

    assertThat(page(s1, "/certificates")).contains(nehaCert.code()).contains("Best Bot Design");

    var certPdf = getBytes(s1, "/certificates/" + nehaCert.code() + ".pdf");
    assertThat(certPdf.statusCode()).isEqualTo(200);
    assertThat(new String(certPdf.body(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

    // Other student cannot download Neha's campus certificate PDF
    assertThat(get(s2, "/certificates/" + nehaCert.code() + ".pdf").statusCode()).isEqualTo(403);

    // Certificates ZIP contains Invictus-CAM-...pdf
    var zipResp = getBytes(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/certificates.zip");
    assertThat(zipResp.statusCode()).isEqualTo(200);
    List<String> zipNames = new ArrayList<>();
    try (var zis = new ZipInputStream(new ByteArrayInputStream(zipResp.body()))) {
      ZipEntry entry;
      while ((entry = zis.getNextEntry()) != null) {
        zipNames.add(entry.getName());
      }
    }
    assertThat(zipNames).containsExactly("Invictus-" + nehaCert.code() + ".pdf");

    // 4. Duplicate activity & duplicate event
    seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/duplicate",
        page(organiser, "/organiser/events/" + slug), Map.of()));
    assertThat(page(organiser, "/organiser/events/" + slug)).contains("Robotics Workshop (Copy)");

    String dupEventLoc = seeOther(postForm(organiser, "/organiser/events/" + slug + "/duplicate",
        page(organiser, "/organiser/events/" + slug), Map.of()));
    String dupSlug = dupEventLoc.substring("/organiser/events/".length());
    assertThat(dupSlug).isNotEqualTo(slug);
    assertThat(page(organiser, "/organiser/events/" + dupSlug))
        .contains("TechFest Colloquium (Copy)")
        .contains("Robotics Workshop");
  }

  private HttpClient browser() {
    return HttpClient.newBuilder()
        .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  private void signInStaff(HttpClient client, String role) throws Exception {
    seeOther(postForm(client, "/login", page(client, "/login"),
        Map.of("email", role + "@invictus.test", "password", TestRoster.PASSWORD)));
  }

  private String page(HttpClient client, String path) throws Exception {
    var response = get(client, path);
    assertThat(response.statusCode()).as(path).isEqualTo(200);
    return response.body();
  }

  private String seeOther(HttpResponse<?> response) {
    assertThat(response.statusCode()).as(response.uri().getPath()).isEqualTo(303);
    return response.headers().firstValue("Location").orElseThrow();
  }

  private HttpResponse<String> get(HttpClient client, String path) throws Exception {
    return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<byte[]> getBytes(HttpClient client, String path) throws Exception {
    return client.send(request(path).build(), HttpResponse.BodyHandlers.ofByteArray());
  }

  private HttpResponse<String> postForm(
      HttpClient client, String path, String html, Map<String, String> fields) throws Exception {
    var multi = new LinkedHashMap<String, List<String>>();
    fields.forEach((k, v) -> multi.put(k, List.of(v)));
    return postFormMultiValues(client, path, html, Map.of(), multi);
  }

  private HttpResponse<String> postFormMultiValues(
      HttpClient client, String path, String html,
      Map<String, String> singleFields, Map<String, List<String>> multiFields) throws Exception {
    var token = CSRF.matcher(html);
    assertThat(token.find()).as("CSRF token for %s", path).isTrue();
    var body = new StringJoiner("&").add("_csrf=" + token.group(1));
    singleFields.forEach((k, v) -> body.add(enc(k) + "=" + enc(v)));
    multiFields.forEach((k, vals) -> vals.forEach(v -> body.add(enc(k) + "=" + enc(v))));
    return client.send(
        request(path)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static String enc(String raw) {
    return URLEncoder.encode(raw, StandardCharsets.UTF_8);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }
}
