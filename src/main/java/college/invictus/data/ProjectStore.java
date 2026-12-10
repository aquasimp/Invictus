package college.invictus.data;

import college.invictus.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ProjectStore {
  public record Project(
      long id,
      long teamId,
      String team,
      int revision,
      String title,
      String pitch,
      String link,
      Instant received,
      String author) {
    public String receipt() {
      return "INV-" + teamId + "-R" + revision;
    }
  }

  public record Review(long judgeId, Scorecard score) {}

  private final JdbcTemplate db;

  public ProjectStore(JdbcTemplate db) {
    this.db = db;
  }

  private static final String PROJECTS =
      """
      select p.*,t.name team,a.display_name author from project p join team t on p.team_id=t.id
      join account a on p.author_id=a.id
      """;

  private Project map(ResultSet r, int row) throws SQLException {
    return new Project(
        r.getLong("id"),
        r.getLong("team_id"),
        r.getString("team"),
        r.getInt("revision"),
        r.getString("title"),
        r.getString("pitch"),
        r.getString("link"),
        Instant.ofEpochMilli(r.getLong("received_at")),
        r.getString("author"));
  }

  public List<Project> current() {
    return db.query(
        PROJECTS
            + " where p.revision=(select max(x.revision) from project x where x.team_id=p.team_id)"
            + " order by t.name",
        this::map);
  }

  public List<Project> history(long team) {
    return db.query(PROJECTS + " where p.team_id=? order by p.revision desc", this::map, team);
  }

  public Project project(long id) {
    return db.query(PROJECTS + " where p.id=?", this::map, id).stream()
        .findFirst()
        .orElseThrow(() -> new EventRuleException("Project receipt not found."));
  }

  public List<Review> reviews(long project) {
    return db.query(
        """
        select r.* from review r join account a on a.id=r.judge_id
        where r.project_id=? and a.on_jury order by r.judge_id
        """,
        (r, n) ->
            new Review(
                r.getLong("judge_id"),
                new Scorecard(
                    r.getInt("impact"),
                    r.getInt("execution"),
                    r.getInt("originality"),
                    r.getString("feedback"))),
        project);
  }

  public List<RankingPolicy.Entry> entries() {
    return current().stream()
        .map(
            p ->
                new RankingPolicy.Entry(
                    p.teamId(),
                    p.team(),
                    p.title(),
                    reviews(p.id()).stream().map(Review::score).toList()))
        .toList();
  }

  public Set<Long> reviewedBy(long judgeId) {
    return Set.copyOf(
        db.queryForList("select project_id from review where judge_id=?", Long.class, judgeId));
  }
}
