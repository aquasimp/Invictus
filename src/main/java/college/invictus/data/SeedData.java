package college.invictus.data;

import college.invictus.domain.Rules;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(0)
public class SeedData implements CommandLineRunner {
  private final JdbcTemplate db;
  private final CampusEventStore campus;
  private final Clock clock;
  private final BCryptPasswordEncoder encoder;
  private final String email;
  private final String password;

  public SeedData(JdbcTemplate db, CampusEventStore campus, Clock clock, BCryptPasswordEncoder encoder,
      @Value("${invictus.admin-email}") String email,
      @Value("${invictus.admin-password}") String password) {
    this.db = db;
    this.campus = campus;
    this.clock = clock;
    this.encoder = encoder;
    this.email = email;
    this.password = password;
  }

  @Override
  @Transactional
  public void run(String... args) {
    if (!Boolean.TRUE.equals(db.queryForObject(
        "select exists(select 1 from account where role='ADMIN')", Boolean.class))) {
      if (email.isBlank() || password.isBlank()) {
        throw new IllegalStateException("Set INVICTUS_ADMIN_EMAIL and INVICTUS_ADMIN_PASSWORD to create the first admin.");
      }
      Rules.password(password, 12);
      String userId = Rules.email(email);
      if (Boolean.TRUE.equals(db.queryForObject(
          "select exists(select 1 from account where email=?)", Boolean.class, userId))) {
        throw new IllegalStateException("Choose an admin user ID that is not already registered.");
      }
      db.update("""
          insert into account(display_name,email,pass_hash,role,skills,pass_code,hackathon_member)
          values('Administrator',?,?,'ADMIN','',?,false)
          """, userId, encoder.encode(password), UUID.randomUUID().toString().substring(0, 20));
    }
    if (!Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from event_state where id=1)", Boolean.class))) {
      long now = clock.millis();
      db.update("insert into event_state(id,opens_at,deadline) values(1,?,?)",
          now, now + Duration.ofDays(7).toMillis());
    }
    var unnamed = db.queryForList("select title from event_state where id=1 and judged_slug='' for update", String.class);
    if (!unnamed.isEmpty())
      db.update("update event_state set judged_slug=? where id=1", campus.availableSlug(unnamed.getFirst()));
    migrateLegacyTeamCapacityConstraint();
    if (Boolean.TRUE.equals(db.queryForObject("""
        select exists(select 1 from information_schema.columns
        where table_schema=current_schema and upper(table_name)='ACCOUNT' and upper(column_name)='GOOGLE_SUBJECT')
        """, Boolean.class))) {
      db.update("""
          insert into social_identity(provider, subject, account_id)
          select 'google', a.google_subject, a.id from account a
          where a.google_subject is not null and a.role='PARTICIPANT'
          and not exists (select 1 from social_identity s where s.provider='google' and s.account_id=a.id)
          """);
    }
  }

  private void migrateLegacyTeamCapacityConstraint() {
    try {
      var legacy = db.queryForList("""
          select tc.constraint_name
          from information_schema.table_constraints tc
          join information_schema.check_constraints cc
            on tc.constraint_name = cc.constraint_name
           and tc.constraint_schema = cc.constraint_schema
          where upper(tc.table_name) = 'TEAM'
            and tc.constraint_type = 'CHECK'
            and lower(cc.check_clause) like '%capacity%'
            and lower(cc.check_clause) like '%between 2 and 4%'
          """, String.class);
      for (String name : legacy) {
        if (name.matches("[A-Za-z0-9_]+")) {
          db.execute("alter table team drop constraint if exists " + name);
        }
      }
      if (!legacy.isEmpty()) {
        db.execute("alter table team add constraint team_capacity_range check (capacity between 1 and 10)");
      }
    } catch (RuntimeException ignored) {
      // Non-H2 or already migrated databases are left untouched.
    }
  }
}
