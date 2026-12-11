package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.data.ProjectStore;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.*;
import college.invictus.service.CampusEventService;
import college.invictus.service.FileService;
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
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@org.springframework.context.annotation.Import(TestRoster.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "invictus.admin-email=" + TestRoster.EMAIL,
      "invictus.admin-password=" + TestRoster.PASSWORD,
      "spring.datasource.url=jdbc:h2:mem:advancedFormsTest"
    })
class AdvancedFormsAndUploadsTest {
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");
  private static final DateTimeFormatter IST =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

  @Autowired Directory directory;
  @Autowired EventStore events;
  @Autowired ProjectStore projects;
  @Autowired CampusEventService campusEvents;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;
  @Autowired JsonMapper json;
  @Value("${local.server.port}") int port;

  record MultipartFilePart(String field, String filename, String contentType, byte[] bytes) {}

  @Test
  void formSchemaValidatesConditionsCyclesAndSummarizesResponses() {
    var q1 = new Field("mode", FieldType.SINGLE_CHOICE, "Mode", "", "", true,
        List.of("Solo", "Team"), true, null, null, null, null, null, null, null);
    var q2 = new Field("hardware", FieldType.SHORT_TEXT, "Hardware list", "", "", true,
        List.of(), false, null, 200, null, null, null, null,
        new Condition("mode", ConditionOperator.EQUALS, "Team"));
    var q3 = new Field("scale", FieldType.LINEAR_SCALE, "Readiness", "", "", false,
        List.of(), false, null, null, null, null, null, new ScaleConfig(1, 5, "Low", "High"), null);

    var schema = FormSchema.validateSchema(List.of(q1, q2, q3));
    assertThat(FormSchema.isFieldVisible(q2, schema, Map.of("mode", Answer.text("Solo")))).isFalse();
    assertThat(FormSchema.isFieldVisible(q2, schema, Map.of("mode", Answer.text("Team")))).isTrue();

    // Cycle A -> B -> A must fail
    var cycA = new Field("a", FieldType.SHORT_TEXT, "A", "", "", false, List.of(), false,
        null, null, null, null, null, null, new Condition("b", ConditionOperator.NOT_EMPTY, ""));
    var cycB = new Field("b", FieldType.SHORT_TEXT, "B", "", "", false, List.of(), false,
        null, null, null, null, null, null, new Condition("a", ConditionOperator.NOT_EMPTY, ""));
    assertThatThrownBy(() -> FormSchema.validateSchema(List.of(cycA, cycB)))
        .isInstanceOf(EventRuleException.class)
        .hasMessageContaining("cycle");

    var summary = FormSchema.summarize(schema, List.of(
        Map.of("mode", Answer.choice("Team", ""), "scale", Answer.text("5")),
        Map.of("mode", Answer.choice("Solo", ""), "scale", Answer.text("3"))
    ));
    assertThat(summary).hasSize(3);
    assertThat(summary.get(0).responseCount()).isEqualTo(2);
    assertThat(summary.get(2).averageLabel()).contains("4.00 avg");
  }

