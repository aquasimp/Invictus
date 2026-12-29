package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.CampusEventStore;
import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.data.FileStore.Scope;
import college.invictus.data.ProjectStore;
import college.invictus.data.StoredDataException;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema.FileConfig;
import college.invictus.domain.Participant;
import college.invictus.service.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Import(TestRoster.class)
@SpringBootTest(properties = {
    "invictus.admin-email=" + TestRoster.EMAIL,
    "invictus.admin-password=" + TestRoster.PASSWORD,
    "spring.datasource.url=jdbc:h2:mem:integrity"
})
@Transactional
class DataIntegrityTest {
  private static final String QUESTIONS = """
      [{"id":"proof","type":"FILE_UPLOAD","label":"Proof","required":true,"allowOther":false},
       {"id":"title","type":"SHORT_TEXT","label":"Title","required":true,"allowOther":false}]
      """;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;
  @Autowired Directory directory;
  @Autowired PeopleService people;
  @Autowired FormService forms;
  @Autowired FileService files;
  @Autowired CompetitionService competition;
  @Autowired CampusEventService campus;
  @Autowired CampusEventStore store;
  @Autowired EventStore events;
  @Autowired ProjectStore projects;

  Admin admin;
  Participant student;
  long start;

  @BeforeEach
  void actors() {
    admin = (Admin) directory.byEmail(TestRoster.EMAIL).orElseThrow();
    student = (Participant) directory.byEmail("builder13@invictus.test").orElseThrow();
    start = clock.instant().plus(Duration.ofDays(1)).toEpochMilli();
  }

  private MockMultipartFile pdf(String field, String data) {
    return new MockMultipartFile(field, "sample.pdf", "application/pdf",
        ("%PDF-1.7\n" + data).getBytes(StandardCharsets.UTF_8));
  }

  private MockMultipartHttpServletRequest response(String proof, String title) {
    var req = new MockMultipartHttpServletRequest();
    req.setParameter("cf_title", title);
    req.addFile(pdf("cf_proof", proof));
    return req;
  }

  private String activity(String title) {
    String slug = campus.create(admin, new Details(title, "Culture", "Open event", "Hall", start, null));
    campus.addActivity(admin, slug, new ActivityDetails("Event", "Solo", "", start, null, null, null, 1, "",
        ParticipationMode.INDIVIDUAL, 1, 1, true, ApprovalMode.ORGANISER_REVIEW, true,
        forms.parseSchema(QUESTIONS), ActivityRules.DEFAULT));
    campus.publish(admin, slug);
    return slug;
  }

