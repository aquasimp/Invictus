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
  void rejectsUnanswerableQuestionsAndConflictingFieldNames() {
    assertThatThrownBy(() -> new Field("pick", FieldType.CHECKBOXES, "Choose", "", "", true,
        List.of("A", "B"), false, 3, null, null, null, null, null, null))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("minimum");
    assertThatThrownBy(() -> new Field("text", FieldType.SHORT_TEXT, "Title", "", "", true,
        List.of(), false, 241, null, null, null, null, null, null))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("minimum");
    var pick = new Field("pick", FieldType.SINGLE_CHOICE, "Choice", "", "", false,
        List.of("A"), true, null, null, null, null, null, null, null);
    var conflicting = new Field("other_pick", FieldType.SHORT_TEXT, "Details", "", "", false,
        List.of(), false, null, null, null, null, null, null, null);
    assertThatThrownBy(() -> FormSchema.validateSchema(List.of(pick, conflicting)))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("Conflicting");
    assertThatThrownBy(() -> FormSchema.validateSchema(Arrays.asList(pick, null)))
        .isInstanceOf(EventRuleException.class);
  }

  @Test
  void hackathonSupportsOrganiserFormBuilderPptPdfUploadsScreeningAndCustomRubric() throws Exception {
    var organiser = browser();
    var student = browser();
    var outsider = browser();
    var judge = browser();

    signInStaff(organiser, "organiser");
    signInStaff(judge, "judge");

    // 1. Organiser visits & updates expanded Hackathon settings (/organiser/event)
    String eventHtml = page(organiser, "/organiser/event");
    assertThat(eventHtml).contains("Hackathon settings &amp; rules", "Open Form Studio");

    // Rubric weights not summing to 100 must fail (422)
    var badConfig = new LinkedHashMap<String, String>();
    badConfig.put("title", "Invictus Pro");
    badConfig.put("venue", "Innovation Arena");
    badConfig.put("tracksText", "AI & Agents, FinTech");
    badConfig.put("minTeamSize", "1");
    badConfig.put("maxTeamSize", "5");
    badConfig.put("screeningMode", "ORGANISER_REVIEW");
    badConfig.put("deckPolicy", "REQUIRED");
    badConfig.put("allowedDeckTypes", "pdf");
    badConfig.put("maxDeckMb", "10");
    badConfig.put("impactLabel", "Impact");
    badConfig.put("impactWeight", "50");
    badConfig.put("executionLabel", "Execution");
    badConfig.put("executionWeight", "50");
    badConfig.put("originalityLabel", "Originality");
    badConfig.put("originalityWeight", "50");
    assertThat(postForm(organiser, "/organiser/event/config", eventHtml, badConfig).statusCode()).isEqualTo(422);

    // Valid config: 5-member teams, strict tracks, screening enabled, required PPTX/PDF deck, repo & video required, 50/30/20 rubric
    var goodConfig = new LinkedHashMap<String, String>(badConfig);
    goodConfig.put("description", "Build real campus solutions with a required pitch deck.");
    goodConfig.put("requireRepoLink", "true");
    goodConfig.put("requireVideoLink", "true");
    goodConfig.put("allowResponseEdits", "true");
    goodConfig.put("originalityWeight", "20");
    goodConfig.put("executionWeight", "30");
    var configRes = postFormMultiValues(organiser, "/organiser/event/config", eventHtml,
        goodConfig, Map.of("allowedDeckTypes", List.of("pdf", "pptx")));
    assertThat(seeOther(configRes)).isEqualTo("/organiser/event");

    // 2. Organiser configures Form Studio (/organiser/forms): Registration, Team (Round 1 PPT/PDF), Submission
    assertThat(page(organiser, "/organiser/forms?tab=registration")).contains("Participant Registration Form");
    assertThat(page(organiser, "/organiser/forms?tab=team")).contains("Team &amp; Round 1 Intake Form");
    assertThat(page(organiser, "/organiser/forms?tab=submission")).contains("Project Submission Form");

    var regFields = List.of(
        new Field("contact", FieldType.AGREEMENT, "Contact me", "", "", false,
            List.of(), false, null, null, null, null, null, null, null),
        new Field("contact_time", FieldType.SHORT_TEXT, "Preferred contact time", "", "", true,
            List.of(), false, null, null, null, null, null, null,
            new Condition("contact", ConditionOperator.EQUALS, "Agreed")),
        new Field("year", FieldType.DROPDOWN, "Academic Year", "", "", true,
            List.of("1st Year", "2nd Year", "3rd Year", "Final Year"), false, null, null, null, null, null, null, null),
        new Field("diet", FieldType.SINGLE_CHOICE, "Food preference", "", "", true,
            List.of("Veg", "Non-Veg"), true, null, null, null, null, null, null, null),
        new Field("allergy", FieldType.SHORT_TEXT, "Specify dietary note", "", "", true,
            List.of(), false, null, 120, null, null, null, null,
            new Condition("diet", ConditionOperator.EQUALS, "Veg")),
        new Field("resume", FieldType.FILE_UPLOAD, "Resume (PDF)", "", "", false,
            List.of(), false, null, null, null, null, new FileConfig(List.of("pdf"), 5), null, null)
    );
    assertThat(seeOther(postForm(organiser, "/organiser/forms/registration",
        page(organiser, "/organiser/forms?tab=registration"),
        Map.of("schemaJson", json.writeValueAsString(regFields))))).isEqualTo("/organiser/forms?tab=registration");

    var teamFields = List.of(
        new Field("abstract", FieldType.PARAGRAPH, "Idea Abstract", "", "", true,
            List.of(), false, 10, 1000, null, null, null, null, null),
        new Field("r1_deck", FieldType.FILE_UPLOAD, "Round 1 Pitch Deck", "", "", true,
            List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "pptx"), 15), null, null),
        new Field("need_hw", FieldType.SINGLE_CHOICE, "Need hardware kit?", "", "", true,
            List.of("No", "Yes"), false, null, null, null, null, null, null, null),
        new Field("hw_detail", FieldType.SHORT_TEXT, "Hardware items", "", "", true,
            List.of(), false, null, 150, null, null, null, null,
            new Condition("need_hw", ConditionOperator.EQUALS, "Yes"))
    );
    assertThat(seeOther(postForm(organiser, "/organiser/forms/team",
        page(organiser, "/organiser/forms?tab=team"),
        Map.of("schemaJson", json.writeValueAsString(teamFields))))).isEqualTo("/organiser/forms?tab=team");

    var subFields = List.of(
        new Field("deliverables", FieldType.CHECKBOXES, "Deliverables", "", "", true,
            List.of("Prototype", "Pitch Deck", "Video"), false, null, null, null, null, null, null, null),
        new Field("readiness", FieldType.LINEAR_SCALE, "Readiness", "", "", true,
            List.of(), false, null, null, null, null, null, new ScaleConfig(1, 5, "Idea", "Ready"), null)
    );
    assertThat(seeOther(postForm(organiser, "/organiser/forms/submission",
        page(organiser, "/organiser/forms?tab=submission"),
        Map.of("schemaJson", json.writeValueAsString(subFields))))).isEqualTo("/organiser/forms?tab=submission");

    // 3. Student registers with custom fields + 5-member team + PPTX Round 1 deck (and fake PDF is rejected!)
    String regPage = page(student, "/register");
    assertThat(regPage).contains("Academic Year", "Round 1 Pitch Deck", "4 teammates", "AI &amp; Agents");

    byte[] validPdf = samplePdf("Invictus Pitch Deck");
    byte[] validPptx = sampleZip("ppt/presentation.xml", "<p:presentation/>");
    byte[] fakeHtmlAsPdf = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);

    Map<String, String> regParams = new LinkedHashMap<>();
    regParams.put("name", "Maya Verma");
    regParams.put("email", "maya@invictus.test");
    regParams.put("password", "strong-student-pass");
    regParams.put("college", "Invictus Tech");
    regParams.put("skills", "Spring Boot, React");
    regParams.put("cf_contact", "yes");
    regParams.put("cf_contact_time", "Weekday afternoons");
    regParams.put("cf_year", "3rd Year");
    regParams.put("cf_diet", "Non-Veg"); // Notice: cf_allergy is NOT sent because diet != Veg!
    regParams.put("teammates", "4"); // 5 members total -> allowed because maxTeamSize=5!
    regParams.put("teamName", "Apex Builders");
    regParams.put("track", "AI & Agents");
    regParams.put("cf_abstract", "Automated campus lab assistant with RAG and scheduling.");
    regParams.put("cf_need_hw", "No"); // cf_hw_detail hidden & omitted!

    // Fake HTML disguised as PDF must be rejected (422)
    var badUpload = postMultipart(student, "/register", regPage, regParams,
        List.of(
            new MultipartFilePart("cf_resume", "evil.pdf", "application/pdf", fakeHtmlAsPdf),
            new MultipartFilePart("cf_r1_deck", "pitch.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", validPptx)
        ));
    assertThat(badUpload.statusCode()).isEqualTo(422);

    // Disallowed track must be rejected (422) because allowCustomTrack=false
    var badTrackParams = new LinkedHashMap<>(regParams);
    badTrackParams.put("track", "Random Unconfigured Track");
    var badTrack = postMultipart(student, "/register", regPage, badTrackParams,
        List.of(
            new MultipartFilePart("cf_resume", "resume.pdf", "application/pdf", validPdf),
            new MultipartFilePart("cf_r1_deck", "pitch.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", validPptx)
        ));
    assertThat(badTrack.statusCode()).isEqualTo(422);

    // Valid multipart registration succeeds -> /participant
    var okReg = postMultipart(student, "/register", regPage, regParams,
        List.of(
            new MultipartFilePart("cf_resume", "resume.pdf", "application/pdf", validPdf),
            new MultipartFilePart("cf_r1_deck", "round1-deck.pptx",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation", validPptx)
        ));
    assertThat(seeOther(okReg)).isEqualTo("/participant");

    // 4. Participant workspace shows PENDING_REVIEW status, registration answers, and Team Intake link
    String participantHome = page(student, "/participant");
    assertThat(participantHome).contains("Pending review", "My registration answers", "3rd Year", "resume.pdf", "Team intake &amp; deck");
    assertThat(participantHome).contains("Weekday afternoons");

    long mayaId = directory.byEmail("maya@invictus.test").orElseThrow().id();
    long apexTeamId = directory.member(mayaId).teamId();
    assertThat(directory.team(apexTeamId).capacity()).isEqualTo(5);

    String teamIntakePage = page(student, "/teams/" + apexTeamId + "/intake");
    assertThat(teamIntakePage).contains("Apex Builders", "round1-deck.pptx", "Pending review");

    // Extract Round 1 PPTX file token and check access boundaries
    var tokenMatcher = Pattern.compile("/files/([a-f0-9]+)").matcher(teamIntakePage);
    assertThat(tokenMatcher.find()).isTrue();
    String r1DeckToken = tokenMatcher.group(1);

    // Outsider / guest cannot download team's Round 1 PPTX -> 403
    assertThat(get(outsider, "/files/" + r1DeckToken).statusCode()).isEqualTo(403);
    // Organiser and Judge CAN download it and receive exact bytes
    var orgDeckRes = getBytes(organiser, "/files/" + r1DeckToken);
    assertThat(orgDeckRes.statusCode()).isEqualTo(200);
    assertThat(orgDeckRes.body()).isEqualTo(validPptx);
    assertThat(get(judge, "/files/" + r1DeckToken).statusCode()).isEqualTo(200);

    // 5. Organiser screens participant & team; check-in blocked until APPROVED
    String mayaPass = directory.member(mayaId).pass();
    assertThat(postForm(organiser, "/organiser/check-in", page(organiser, "/organiser"),
        Map.of("code", mayaPass)).statusCode()).isEqualTo(422);

    String responsesParticipants = page(organiser, "/organiser/responses?tab=participants");
    assertThat(responsesParticipants).contains("Maya Verma", "3rd Year", "resume.pdf", "Registration Summary");
    assertThat(seeOther(postForm(organiser, "/organiser/responses/participants/" + mayaId + "/screen",
        responsesParticipants, Map.of("status", "APPROVED", "note", "Strong profile"))))
        .isEqualTo("/organiser/responses?tab=participants");

    String responsesTeams = page(organiser, "/organiser/responses?tab=teams");
    assertThat(responsesTeams).contains("Apex Builders", "round1-deck.pptx");
    assertThat(seeOther(postForm(organiser, "/organiser/responses/teams/" + apexTeamId + "/screen",
        responsesTeams, Map.of("status", "APPROVED", "note", "Shortlisted for finals"))))
        .isEqualTo("/organiser/responses?tab=teams");

    // Now check-in succeeds
    assertThat(seeOther(postForm(organiser, "/organiser/check-in", page(organiser, "/organiser"),
        Map.of("code", mayaPass)))).isEqualTo("/organiser");

    // 6. Project submission with required PDF deck, repo link, video link, tech stack, and custom fields
    String subPage = page(student, "/submission");
    assertThat(subPage).contains("Presentation deck / report", "Repository URL", "Demo Video URL", "Deliverables");

    // Missing required deck -> 422
    var missingDeck = postMultipart(student, "/submission", subPage, Map.of(
        "expected", "0",
        "title", "Lab Copilot",
        "pitch", "AI campus assistant",
        "link", "https://example.org/lab-copilot",
        "repoLink", "https://github.com/apex/lab-copilot",
        "videoLink", "https://youtu.be/demo123",
        "techStack", "Java, Spring Boot, React",
        "cf_deliverables", "Prototype",
        "cf_readiness", "4"
    ), List.of());
    assertThat(missingDeck.statusCode()).isEqualTo(422);

    // Valid submission with PDF deck -> 303
    var subRes1 = postMultipart(student, "/submission", subPage, Map.of(
        "expected", "0",
        "title", "Lab Copilot",
        "pitch", "AI campus assistant",
        "link", "https://example.org/lab-copilot",
        "repoLink", "https://github.com/apex/lab-copilot",
        "videoLink", "https://youtu.be/demo123",
        "techStack", "Java, Spring Boot, React",
        "cf_deliverables", "Prototype",
        "cf_readiness", "4"
    ), List.of(new MultipartFilePart("deckFile", "final-deck.pdf", "application/pdf", validPdf)));
    assertThat(seeOther(subRes1)).isEqualTo("/submission");

    subPage = page(student, "/submission");
    assertThat(subPage).contains("final-deck.pdf", "Preview PDF", "Spring Boot");
    var latestProject = projects.history(apexTeamId).getFirst();
    assertThat(latestProject.hasDeck()).isTrue();
    String subDeckToken = latestProject.deckFileToken();

    // Revision 2 preserving keepDeckToken keeps the same PDF deck
    var subRes2 = postMultipart(student, "/submission", subPage, Map.of(
        "expected", "1",
        "title", "Lab Copilot v2",
        "pitch", "Updated pitch with benchmark metrics",
        "link", "https://example.org/lab-copilot-v2",
        "repoLink", "https://github.com/apex/lab-copilot",
        "videoLink", "https://youtu.be/demo123",
        "techStack", "Java 21, React",
        "keepDeckToken", subDeckToken,
        "cf_deliverables", "Pitch Deck",
        "cf_readiness", "5"
    ), List.of());
    assertThat(seeOther(subRes2)).isEqualTo("/submission");
    var rev2 = projects.history(apexTeamId).getFirst();
    assertThat(rev2.revision()).isEqualTo(2);
    assertThat(rev2.deckFileToken()).isEqualTo(subDeckToken);

    // Judge sees deck, repo, video, Round 1 intake, custom submission answers, and custom 50/30/20 weights
    String reviewHtml = page(judge, "/judge/project/" + rev2.id());
    assertThat(reviewHtml).contains("final-deck.pdf", "round1-deck.pptx", "50%", "30%", "20%", "https://github.com/apex/lab-copilot");
    assertThat(seeOther(postForm(judge, "/judge/project/" + rev2.id(), reviewHtml,
        Map.of("impact", "10", "execution", "8", "originality", "5", "feedback", "Excellent deck and prototype."))))
        .isEqualTo("/judge");
    // 10*0.5*10 + 8*0.3*10 + 5*0.2*10 = 50 + 24 + 10 = 84.00
    assertThat(page(judge, "/leaderboard")).contains("84.00");

    // 7. Organiser CSV & ZIP exports contain custom answers and PPTX/PDF binaries
    assertThat(page(organiser, "/organiser/responses/participants.csv"))
        .contains("Academic Year", "3rd Year", "resume.pdf");
    assertThat(page(organiser, "/organiser/responses/teams.csv"))
        .contains("Round 1 Pitch Deck", "round1-deck.pptx", "Shortlisted for finals");

    var zipRes = getBytes(organiser, "/organiser/responses/files.zip");
    assertThat(zipRes.statusCode()).isEqualTo(200);
    List<String> zipNames = new ArrayList<>();
    try (var zip = new ZipInputStream(new ByteArrayInputStream(zipRes.body()))) {
      ZipEntry e;
      while ((e = zip.getNextEntry()) != null) zipNames.add(e.getName());
    }
    assertThat(zipNames).anyMatch(n -> n.contains("resume.pdf"))
        .anyMatch(n -> n.contains("round1-deck.pptx"))
        .anyMatch(n -> n.contains("final-deck.pdf"));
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

  @Test
  void adminPublishesAndDeletesIndependentHackathonWithSixMembersAndPrivateSubmission() throws Exception {
    var admin = browser();
    var student = browser();
    var staff = browser();
    signInStaff(staff, "organiser");
    seeOther(postForm(admin, "/login", page(admin, "/login"),
        Map.of("email", TestRoster.EMAIL, "password", TestRoster.PASSWORD)));
    String dashboard = page(admin, "/admin");
    String start = IST.format(clock.instant().plus(Duration.ofDays(3)));
    var details = Map.of("title", "Build India!", "category", "Hackathon", "venue", "Studio",
        "description", "Open innovation", "startsAt", start);
    String manage = seeOther(postForm(admin, "/organiser/events", dashboard, details));
    assertThat(manage).isEqualTo("/organiser/events/build-india");
    assertThat(seeOther(postForm(admin, "/organiser/events", dashboard, details))).isEqualTo(manage + "-2");
    assertThat(get(student, "/build-india").statusCode()).isEqualTo(404);
    assertThat(page(admin, manage + "/activities/new?prefill=true")).contains("Build India!");
    var rules = new HashMap<>(Map.of("title", "Final", "description", "Design", "startsAt", start,
        "participationMode", "TEAM", "minTeamSize", "2", "maxTeamSize", "7", "requireWoman", "true",
        "capacity", "1", "submissions", "true", "submitBy", start));
    var formats = Map.of("formats", List.of("pdf", "pptx"));
    assertThat(postFormMultiValues(admin, manage + "/activities", dashboard, rules, formats)
        .statusCode()).isEqualTo(422);
    rules.put("maxTeamSize", "6");
    seeOther(postFormMultiValues(admin, manage + "/activities", dashboard, rules, formats));
    var brochure = new MultipartFilePart("brochure", "guide.pdf", "application/pdf", samplePdf("Guide"));
    seeOther(postMultipart(admin, manage + "/media", dashboard, Map.of(), List.of(brochure)));
    seeOther(postForm(admin, manage + "/publish", dashboard, Map.of()));
    var event = campusEvents.publicPage("build-india", null);
    long id = event.activities().getFirst().id();
    String activity = "/events/build-india/activities/" + id;
    String editor = manage + "/activities/" + id;
    String guide = "/files/" + event.event().brochure();
    assertThat(getBytes(student, guide).body()).isEqualTo(brochure.bytes());
    assertThat(page(student, "/build-india")).contains("female member", "Download brochure", "PDF, PPTX");
    assertThat(page(admin, editor + "/edit")).contains("submitBy", "requireWoman");
    seeOther(postForm(admin, "/admin/homepage", dashboard, Map.of("banner", "build-india", "allowOrganisers", "true")));
    assertThat(page(student, "/")).contains("spotlight", "/build-india").doesNotContain("panel featured-event");
    seeOther(postForm(student, "/register", page(student, "/register?next=" + activity),
        Map.of("name", "Team Leader", "email", "leader@six.example", "password", "registration-password", "next", activity)));
    var form = page(student, activity);
    assertThat(form).contains("memberEmail", "memberGender");
    var profile = new HashMap<>(Map.of("teamName", "Nova", "leaderGender", "Man"));
    var group = Map.of(
        "memberName", List.of("One", "Two", "Three", "Four", "Five"),
        "memberEmail", List.of("a@uni.edu", "b@uni.edu", "c@uni.edu", "d@uni.edu", "e@uni.edu"),
        "memberCollege", Collections.nCopies(5, "College"),
        "memberGender", Collections.nCopies(5, "Man"));
    assertThat(postFormMultiValues(student, activity + "/join", form, profile, group).statusCode()).isEqualTo(422);
    profile.put("leaderGender", "Woman");
    seeOther(postFormMultiValues(student, activity + "/join", form, profile, group));
    assertThat(page(student, "/build-india")).contains("e@uni.edu", "Submit file");
    profile.put("leaderGender", "Man");
    assertThat(postFormMultiValues(student, activity + "/edit-response", form, profile, group).statusCode()).isEqualTo(422);
    var wrong = new MultipartFilePart("submission", "demo.txt", "text/plain", "no".getBytes(StandardCharsets.UTF_8));
    assertThat(postMultipart(student, activity + "/submit", form, Map.of(), List.of(wrong)).statusCode()).isEqualTo(422);
    var file = new MultipartFilePart("submission", "demo.pdf", "application/pdf", samplePdf("Deck"));
    seeOther(postMultipart(student, activity + "/submit", form, Map.of(), List.of(file)));
    assertThat(postMultipart(student, activity + "/submit", form, Map.of(), List.of(file)).statusCode()).isEqualTo(422);
    assertThat(page(student, activity)).contains("demo.pdf");
    assertThat(page(admin, editor + "/roster")).contains("e@uni.edu", "demo.pdf");
    assertThat(page(admin, editor + "/roster.csv")).contains("e@uni.edu", "demo.pdf");
    String token = db.queryForObject("select submission_token from campus_registration where activity_id=?", String.class, id);
    assertThat(get(staff, "/files/" + token).statusCode()).isEqualTo(403);
    assertThat(get(browser(), "/files/" + token).statusCode()).isEqualTo(403);
    assertThat(getBytes(admin, "/files/" + token).body()).isEqualTo(file.bytes());
    assertThat(postForm(staff, manage + "/delete", page(staff, "/organiser/events"),
        Map.of("confirmation", "Build India!")).statusCode()).isEqualTo(403);
    assertThat(postForm(admin, manage + "/delete", dashboard, Map.of("confirmation", "typo")).statusCode()).isEqualTo(422);
    seeOther(postForm(admin, manage + "/unpublish", dashboard, Map.of()));
    assertThat(get(student, guide).statusCode()).isEqualTo(403);
    assertThat(get(student, "/build-india").statusCode()).isEqualTo(404);
    seeOther(postForm(admin, manage + "/delete", dashboard, Map.of("confirmation", "Build India!")));
    assertThat(get(admin, "/files/" + token).statusCode()).isEqualTo(404);
    assertThat(get(admin, manage).statusCode()).isEqualTo(404);
    assertThat(page(admin, manage + "-2")).contains("Build India!");
    seeOther(postForm(admin, "/admin/homepage", dashboard, Map.of("banner", "DEFAULT",
        "allowOrganisers", "true", "showCounts", "true", "showFeature", "true")));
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