  @Test
  void campusActivitySupportsTeamModeGoogleFormsPptPdfWaitlistApprovalAndExports() throws Exception {
    var organiser = browser();
    var leader1 = browser();
    var leader2 = browser();
    signInStaff(organiser, "organiser");

    long startMs = clock.millis() + Duration.ofDays(3).toMillis();
    String slug = seeOther(postForm(organiser, "/organiser/events", page(organiser, "/organiser/events/new"), Map.of(
        "title", "Case & Pitch Summit",
        "category", "Competition",
        "description", "Annual case study challenge",
        "venue", "Auditorium",
        "startsAt", IST.format(Instant.ofEpochMilli(startMs))))).substring("/organiser/events/".length());

    var formFields = List.of(
        new Field("track", FieldType.DROPDOWN, "Case Track", "", "", true,
            List.of("FinTech", "EdTech"), false, null, null, null, null, null, null, null),
        new Field("deck", FieldType.FILE_UPLOAD, "Case Deck (PPT/PDF)", "", "", true,
            List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "pptx"), 10), null, null),
        new Field("confidence", FieldType.LINEAR_SCALE, "Pitch confidence", "", "", false,
            List.of(), false, null, null, null, null, null, new ScaleConfig(1, 5, "Low", "High"), null)
    );

    String newActHtml = page(organiser, "/organiser/events/" + slug + "/activities/new");
    var actForm = new LinkedHashMap<String, String>();
    actForm.put("title", "Product Case Finals");
    actForm.put("description", "Submit your team deck");
    actForm.put("startsAt", IST.format(Instant.ofEpochMilli(startMs)));
    actForm.put("capacity", "1");
    actForm.put("participationMode", "TEAM");
    actForm.put("minTeamSize", "2");
    actForm.put("maxTeamSize", "4");
    actForm.put("allowWaitlist", "true");
    actForm.put("approvalMode", "ORGANISER_REVIEW");
    actForm.put("allowEdit", "true");
    actForm.put("allowEditPresent", "true");
    actForm.put("schemaJson", json.writeValueAsString(formFields));

    assertThat(seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities", newActHtml, actForm)))
        .isEqualTo("/organiser/events/" + slug);
    assertThat(seeOther(postForm(organiser, "/organiser/events/" + slug + "/publish",
        page(organiser, "/organiser/events/" + slug), Map.of())))
        .isEqualTo("/organiser/events/" + slug);

    long actId = campusEvents.publicPage(slug, null).activities().getFirst().id();
    String eventUrl = "/events/" + slug;

    // Leader 1 & Leader 2 create campus accounts
    assertThat(seeOther(postForm(leader1, "/register", page(leader1, "/register?next=" + eventUrl),
        Map.of("name", "Kiran Das", "email", "kiran@college.edu", "password", "campus-kiran-pass", "next", eventUrl))))
        .isEqualTo(eventUrl);
    assertThat(seeOther(postForm(leader2, "/register", page(leader2, "/register?next=" + eventUrl),
        Map.of("name", "Meera Nair", "email", "meera@college.edu", "password", "campus-meera-pass", "next", eventUrl))))
        .isEqualTo(eventUrl);

    byte[] pdfDeck = samplePdf("Team One Case Deck");
    byte[] pptxDeck = sampleZip("ppt/presentation.xml", "<p:presentation/>");

    // Team size < minTeamSize (no teammates) must fail (422)
    String eventHtml1 = page(leader1, eventUrl);
    assertThat(eventHtml1).contains("Team · 2–4", "Case Deck (PPT/PDF)");
    var tooSmall = postMultipart(leader1, eventUrl + "/activities/" + actId + "/join", eventHtml1, Map.of(
        "teamName", "Solo Team",
        "teamMembers", "",
        "cf_track", "FinTech",
        "cf_confidence", "4"
    ), List.of(new MultipartFilePart("cf_deck", "case1.pdf", "application/pdf", pdfDeck)));
    assertThat(tooSmall.statusCode()).isEqualTo(422);

    // Valid team join fills capacity=1 -> status PENDING_REVIEW
    var join1 = postMultipart(leader1, eventUrl + "/activities/" + actId + "/join", eventHtml1, Map.of(
        "teamName", "Alpha Strategists",
        "teamMembers", "Rohan Roy, Tara Bose",
        "cf_track", "FinTech",
        "cf_confidence", "4"
    ), List.of(new MultipartFilePart("cf_deck", "case1.pdf", "application/pdf", pdfDeck)));
    assertThat(seeOther(join1)).isEqualTo(eventUrl + "#activity-" + actId);

    // Leader 1 edits response & replaces deck with PPTX
    String afterJoinHtml = page(leader1, eventUrl);
    assertThat(afterJoinHtml).contains("Pending review", "Alpha Strategists", "case1.pdf", "Edit my registration");
    var edit1 = postMultipart(leader1, eventUrl + "/activities/" + actId + "/edit-response", afterJoinHtml, Map.of(
        "teamName", "Alpha Strategists",
        "teamMembers", "Rohan Roy, Tara Bose",
        "cf_track", "EdTech",
        "cf_confidence", "5"
    ), List.of(new MultipartFilePart("cf_deck", "case1-v2.pptx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation", pptxDeck)));
    assertThat(seeOther(edit1)).isEqualTo(eventUrl + "#activity-" + actId);
    assertThat(page(leader1, eventUrl)).contains("case1-v2.pptx", "EdTech");

    // Leader 2 joins when capacity=1 is occupied -> Waitlist open -> WAITLISTED
    String eventHtml2 = page(leader2, eventUrl);
    assertThat(eventHtml2).contains("Waitlist open", "Join waitlist");
    var join2 = postMultipart(leader2, eventUrl + "/activities/" + actId + "/join", eventHtml2, Map.of(
        "teamName", "Beta Planners",
        "teamMembers", "Sam Cole",
        "cf_track", "FinTech",
        "cf_confidence", "3"
    ), List.of(new MultipartFilePart("cf_deck", "case2.pdf", "application/pdf", pdfDeck)));
    assertThat(seeOther(join2)).isEqualTo(eventUrl + "#activity-" + actId);
    assertThat(page(leader2, eventUrl)).contains("Waitlisted");

    // Organiser views summary, roster, CSV, and ZIP
    String rosterPath = "/organiser/events/" + slug + "/activities/" + actId + "/roster";
    String rosterHtml = page(organiser, rosterPath);
    assertThat(rosterHtml).contains("Response Summary", "Alpha Strategists", "Beta Planners",
        "case1-v2.pptx", "case2.pdf", "Download all files (.zip)");

    assertThat(page(organiser, rosterPath + ".csv"))
        .contains("Alpha Strategists", "EdTech", "case1-v2.pptx", "WAITLISTED");

    var zipRes = getBytes(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/files.zip");
    assertThat(zipRes.statusCode()).isEqualTo(200);
    List<String> zipNames = new ArrayList<>();
    try (var zip = new ZipInputStream(new ByteArrayInputStream(zipRes.body()))) {
      ZipEntry e;
      while ((e = zip.getNextEntry()) != null) zipNames.add(e.getName());
    }
    assertThat(zipNames).anyMatch(n -> n.contains("case1-v2.pptx"))
        .anyMatch(n -> n.contains("case2.pdf"));

    // Extract Leader 1's file token and confirm Leader 2 gets 403 while Leader 1 & Organiser get 200
    var tok = Pattern.compile("/files/([a-f0-9]+)").matcher(page(leader1, eventUrl));
    assertThat(tok.find()).isTrue();
    String leader1Token = tok.group(1);
    assertThat(get(leader2, "/files/" + leader1Token).statusCode()).isEqualTo(403);
    assertThat(get(leader1, "/files/" + leader1Token).statusCode()).isEqualTo(200);
    assertThat(get(organiser, "/files/" + leader1Token).statusCode()).isEqualTo(200);

    // Organiser approves Leader 1
    long kiranId = db.queryForObject("select id from account where email='kiran@college.edu'", Long.class);
    assertThat(seeOther(postForm(organiser, "/organiser/events/" + slug + "/activities/" + actId + "/status",
        rosterHtml, Map.of("participant", String.valueOf(kiranId), "status", "APPROVED"))))
        .isEqualTo(rosterPath);
    assertThat(page(leader1, "/participant/events")).contains("Alpha Strategists", "Registered");
  }

  private static byte[] samplePdf(String text) {
    return ("%PDF-1.4\n% " + text + "\n1 0 obj <<>> endobj\ntrailer <<>>\n%%EOF\n")
        .getBytes(StandardCharsets.UTF_8);
  }

  private static byte[] sampleZip(String entryName, String content) throws Exception {
    var out = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry(entryName));
      zip.write(content.getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }
    return out.toByteArray();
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

  private HttpResponse<String> postMultipart(
      HttpClient client, String path, String html,
      Map<String, String> fields, List<MultipartFilePart> files) throws Exception {
    var token = CSRF.matcher(html);
    assertThat(token.find()).as("CSRF token for %s", path).isTrue();
    String boundary = "----InvictusBoundary" + UUID.randomUUID().toString().replace("-", "");
    var out = new ByteArrayOutputStream();

    writePart(out, boundary, "_csrf", token.group(1));
    for (var entry : fields.entrySet()) {
      writePart(out, boundary, entry.getKey(), entry.getValue());
    }
    for (var file : files) {
      out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
      out.write(("Content-Disposition: form-data; name=\"" + file.field()
          + "\"; filename=\"" + file.filename() + "\"\r\n").getBytes(StandardCharsets.UTF_8));
      out.write(("Content-Type: " + file.contentType() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
      out.write(file.bytes());
      out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }
    out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

    return client.send(
        request(path)
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static void writePart(ByteArrayOutputStream out, String boundary, String name, String value)
      throws Exception {
    out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
    out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    out.write(value.getBytes(StandardCharsets.UTF_8));
    out.write("\r\n".getBytes(StandardCharsets.UTF_8));
  }

  private static String enc(String raw) {
    return URLEncoder.encode(raw, StandardCharsets.UTF_8);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }
}
