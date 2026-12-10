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
  private final Clock clock;
  private final BCryptPasswordEncoder encoder;
  private final String email;
  private final String password;

  public SeedData(JdbcTemplate db, Clock clock, BCryptPasswordEncoder encoder,
      @Value("${invictus.admin-email}") String email,
      @Value("${invictus.admin-password}") String password) {
    this.db = db;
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
  }
}
