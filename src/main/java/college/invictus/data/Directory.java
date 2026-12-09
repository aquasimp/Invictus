package college.invictus.data;

import college.invictus.domain.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class Directory {
  public record Member(
      long id,
      String name,
      String skills,
      Long teamId,
      String team,
      String pass,
      Long checked,
      String contactEmail) {}

  public record Team(
      long id, String name, String track, String wanted, int members, boolean submitted) {
    public int places() {
      return 4 - members;
    }
  }

  private final JdbcTemplate db;

  public Directory(JdbcTemplate db) {
    this.db = db;
  }

  public Optional<Account> byId(long id) {
    return db.query("select * from account where id=?", this::account, id).stream().findFirst();
  }

  public Optional<Account> byEmail(String email) {
    return db.query("select * from account where email=?", this::account, email).stream()
        .findFirst();
  }

  public Optional<Account> byGoogleSubject(String subject) {
    return db.query("select * from account where google_subject=?", this::account, subject).stream()
        .findFirst();
  }

  private Account account(ResultSet rs, int row) throws SQLException {
    long id = rs.getLong("id");
    String name = rs.getString("display_name"), email = rs.getString("email");
    return switch (rs.getString("role")) {
      case "ORGANISER" -> new Organiser(id, name, email);
      case "JUDGE" -> new Judge(id, name, email);
      case "PARTICIPANT" -> new Participant(id, name, email);
      default -> throw new IllegalStateException("Unknown account role");
    };
  }

  private static final String MEMBERS =
      """
      select a.id, a.display_name, a.skills, a.team_id, t.name team, a.pass_code, a.checked_at,
             case when a.contact_opt_in then a.email end
      from account a left join team t on t.id=a.team_id where a.role='PARTICIPANT'
      """;

  private Member mapMember(ResultSet r, int n) throws SQLException {
    return new Member(
        r.getLong(1),
        r.getString(2),
        r.getString(3),
        r.getObject(4, Long.class),
        r.getString(5),
        r.getString(6),
        r.getObject(7, Long.class),
        r.getString(8));
  }

  public Member member(long id) {
    return db.queryForObject(MEMBERS + " and a.id=?", this::mapMember, id);
  }

  public List<Member> roster() {
    return db.query(MEMBERS + " order by a.display_name", this::mapMember);
  }

  public List<Team> teams() {
    return db.query(
        """
        select t.*, (select count(*) from account a where a.team_id=t.id) members,
        exists(select 1 from project p where p.team_id=t.id) submitted from team t order by t.name
        """,
        (r, n) ->
            new Team(
                r.getLong("id"),
                r.getString("name"),
                r.getString("track"),
                r.getString("looking_for"),
                r.getInt("members"),
                r.getBoolean("submitted")));
  }

  public Team team(long id) {
    return teams().stream()
        .filter(t -> t.id() == id)
        .findFirst()
        .orElseThrow(() -> new EventRuleException("This team no longer exists."));
  }

  public int judgeCount() {
    return db.queryForObject("select count(*) from account where role='JUDGE'", Integer.class);
  }

  public List<Judge> judges() {
    return db.query(
        "select id,display_name,email from account where role='JUDGE' order by display_name",
        (r, n) -> new Judge(r.getLong(1), r.getString(2), r.getString(3)));
  }
}
