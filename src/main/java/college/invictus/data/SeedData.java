package college.invictus.data;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SeedData implements CommandLineRunner {
  private final JdbcTemplate db;
  private final Clock clock;
  private final BCryptPasswordEncoder encoder;
  private final boolean demo;
  private final String organiserPassword;

  public SeedData(
      JdbcTemplate db,
      Clock clock,
      BCryptPasswordEncoder encoder,
      @Value("${invictus.demo}") boolean demo,
      @Value("${invictus.organiser-password}") String organiserPassword) {
    this.db = db;
    this.clock = clock;
    this.encoder = encoder;
    this.demo = demo;
    this.organiserPassword = organiserPassword;
  }

  @Override
  @Transactional
  public void run(String... args) {
    if (db.queryForObject("select count(*) from event_state", Integer.class) > 0) return;
    if (!demo && organiserPassword.length() < 12)
      throw new IllegalStateException(
          "Set INVICTUS_ORGANISER_PASSWORD to at least 12 characters for a new private event.");
    long now = clock.millis();
    db.update(
        "insert into event_state values(1,?,?,null)",
        now - Duration.ofHours(2).toMillis(),
        now + Duration.ofHours(22).toMillis());
    String locked = encoder.encode(UUID.randomUUID().toString());
    addAccount(
        "Alex Morgan",
        "organiser",
        "ORGANISER",
        organiserPassword.isBlank() ? locked : encoder.encode(organiserPassword),
        "",
        null,
        null,
        false);
    if (!demo) return;
    addAccount("Dev Shah", "judge", "JUDGE", locked, "", null, null, false);
    addAccount("Nila Rao", "judge2", "JUDGE", locked, "", null, null, false);
    String[][] teams = {
      {"Signal House", "Civic tech", "UX research, maps"},
      {"Byte Club", "Open innovation", "Java, data visualisation"},
      {"Green Circuit", "Sustainability", "Embedded systems"},
      {"Patchwork", "Health & access", "Accessible design"},
      {"Night Shift", "Open innovation", "Product design"}
    };
    for (String[] t : teams)
      db.update("insert into team(name,track,looking_for) values(?,?,?)", (Object[]) t);
    List<String> names =
        List.of(
            "Mira Patel",
            "Arjun Das",
            "Isha Sen",
            "Theo Park",
            "Anya Roy",
            "Kabir Jain",
            "Riya Nair",
            "Sam Cole",
            "Zara Ali",
            "Leo Kim",
            "Noor Khan",
            "Kai Lin",
            "Tara Shah",
            "Ari West",
            "Uma Bose",
            "Jay Rao");
    List<String> skills =
        List.of("Java, backend", "UX, prototyping", "Data analysis", "Web development");
    for (int i = 0; i < names.size(); i++) {
      Long team = i < 13 ? Long.valueOf(1 + i % 5) : null;
      addAccount(
          names.get(i),
          i == 0 ? "participant" : "builder" + i,
          "PARTICIPANT",
          locked,
          skills.get(i % skills.size()),
          team,
          i < 11 ? now - (16 - i) * 60000L : null,
          i == 13 || i == 14);
    }
    String[][] projects = {
      {"Wayfinder", "Accessible campus routes with step-free navigation."},
      {"Borrow Bin", "A shared equipment catalogue for student makers."},
      {"Watt Watch", "A live energy diary for student hostels."}
    };
    for (int i = 0; i < projects.length; i++) {
      db.update(
          "insert into project(team_id,revision,title,pitch,link,received_at,author_id)"
              + " values(?,1,?,?,?,?,?)",
          i + 1,
          projects[i][0],
          projects[i][1],
          "https://example.org/invictus/project-" + (i + 1),
          now - (3 - i) * 900000L,
          4 + i);
      db.update(
          "insert into review values(?,2,?,?,?,?)",
          i + 1,
          9 - i,
          8,
          8 + i % 2,
          "Clear problem statement and a focused prototype.");
    }
    db.update(
        "insert into review values(1,3,9,9,8,'Useful accessibility focus and a thoughtful"
            + " demonstration.')");
    notice(
        "Mentor desk is open",
        "Find the mentor team at the help desk in Hall B until the submission cutoff.",
        now - 1800000,
        "Update");
    notice(
        "Check-in at the main desk",
        "Bring your participant pass to the Innovation Lab entrance.",
        now - 5400000,
        "Logistics");
  }

  private void addAccount(
      String name,
      String alias,
      String role,
      String hash,
      String skills,
      Long team,
      Long checked,
      boolean contactOptIn) {
    db.update(
        "insert into"
            + " account(display_name,email,pass_hash,role,skills,team_id,pass_code,checked_at,contact_opt_in)"
            + " values(?,?,?,?,?,?,?,?,?)",
        name,
        alias + "@invictus.test",
        hash,
        role,
        skills,
        team,
        UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
        checked,
        contactOptIn);
  }

  private void notice(String title, String body, long at, String category) {
    db.update(
        "insert into bulletin(title,body,posted_at,category) values(?,?,?,?)",
        title,
        body,
        at,
        category);
  }
}
