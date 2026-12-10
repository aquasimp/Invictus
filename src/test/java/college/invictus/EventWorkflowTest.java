package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.export.*;
import college.invictus.service.*;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.ByteArrayInputStream;
import java.time.*;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.transaction.annotation.Transactional;

@org.springframework.context.annotation.Import(TestRoster.class)
@SpringBootTest(
    properties = {"invictus.admin-email=" + TestRoster.EMAIL,
      "invictus.admin-password=" + TestRoster.PASSWORD,"spring.datasource.url=jdbc:h2:mem:invictusWorkflow"})
@Transactional
class EventWorkflowTest {
  private static final Instant NOW = Instant.parse("2030-04-19T10:15:30Z");
  private static final String LINK = "https://example.org/project";
  private static final String PASSWORD = "campus-event-password";
  private static final Scorecard REVIEW = new Scorecard(9, 8, 7, "Working prototype demonstrated.");

  @TestConfiguration
  static class TimeConfiguration {
    @Bean
    @Primary
    Clock testClock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }

  @Autowired PeopleService people;
  @Autowired CompetitionService competition;
  @Autowired PublicationService publication;
  @Autowired Directory directory;
  @Autowired ProjectStore projects;
  @Autowired EventStore events;
  @Autowired CertificateStore certificates;
  @Autowired CertificatePdf pdf;
  @Autowired CertificateEmail mail;
  @Autowired RosterCsv csv;

  private <T extends Account> T demo(String alias, Class<T> role) {
    return role.cast(directory.byEmail(alias + "@invictus.test").orElseThrow());
  }

  private Participant register(String name) {
    return people.register(name, name + "@invictus.test", PASSWORD, "Java");
  }

