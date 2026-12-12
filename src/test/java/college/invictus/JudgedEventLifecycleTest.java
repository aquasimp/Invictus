package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Participant;
import college.invictus.service.CampusEventService;
import college.invictus.service.JudgedEventService;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestRoster.class)
@SpringBootTest(properties = {
    "invictus.admin-email=" + TestRoster.EMAIL,
    "invictus.admin-password=" + TestRoster.PASSWORD,
    "spring.datasource.url=jdbc:h2:mem:judgedLifecycle"
})
class JudgedEventLifecycleTest {
  @Autowired Directory directory;
  @Autowired EventStore events;
  @Autowired JudgedEventService judged;
  @Autowired CampusEventService campus;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;

  @Test
  void replacementRetiresLinksAndPreservesUnrelatedSignupsAndAccounts() {
    var admin = (Admin) directory.byEmail(TestRoster.EMAIL).orElseThrow();
    var user = (Participant) directory.byEmail("participant@invictus.test").orElseThrow();
    var original = events.event();
    long start = clock.instant().plus(Duration.ofDays(2)).toEpochMilli();
    String slug = campus.create(admin, new Details("Spring fest", "Cultural", "Arts", "Hall", start, null));
    campus.addActivity(admin, slug, new ActivityDetails("Singing", "Solo", "", start, null, null, null, 3, ""));
    campus.publish(admin, slug);
    long id = campus.publicPage(slug, user).activities().getFirst().id();
    campus.join(user, slug, id, "", "");
    int accounts = db.queryForObject("select count(*) from account", Integer.class);
    assertThatThrownBy(() -> judged.delete(admin, original.slug(), "wrong name")).isInstanceOf(EventRuleException.class);
    assertThat(events.counts().projects()).isPositive();
    judged.delete(admin, original.slug(), original.title());
    assertThat(events.event().active()).isFalse();
    assertThat(events.counts().projects()).isZero();
    assertThat(events.counts().teams()).isZero();
    assertThat(db.queryForObject("select count(*) from account", Integer.class)).isEqualTo(accounts);
    assertThat(campus.roster(admin, slug, id).entries()).hasSize(1);
    judged.create(admin, original.title(), clock.instant().plus(Duration.ofDays(1)));
    assertThat(events.event().slug()).isEqualTo(original.slug() + "-2");
    assertThat(events.event().acceptingAt(clock.instant())).isTrue();
    assertThat(events.config().maxTeamSize()).isEqualTo(6);
    assertThatThrownBy(() -> judged.delete(admin, original.slug(), original.title())).isInstanceOf(EventRuleException.class);
    campus.delete(admin, slug, id, "Singing");
    assertThat(campus.manage(admin, slug).event().published()).isFalse();
    assertThat(campus.signups(user)).isEmpty();
  }
}