  @Test
  void malformedDataCannotTurnIntoAnEmptyFormOrAnInstantApproval() {
    for (String raw : List.of("{", "null", "", "{\"a\":null}", "{\"a\":{}}", "{} {}",
        "{\"a\":{\"text\":\"first\"},\"a\":{\"text\":\"last\"}}")) {
      assertThatThrownBy(() -> forms.parseAnswers(raw)).isInstanceOf(StoredDataException.class);
    }
    for (String raw : List.of("", "null", "[] []", "[null]"))
      assertThatThrownBy(() -> forms.parseSchema(raw)).isInstanceOf(EventRuleException.class);
    db.update("update event_state set registration_form_json='[broken' where id=1");
    assertThatThrownBy(events::config).isInstanceOf(StoredDataException.class);
    db.update("update event_state set registration_form_json='[]', screening_mode='TYPO' where id=1");
    assertThatThrownBy(events::config).isInstanceOf(StoredDataException.class);
    db.update("update event_state set screening_mode='AUTO_ACCEPT', rubric_json='[{}]' where id=1");
    assertThatThrownBy(events::config).isInstanceOf(StoredDataException.class);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void registrationIsAtomicAndDuplicateRequestsCannotDiscardChanges() {
    String slug = activity("Resilient registration");
    long id = campus.publicPage(slug, student).activities().getFirst().id();
    assertThatThrownBy(() -> campus.join(student, slug, id, "", "")).isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> campus.join(student, slug, id, "", "", "", "", response("pdf", "")))
        .isInstanceOf(EventRuleException.class);
    assertThat(store.registration(id, student.id())).isEmpty();
    assertThat(countFiles(id)).isZero();

    for (int i = 0; i < 2; i++)
      assertThat(campus.join(student, slug, id, "", "", "", "", response("same", "Initial")))
          .isEqualTo("PENDING_REVIEW");
    var initial = store.registration(id, student.id()).orElseThrow();
    assertThatThrownBy(() -> campus.join(student, slug, id, "", "", "", "", response("changed", "Initial")))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("different");
    assertThat(countFiles(id)).isOne();
    assertThat(store.registration(id, student.id())).contains(initial);
    assertThatThrownBy(() -> campus.attendance(admin, slug, id, student.id(), true))
        .isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> campus.checkInByPassCode(admin, slug, id, initial.passCode()))
        .isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> campus.bulkUpdateStatus(admin, slug, id, List.of(student.id(), 999999L), "APPROVED", ""))
        .isInstanceOf(CampusEventService.NotFound.class);
    assertThat(store.registration(id, student.id())).contains(initial);
    assertThat(campus.bulkUpdateStatus(admin, slug, id, List.of(student.id(), student.id()), "APPROVED", "")).isOne();
    campus.attendance(admin, slug, id, student.id(), true);
    assertThat(campus.checkInByPassCode(admin, slug, id, initial.passCode())).isFalse();
    assertThatThrownBy(() -> campus.updateStatus(admin, slug, id, student.id(), "WAITLISTED", ""))
        .isInstanceOf(EventRuleException.class);
    campus.attendance(admin, slug, id, student.id(), false);
    String old = forms.parseAnswers(initial.answersJson()).get("proof").fileToken();
    campus.editResponse(student, slug, id, "", "", "", "", response("new", "Replacement"));
    assertThat(files.meta(old)).isEmpty();
    assertThat(countFiles(id)).isOne();
    campus.withdraw(student, slug, id);
    assertThat(countFiles(id)).isZero();
    campus.delete(admin, slug, null, "Resilient registration");
  }

  private int countFiles(long activity) {
    return db.queryForObject("select count(*) from uploaded_file where activity_id=?", Integer.class, activity);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void failedBulkSelectionRollsBackEveryRowAndDuplicatesCountOnce() {
    var prior = directory.participantIntake(student.id()).orElseThrow();
    assertThatThrownBy(() -> people.bulkScreenParticipants(admin,
        List.of(student.id(), admin.id()), "REJECTED", "Should roll back")).isInstanceOf(EventRuleException.class);
    assertThat(directory.participantIntake(student.id())).contains(prior);
    var team = directory.allTeamIntakes().getFirst();
    assertThatThrownBy(() -> people.bulkScreenTeams(admin, List.of(team.id(), 999999L), "REJECTED", "No"))
        .isInstanceOf(EventRuleException.class);
    assertThat(directory.teamIntake(team.id())).contains(team);
    assertThat(people.bulkScreenTeams(admin, List.of(team.id(), team.id()), team.status(), team.note())).isOne();
  }

  @Test
  void lastMemberLeavingKeepsPersonalFilesAndRemovesOnlyTheEmptyFolder() {
    competition.updateHackathonForm(admin, "team", QUESTIONS);
    competition.updateHackathonForm(admin, "registration", QUESTIONS);
    people.formTeam(student, "Attachment test", "Coding", "", 1, response("team", "Team answers"));
    long teamId = directory.member(student.id()).teamId();
    people.updateHackathonRegistration(student, response("personal", "Personal answers"));
    String personal = forms.parseAnswers(directory.participantIntake(student.id()).orElseThrow().answersJson())
        .get("proof").fileToken();
    String team = forms.parseAnswers(directory.teamIntake(teamId).orElseThrow().answersJson()).get("proof").fileToken();
    assertThat(files.meta(personal).orElseThrow().teamId()).isNull();
    db.update("update uploaded_file set team_id=? where token=?", teamId, personal);
    people.leave(student);
    assertThat(directory.teamIntake(teamId)).isEmpty();
    assertThat(files.meta(team)).isEmpty();
    assertThat(files.verified(personal).meta().teamId()).isNull();
  }

  @Test
  void retriesMatchProjectContentsIncludingTheDeckAndCustomUploads() {
    competition.updateHackathonForm(admin, "submission", QUESTIONS);
    people.formTeam(student, "Retry team", "Coding", "", 1);
    long team = directory.member(student.id()).teamId();
    var first = submit("deck", "extra");
    assertThat(submit("deck", "extra")).isEqualTo(first);
    assertThat(projects.history(team)).containsExactly(first);
    assertThat(db.queryForObject("select count(*) from uploaded_file where team_id=?", Integer.class, team)).isEqualTo(2);
    assertThatThrownBy(() -> submit("different", "extra")).isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> submit("deck", "different")).isInstanceOf(EventRuleException.class);
    assertThat(projects.history(team)).containsExactly(first);
  }

  private ProjectStore.Project submit(String deck, String proof) {
    return competition.submit(student, 0, "Title", "Pitch", "https://example.org", "", "", "",
        pdf("deckFile", deck), "", response(proof, "Sample"));
  }

  @Test
  void editsCannotHideAnsweredQuestionsOrOverwriteAConcurrentChange() {
    String slug = activity("Form versions");
    var activity = campus.publicPage(slug, student).activities().getFirst();
    long id = activity.id();
    var join = response("proof", "Original");
    join.setParameter("_version", forms.version(id, activity.details()));
    campus.join(student, slug, id, "", "", "", "", join);
    var initial = store.registration(id, student.id()).orElseThrow();
    var edit = response("new", "Updated");
    edit.setParameter("_version", forms.version(id, activity.details(), initial));
    campus.editResponse(student, slug, id, "", "", "", "", edit);
    assertThatThrownBy(() -> campus.editResponse(student, slug, id, "", "", "", "", edit))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("changed");
    assertThatThrownBy(() -> forms.protectAnswers(activity.details().formFields(), List.of(),
        List.of(initial.answersJson()))).isInstanceOf(EventRuleException.class);
    assertThat(store.registration(id, student.id()).orElseThrow().answersJson()).contains("Updated");
  }

  @Test
  void fileReadsDetectWrongDestinationsAndBitChanges() throws Exception {
    String token = files.saveUpload(pdf("file", "first"), "Proof", FileConfig.DEFAULT_DECK,
        Scope.HACKATHON_PARTICIPANT, student.id(), null, null).fileToken();
    assertThatThrownBy(() -> files.requireMeta(token, Scope.HACKATHON_PARTICIPANT, admin.id(), null, null))
        .isInstanceOf(StoredDataException.class);
    assertThatThrownBy(() -> files.requireMeta(token, Scope.CAMPUS_REGISTRATION, student.id(), null, 1L))
        .isInstanceOf(StoredDataException.class);
    db.update("update uploaded_file set data=? where token=?", pdf("file", "other").getBytes(), token);
    assertThatThrownBy(() -> files.verified(token)).isInstanceOf(StoredDataException.class);
  }
}
