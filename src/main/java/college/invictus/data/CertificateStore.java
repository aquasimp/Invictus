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
      String eventTitle) {}

  // Publication locks the hackathon title along with its results.
  private static final String CERTIFICATES = """
      select c.*, e.title event_title from certificate c join event_state e on e.id=1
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
        r.getString("event_title"));
  }

  public List<Credential> all() {
    return db.query(CERTIFICATES + " order by placing,holder", this::map);
  }

  public Optional<Credential> byCode(String code) {
    return db
        .query(
            CERTIFICATES + " where code=?",
            this::map,
            code.strip().toUpperCase(Locale.ROOT))
        .stream()
        .findFirst();
  }

  public Optional<Credential> forPerson(long id) {
    return db.query(CERTIFICATES + " where participant_id=?", this::map, id).stream()
        .findFirst();
  }
}
