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
