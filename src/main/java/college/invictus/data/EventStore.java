package college.invictus.data;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EventStore {
  public record Event(Instant opens, Instant deadline, Instant published, String title, String venue) {
    public boolean acceptingAt(Instant instant) {
      return published == null && instant.isBefore(deadline);
    }
  }

  public record Bulletin(String title, String body, Instant posted, String category) {}

  public record Counts(int participants, int teams, int checked, int projects) {}

  private final JdbcTemplate db;

  public EventStore(JdbcTemplate db) {
    this.db = db;
  }

  public Event event() {
    return db.queryForObject(
        "select * from event_state where id=1",
        (rs, n) ->
            new Event(
                Instant.ofEpochMilli(rs.getLong("opens_at")),
                Instant.ofEpochMilli(rs.getLong("deadline")),
                rs.getObject("published_at") == null
                    ? null
                    : Instant.ofEpochMilli(rs.getLong("published_at")),
                rs.getString("title"), rs.getString("venue")));
  }

  public List<Bulletin> bulletins() {
    return db.query(
        "select * from bulletin order by posted_at desc, id desc",
        (rs, n) ->
            new Bulletin(
                rs.getString("title"),
                rs.getString("body"),
                Instant.ofEpochMilli(rs.getLong("posted_at")),
                rs.getString("category")));
  }

  public Counts counts() {
    return new Counts(
        count("select count(*) from account where role='PARTICIPANT' and hackathon_member"),
        count("select count(*) from team"),
        count("select count(*) from account where checked_at is not null"),
        count("select count(distinct team_id) from project"));
  }

  private int count(String sql) {
    return db.queryForObject(sql, Integer.class);
  }
}