  @Test
  void registersAuthenticatesAndProtectsTheLastTeamPlace() {
    var participant = register("River");
    assertThat(people.signIn(" RIVER@INVICTUS.TEST ", PASSWORD).account().id()).isEqualTo(participant.id());
    assertThatThrownBy(() -> register("river")).isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> people.signIn("river@invictus.test", "wrong"))
        .isInstanceOf(EventRuleException.class);
    people.formTeam(participant, "Orbit", "Climate", "Hardware");
    long team = directory.member(participant.id()).teamId();
    for (String name : new String[] {"Ash", "Ivy", "Bo"}) people.join(register(name), team);
    assertThat(directory.team(team).places()).isZero();
    var extra = register("Jo");
    assertThatThrownBy(() -> people.join(extra, team)).isInstanceOf(EventRuleException.class);
    people.leave(participant);
    people.join(extra, team);
    assertThat(directory.team(team).members()).isEqualTo(4);
  }

  @Test
  void scannerAndManualCheckInUseTheSameReferenceOnce() throws Exception {
    var person = register("Devon");
    var organiser = demo("organiser", Organiser.class);
    var pass = directory.member(person.id()).pass();
    var image = ImageIO.read(new ByteArrayInputStream(PassQr.png(pass)));
    var bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
    assertThat(new QRCodeReader().decode(bitmap).getText()).isEqualTo(pass);
    assertThat(people.checkIn(organiser, pass.toLowerCase(java.util.Locale.ROOT))).isTrue();
    assertThat(people.checkIn(organiser, pass)).isFalse();
    assertThat(directory.member(person.id()).checked()).isEqualTo(NOW.toEpochMilli());
    assertThat(csv.export()).contains("Devon", "Checked in", "devon@invictus.test");
  }

  @Test
  void revisionsKeepReceiptsAndRequireFreshReviews() {
    var participant = demo("participant", Participant.class);
    long team = directory.member(participant.id()).teamId();
    var original = projects.history(team).getFirst();
    var replacement = competition.submit(participant, 1, "Revised routes", "New evidence.", LINK);
    assertThat(replacement.revision()).isEqualTo(2);
    assertThat(replacement.received()).isEqualTo(NOW);
    assertThat(competition.submit(participant, 1, "Revised routes", "New evidence.", LINK))
        .isEqualTo(replacement);
    assertThatThrownBy(() -> competition.submit(participant, 1, "Conflicting edit", "Draft", LINK))
        .isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> people.leave(participant)).isInstanceOf(EventRuleException.class);
    assertThat(projects.history(team)).hasSize(2);
    assertThat(projects.reviews(original.id())).hasSize(2);
    assertThat(projects.reviews(replacement.id())).isEmpty();
    var judge = demo("judge", Judge.class);
    assertThatThrownBy(() -> competition.review(judge, original.id(), REVIEW))
        .isInstanceOf(EventRuleException.class);
    competition.review(judge, replacement.id(), REVIEW);
    var edited = new Scorecard(8, 7, 8, "Rechecked demonstration.");
    competition.review(judge, replacement.id(), edited);
    assertThat(projects.reviews(replacement.id()))
        .containsExactly(new ProjectStore.Review(judge.id(), edited));
  }

  @Test
  void projectLinksRespectTheStoredLengthAfterEncoding() {
    String prefix = "https://example.org/";
    String fits = prefix + "é".repeat(96) + "abcd";
    assertThat(Rules.projectLink(fits)).hasSize(600).endsWith("%C3%A9abcd");
    assertThatThrownBy(() -> Rules.projectLink(fits + "x"))
        .isInstanceOf(EventRuleException.class).hasMessageContaining("600");
  }

  @Test
  void cutoffIsExclusiveAuditedAndCannotBeBackdated() {
    var organiser = demo("organiser", Organiser.class);
    var participant = demo("participant", Participant.class);
    long expected = events.event().deadline().toEpochMilli();
    assertThatThrownBy(
            () -> competition.deadline(organiser, expected, NOW.minusSeconds(20), "Change"))
        .isInstanceOf(EventRuleException.class);
    competition.closeSubmissions(organiser, expected, "Panel is ready");
    assertThat(events.event().deadline()).isEqualTo(NOW);
    assertThat(events.bulletins().getFirst().body())
        .contains("IST", "Panel is ready", organiser.name());
    assertThatThrownBy(() -> competition.submit(participant, 1, "Late", "Draft", LINK))
        .isInstanceOf(EventRuleException.class);
    assertThatThrownBy(
            () -> competition.deadline(organiser, expected, NOW.plusSeconds(1), "Power restored"))
        .isInstanceOf(EventRuleException.class);
    competition.deadline(organiser, NOW.toEpochMilli(), NOW.plusMillis(1), "Network restored");
    assertThat(competition.submit(participant, 1, "In time", "Draft", LINK).received())
        .isEqualTo(NOW);
  }

  @Test
  void publicationRequiresCoverageIssuesOnlyEligibleCertificatesAndFreezesResults()
      throws Exception {
    var organiser = demo("organiser", Organiser.class);
    String eventTitle = "College Innovation Challenge";
    competition.eventDetails(organiser, eventTitle, "Main Hall");
    assertThat(publication.readiness().blockers()).anyMatch(s -> s.contains("open"));
    competition.closeSubmissions(
        organiser, events.event().deadline().toEpochMilli(), "Judging starts");
    assertThatThrownBy(() -> publication.publish(organiser)).isInstanceOf(EventRuleException.class);
    assertThat(certificates.all()).isEmpty();
    var secondJudge = demo("judge2", Judge.class);
    for (var p : projects.current()) competition.review(secondJudge, p.id(), REVIEW);
    assertThat(publication.readiness().ready()).isTrue();
    assertThat(publication.publish(organiser)).isEqualTo(7);
    var issued = certificates.all();
    assertThat(publication.publish(organiser)).isEqualTo(7);
    assertThat(certificates.all()).isEqualTo(issued);
    assertThat(certificates.forPerson(demo("builder11", Participant.class).id())).isEmpty();
    var c = certificates.forPerson(demo("participant", Participant.class).id()).orElseThrow();
    assertThat(certificates.byCode(c.code())).contains(c);
    try (var reader = new PdfReader(pdf.render(c))) {
      assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(eventTitle, c.holder());
    }
    var message =
        new MimeMessage(
            Session.getInstance(new Properties()), new ByteArrayInputStream(mail.draft(c)));
    assertThat(message.getAllRecipients()[0].toString()).isEqualTo(c.recipient());
    var parts = (MimeMultipart) message.getContent();
    assertThat(parts.getBodyPart(0).getContent().toString()).contains(eventTitle, c.code(), c.project());
    assertThat(parts.getBodyPart(1).getInputStream().readAllBytes()).startsWith("%PDF-".getBytes());
    assertThatThrownBy(
            () -> competition.review(secondJudge, projects.current().getFirst().id(), REVIEW))
        .isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> competition.announce(organiser, "Late edit", "Body"))
        .isInstanceOf(EventRuleException.class);
  }
}
