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
  public record Credentials(Account account, String hash, long version, boolean enabled) {}
  public record ManagedAccount(long id, String name, String email, String role, boolean enabled) {}
  public record Member(
      long id,
      String name,
      String skills,
      Long teamId,
      String team,
      String pass,
      Long checked,
      String college,
      boolean hackathonMember) {}

  public record PublicMember(String name, String college) {}
  public record StaffMember(String name, String college, String email, String skills, Long checked) {}
  public record TeamFolder(long id, String name, int members, int capacity, boolean submitted, boolean inviteOnly) {
    public boolean hasRoom() {
      return members < capacity && !submitted;
    }
  }

  public record Team(
      long id, String name, String track, String wanted, int members, int capacity, boolean submitted,
      String inviteCode, String booth, String demoSlot, String mentorNotes, String awardTitle) {
    public int places() {
      return capacity - members;
    }

    public boolean isInviteOnly() {
      return inviteCode != null && !inviteCode.isEmpty();
    }
  }

  public record ParticipantIntake(
      long id,
      String name,
      String email,
      String college,
      String skills,
      Long teamId,
      String teamName,
      String passCode,
      Long checkedAt,
      String answersJson,
      String status,
      String note,
      Long registeredAt) {}

  public record TeamIntake(
      long id,
      String name,
      String track,
      String wanted,
      int members,
      int capacity,
      boolean submitted,
      String answersJson,
      String status,
      String note,
      Long updatedAt,
      String inviteCode,
      String booth,
      String demoSlot,
      String mentorNotes,
      String awardTitle) {
    public boolean isInviteOnly() {
      return inviteCode != null && !inviteCode.isEmpty();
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

  public Optional<Credentials> credentials(String email) {
    return db.query("select * from account where email=?", this::readCredentials, email).stream().findFirst();
  }

  private Credentials readCredentials(ResultSet r, int row) throws SQLException {
    return new Credentials(account(r, row), r.getString("pass_hash"),
        r.getLong("session_version"), r.getBoolean("enabled")
            && (!"ORGANISER".equals(r.getString("role"))
                || Boolean.TRUE.equals(db.queryForObject("select allow_organisers from event_state where id=1", Boolean.class))));
  }

  public Optional<Credentials> linkedAccount(SocialIdentity identity) {
    return db.query("""
        select a.* from account a join social_identity s on a.id=s.account_id
        where s.provider=? and s.subject=?
        """, this::readCredentials, identity.provider(), identity.subject()).stream().findFirst();
  }

  public List<String> linkedProviders(long accountId) {
    return db.queryForList("select provider from social_identity where account_id=?", String.class, accountId);
  }

  public Optional<Account> signedIn(long id, long version) {
    return db.query("select id,display_name,email,role from account where id=? and session_version=? and enabled"
        + " and (role<>'ORGANISER' or (select allow_organisers from event_state where id=1))",
        this::account, id, version).stream().findFirst();
  }

  public List<ManagedAccount> managedAccounts(String query) {
    return db.query("""
        select id,display_name,email,role,enabled from account where role in ('ORGANISER','JUDGE')
        or (role='PARTICIPANT' and ?<>'' and
           (locate(lower(?), lower(display_name))>0 or locate(lower(?), lower(email))>0))
        order by case when role='PARTICIPANT' then 1 else 0 end, display_name, id
        """,
        (r, n) -> new ManagedAccount(r.getLong(1), r.getString(2), r.getString(3),
            r.getString(4), r.getBoolean(5)), query, query, query);
  }

  private Account account(ResultSet rs, int row) throws SQLException {
    long id = rs.getLong("id");
    String name = rs.getString("display_name"), email = rs.getString("email");
    return switch (rs.getString("role")) {
      case "ORGANISER" -> new Organiser(id, name, email);
      case "ADMIN" -> new Admin(id, name, email);
      case "JUDGE" -> new Judge(id, name, email);
      case "PARTICIPANT" -> new Participant(id, name, email);
      default -> throw new IllegalStateException("Unknown account role");
    };
  }

  private static final String MEMBERS =
      """
      select a.id, a.display_name, a.skills, a.team_id, t.name team, a.pass_code, a.checked_at,
             a.college, a.hackathon_member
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
        r.getString(8),
        r.getBoolean(9));
  }

  public Member member(long id) {
    return db.queryForObject(MEMBERS + " and a.id=?", this::mapMember, id);
  }

  public List<Member> roster() {
    return db.query(MEMBERS + " and a.hackathon_member order by a.display_name", this::mapMember);
  }

  private static final String FOLDERS = """
      select t.id, t.name, t.capacity, (select count(*) from account a where a.team_id=t.id
                            and a.role='PARTICIPANT' and a.hackathon_member) members,
             exists(select 1 from project p where p.team_id=t.id) submitted,
             (t.invite_code <> '') invite_only
      from team t
      """;

  private static final String MATCH_MEMBER = """
      (locate(lower(?), lower(a.display_name)) > 0 or locate(lower(?), lower(a.college)) > 0)
      """;

  public List<TeamFolder> searchFolders(String query) {
    return searchFolders(query, "", false);
  }

  public List<TeamFolder> searchFolders(String query, String track, boolean openOnly) {
    String cleanQ = query == null ? "" : query.strip();
    String cleanT = track == null ? "" : track.strip();
    return db.query(FOLDERS + """
        where (?='' or locate(lower(?), lower(t.name)) > 0 or exists (
          select 1 from account a where a.team_id=t.id and a.role='PARTICIPANT'
          and a.hackathon_member and
        """ + MATCH_MEMBER + """
        ))
        and (?='' or lower(t.track)=lower(?))
        and (not ? or (not exists(select 1 from project p where p.team_id=t.id)
             and (t.invite_code is null or t.invite_code = '')
             and (select count(*) from account a where a.team_id=t.id and a.role='PARTICIPANT' and a.hackathon_member) < t.capacity))
        order by t.name
        """, this::mapFolder, cleanQ, cleanQ, cleanQ, cleanQ, cleanT, cleanT, openOnly);
  }

  public Optional<TeamFolder> folder(long team) {
    return db.query(FOLDERS + " where t.id=?", this::mapFolder, team).stream().findFirst();
  }

  private TeamFolder mapFolder(ResultSet r, int row) throws SQLException {
    return new TeamFolder(r.getLong("id"), r.getString("name"), r.getInt("members"),
        r.getInt("capacity"), r.getBoolean("submitted"), r.getBoolean("invite_only"));
  }

  private static final String FOLDER_MEMBERS = """
      from account a where a.role='PARTICIPANT' and a.hackathon_member
      and a.team_id is not distinct from ?
      and (?='' or
      """ + MATCH_MEMBER + ") order by a.display_name, a.id";

  public List<PublicMember> publicMembers(Long team, String query) {
    return db.query("select a.display_name, a.college " + FOLDER_MEMBERS,
        (r, row) -> new PublicMember(r.getString(1), r.getString(2)), team, query, query, query);
  }

  public List<StaffMember> staffMembers(Long team, String query) {
    return db.query("select a.display_name, a.college, a.email, a.skills, a.checked_at " + FOLDER_MEMBERS,
        (r, row) -> new StaffMember(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
            r.getObject(5, Long.class)), team, query, query, query);
  }

  public List<Team> teams() {
    return db.query(TEAMS + " order by t.name", this::mapTeam);
  }

  public List<Team> openTeams(Long requestedTeam) {
    return teams().stream()
        .filter(team -> !team.submitted() && team.places() > 0
            && (!team.isInviteOnly() || (requestedTeam != null && requestedTeam == team.id())))
        .toList();
  }

  private static final String TEAMS = """
      select t.*, (select count(*) from account a where a.team_id=t.id) members,
      exists(select 1 from project p where p.team_id=t.id) submitted from team t
      """;

  private Team mapTeam(ResultSet r, int row) throws SQLException {
    return new Team(r.getLong("id"), r.getString("name"), r.getString("track"),
        r.getString("looking_for"), r.getInt("members"), r.getInt("capacity"), r.getBoolean("submitted"),
        nonNull(r.getString("invite_code")), nonNull(r.getString("booth")),
        nonNull(r.getString("demo_slot")), nonNull(r.getString("mentor_notes")),
        nonNull(r.getString("award_title")));
  }

  private static String nonNull(String s) {
    return s == null ? "" : s;
  }

  public Team team(long id) {
    return db.query(TEAMS + " where t.id=?", this::mapTeam, id).stream().findFirst()
        .orElseThrow(() -> new EventRuleException("This team no longer exists."));
  }

  public int judgeCount() {
    return judges().size();
  }

  public List<Judge> judges() {
    return db.query(
        """
        select id,display_name,email from account where role='JUDGE' and on_jury
        order by display_name
        """,
        (r, n) -> new Judge(r.getLong(1), r.getString(2), r.getString(3)));
  }

  public Optional<ParticipantIntake> participantIntake(long id) {
    return db.query("""
        select a.id, a.display_name, a.email, a.college, a.skills, a.team_id, t.name team_name,
               a.pass_code, a.checked_at, a.hackathon_answers_json, a.hackathon_status,
               a.hackathon_note, a.hackathon_registered_at
        from account a left join team t on t.id = a.team_id
        where a.id=? and a.role='PARTICIPANT'
        """, (r, n) -> new ParticipantIntake(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
            r.getObject(6, Long.class), r.getString(7), r.getString(8), r.getObject(9, Long.class),
            r.getString(10), r.getString(11), r.getString(12), r.getObject(13, Long.class)),
        id).stream().findFirst();
  }

  public List<ParticipantIntake> allParticipantIntakes() {
    return db.query("""
        select a.id, a.display_name, a.email, a.college, a.skills, a.team_id, t.name team_name,
               a.pass_code, a.checked_at, a.hackathon_answers_json, a.hackathon_status,
               a.hackathon_note, a.hackathon_registered_at
        from account a left join team t on t.id = a.team_id
        where a.role='PARTICIPANT' and a.hackathon_member
        order by a.display_name, a.id
        """, (r, n) -> new ParticipantIntake(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
            r.getObject(6, Long.class), r.getString(7), r.getString(8), r.getObject(9, Long.class),
            r.getString(10), r.getString(11), r.getString(12), r.getObject(13, Long.class)));
  }

  public Optional<TeamIntake> teamIntake(long teamId) {
    return db.query("""
        select t.id, t.name, t.track, t.looking_for,
               (select count(*) from account a where a.team_id=t.id) members,
               t.capacity,
               exists(select 1 from project p where p.team_id=t.id) submitted,
               t.intake_answers_json, t.screening_status, t.screening_note, t.intake_updated_at,
               t.invite_code, t.booth, t.demo_slot, t.mentor_notes, t.award_title
        from team t where t.id=?
        """, (r, n) -> new TeamIntake(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getInt(5),
            r.getInt(6), r.getBoolean(7), r.getString(8), r.getString(9),
            r.getString(10), r.getObject(11, Long.class),
            nonNull(r.getString(12)), nonNull(r.getString(13)), nonNull(r.getString(14)),
            nonNull(r.getString(15)), nonNull(r.getString(16))), teamId).stream().findFirst();
  }

  public List<TeamIntake> allTeamIntakes() {
    return db.query("""
        select t.id, t.name, t.track, t.looking_for,
               (select count(*) from account a where a.team_id=t.id) members,
               t.capacity,
               exists(select 1 from project p where p.team_id=t.id) submitted,
               t.intake_answers_json, t.screening_status, t.screening_note, t.intake_updated_at,
               t.invite_code, t.booth, t.demo_slot, t.mentor_notes, t.award_title
        from team t order by t.name, t.id
        """, (r, n) -> new TeamIntake(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getInt(5),
            r.getInt(6), r.getBoolean(7), r.getString(8), r.getString(9),
            r.getString(10), r.getObject(11, Long.class),
            nonNull(r.getString(12)), nonNull(r.getString(13)), nonNull(r.getString(14)),
            nonNull(r.getString(15)), nonNull(r.getString(16))));
  }
}
