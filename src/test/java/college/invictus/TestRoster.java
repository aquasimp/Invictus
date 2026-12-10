package college.invictus;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@TestConfiguration
@Order(10)
public class TestRoster implements CommandLineRunner {
  static final String EMAIL = "admin@college.test";
  static final String PASSWORD = "integration-staff-password";
  private final JdbcTemplate db;
  private final Clock clock;
  private final BCryptPasswordEncoder encoder;

  TestRoster(JdbcTemplate db, Clock clock, BCryptPasswordEncoder encoder) {
    this.db = db;
    this.clock = clock;
    this.encoder = encoder;
  }

  @Override
  @Transactional
  public void run(String... args) {
    long now = clock.millis();
    db.update("update event_state set opens_at=?, deadline=? where id=1",
        now - Duration.ofHours(2).toMillis(), now + Duration.ofHours(22).toMillis());
    String hash = encoder.encode(PASSWORD);
    addAccount("Alex Morgan", "organiser", "ORGANISER", hash, "", null, null, "");
    addAccount("Dev Shah", "judge", "JUDGE", hash, "", null, null, "");
    addAccount("Nila Rao", "judge2", "JUDGE", hash, "", null, null, "");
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
    List<String> colleges = List.of("Northbridge Institute of Technology",
        "Meridian College of Engineering", "Hillview University");
    for (int i = 0; i < names.size(); i++) {
      Long team = i < 13 ? Long.valueOf(1 + i % 5) : null;
      addAccount(
          names.get(i),
          i == 0 ? "participant" : "builder" + i,
          "PARTICIPANT",
          hash,
          skills.get(i % skills.size()),
          team,
          i < 11 ? now - (16 - i) * 60000L : null,
          colleges.get(i % colleges.size()));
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
          5 + i);
      db.update(
          "insert into review values(?,3,?,?,?,?)",
          i + 1,
          9 - i,
          8,
          8 + i % 2,
          "Clear problem statement and a focused prototype.");
    }
    db.update(
        "insert into review values(1,4,9,9,8,'Useful accessibility focus and a thoughtful"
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
      String college) {
    db.update(
        "insert into"
            + " account(display_name,email,pass_hash,role,skills,team_id,pass_code,checked_at,college)"
            + " values(?,?,?,?,?,?,?,?,?)",
        name,
        alias + "@invictus.test",
        hash,
        role,
        skills,
        team,
        UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
        checked,
        college);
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
