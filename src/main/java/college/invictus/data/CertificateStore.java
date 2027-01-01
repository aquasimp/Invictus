package college.invictus.data;

import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CertificateStore {
  public record Credential(
      String code,
      long person,
      String holder,
      String team,
      String project,
      int rank,
      Instant issued,
      String recipient,
      String eventTitle,
      String awardTitle,
      Long activityId) {

    public Credential(
        String code, long person, String holder, String team, String project,
        int rank, Instant issued, String recipient, String eventTitle) {
      this(code, person, holder, team, project, rank, issued, recipient, eventTitle, "", null);
    }

    public boolean isCampus() {
      return activityId != null;
    }
  }

  // Publication locks the hackathon title along with its results.
  private static final String CERTIFICATES = """
      select c.*, e.title event_title from certificate c join event_state e on e.id=1
      """;

  private static final String CAMPUS_CERTIFICATES = """
      select c.* from campus_certificate c
      """;

  private final JdbcTemplate db;

  public CertificateStore(JdbcTemplate db) {
    this.db = db;
  }

  private Credential map(ResultSet r, int n) throws SQLException {
    return new Credential(
        r.getString("code"),
        r.getLong("participant_id"),
        r.getString("holder"),
        r.getString("team_name"),
        r.getString("project_title"),
        r.getInt("placing"),
        Instant.ofEpochMilli(r.getLong("issued_at")),
        r.getString("recipient"),
        r.getString("event_title"),
        r.getString("award_title") == null ? "" : r.getString("award_title"),
        null);
  }

  private Credential mapCampus(ResultSet r, int n) throws SQLException {
    return new Credential(
        r.getString("code"),
        r.getLong("participant_id"),
        r.getString("holder"),
        r.getString("team_name") == null ? "" : r.getString("team_name"),
        r.getString("activity_title"),
        0,
        Instant.ofEpochMilli(r.getLong("issued_at")),
        r.getString("recipient"),
        r.getString("event_title"),
        r.getString("award_label"),
        r.getLong("activity_id"));
  }

  public List<Credential> all() {
    return db.query(CERTIFICATES + " order by placing,holder", this::map);
  }

  public Optional<Credential> byCode(String code) {
    String normalized = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
    if (normalized.isEmpty()) return Optional.empty();
    var hack = db.query(CERTIFICATES + " where code=?", this::map, normalized).stream().findFirst();
    if (hack.isPresent()) return hack;
    return db.query(CAMPUS_CERTIFICATES + " where code=?", this::mapCampus, normalized).stream().findFirst();
  }

  public Optional<Credential> forPerson(long id) {
    return db.query(CERTIFICATES + " where participant_id=?", this::map, id).stream()
        .findFirst();
  }

  public List<Credential> campusForPerson(long id) {
    return db.query(CAMPUS_CERTIFICATES + " where participant_id=? order by issued_at desc, code",
        this::mapCampus, id);
  }

  public List<Credential> campusForActivity(long activityId) {
    return db.query(CAMPUS_CERTIFICATES + " where activity_id=? order by award_label, holder",
        this::mapCampus, activityId);
  }
}
