package college.invictus.service;

import college.invictus.data.Directory;
import college.invictus.domain.Account;
import college.invictus.domain.Admin;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Judge;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.domain.Rules;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PeopleService {
  private final JdbcTemplate db;
  private final Directory people;
  private final EventGate gate;
  private final BCryptPasswordEncoder encoder;
  private final Clock clock;

  public PeopleService(
      JdbcTemplate db,
      Directory people,
      EventGate gate,
      BCryptPasswordEncoder encoder,
      Clock clock) {
    this.db = db;
    this.people = people;
    this.gate = gate;
    this.encoder = encoder;
    this.clock = clock;
  }

  public record Login(Account account, long version) {}
  public record TeamSelection(Long team, int teammates, String teamName, String track) {}

  public Login signIn(String email, String password) {
    var identity = people.credentials(Rules.email(email));
    if (identity.isPresent() && password.getBytes(StandardCharsets.UTF_8).length <= 72) {
      var credentials = identity.get();
      if (credentials.enabled() && credentials.hash() != null && encoder.matches(password, credentials.hash())) {
        return new Login(credentials.account(), credentials.version());
      }
    }
    throw new EventRuleException("Check your user ID and password.");
  }

  @Transactional
  public Participant register(String name, String email, String password, String skills) {
    return register(name, email, password, skills, "");
  }

  @Transactional
  public Participant register(String name, String email, String password, String skills, String college) {
    return register(name, email, password, skills, college, new TeamSelection(null, 0, "", ""));
  }

  @Transactional
  public Participant register(String name, String email, String password, String skills, String college,
      TeamSelection selection) {
    String publicCollege = Rules.college(college);
    gate.accepting();
    var participant = (Participant)
        create(name, email, password, Rules.text(skills, "Skills", 160), "PARTICIPANT", true);
    if (!publicCollege.isEmpty())
      db.update("update account set college=? where id=?", publicCollege, participant.id());
    applyTeamSelection(participant, selection);
    return participant;
  }

  @Transactional
  public Participant registerCampus(String name, String email, String password) {
    gate.locked();
    return (Participant) create(name, email, password, "", "PARTICIPANT", false);
  }

  @Transactional
  public void joinHackathon(Participant actor) {
    joinHackathon(actor, new TeamSelection(null, 0, "", ""));
  }

  @Transactional
  public void joinHackathon(Participant actor, TeamSelection selection) {
    gate.accepting();
    db.update("update account set hackathon_member=true where id=?", actor.id());
    applyTeamSelection(actor, selection);
  }

  private void applyTeamSelection(Participant actor, TeamSelection selection) {
    if (selection.teammates() < 0 || selection.teammates() > 3)
      throw new EventRuleException("Choose between zero and three teammates.");
    if (selection.team() != null) {
      join(actor, selection.team());
    } else if (selection.teammates() > 0) {
      createTeam(actor, selection.teamName(), selection.track(), "", selection.teammates() + 1);
    }
  }

  public enum StaffRole { ORGANISER, JUDGE }

  @Transactional
  public void addStaff(Admin admin, StaffRole role, String name, String email, String password) {
    Rules.password(password, 12);
    if (role == StaffRole.JUDGE) gate.mutable();
    else gate.locked();
    create(name, email, password, "", role.name(), false);
  }

  @Transactional
  public void resetPassword(Admin admin, long id, String password) {
    Rules.password(password, 12);
    if (db.update("""
        update account set pass_hash=?, session_version=session_version+1 where id=? and role<>'ADMIN'
        """, encoder.encode(password), id) == 0) {
      throw new EventRuleException("Account unavailable for a password reset.");
    }
  }

  @Transactional
  public void changePassword(Account actor, String current, String password) {
    Rules.password(password, 12);
    var login = signIn(actor.email(), current);
    if (db.update("""
        update account set pass_hash=?, session_version=session_version+1
        where id=? and enabled and session_version=?
        """, encoder.encode(password), actor.id(), login.version()) == 0) {
      throw new EventRuleException("The account changed. Sign in again before changing the password.");
    }
  }

  @Transactional
  public void setStaffAccess(Admin admin, long id, boolean enabled) {
    var event = gate.locked();
    var account = people.byId(id)
        .filter(a -> (a instanceof Organiser && !(a instanceof Admin)) || a instanceof Judge)
        .orElseThrow(() -> new EventRuleException("Staff account unavailable."));
    // The live panel follows staff access. After publication its membership is frozen.
    if (account instanceof Judge && event.published() == null)
      db.update("update account set on_jury=? where id=?", enabled, id);
    db.update("""
        update account set enabled=?, session_version=session_version+1 where id=? and enabled<>?
        """, enabled, id, enabled);
  }

  private Account create(
      String name, String email, String password, String skills, String role, boolean hackathon) {
    email = Rules.email(email);
    name = Rules.text(name, "Display name", 80);
    if (name.contains("\n") || name.contains("\r"))
      throw new EventRuleException("Enter a single-line display name.");
    Rules.password(password, 10);
    if (people.byEmail(email).isPresent())
      throw new EventRuleException("This email address is already registered.");
    return insert(name, email, encoder.encode(password), skills, role, hackathon);
  }

  private Account insert(
      String name, String email, String hash, String skills, String role, boolean hackathon) {
    String code =
        UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    db.update(
        "insert into account(display_name,email,pass_hash,role,skills,pass_code,hackathon_member)"
            + " values(?,?,?,?,?,?,?)",
        name,
        email,
        hash,
        role,
        skills,
        code,
        hackathon);
    return people.byEmail(email).orElseThrow();
  }

  @Transactional
  public void profile(Participant p, String skills) {
    gate.accepting();
    requireHackathon(p);
    db.update("update account set skills=? where id=?", Rules.text(skills, "Skills", 160), p.id());
  }

  @Transactional
  public void updateCollege(Participant p, String college) {
    requireHackathon(p);
    db.update("update account set college=? where id=?", Rules.college(college), p.id());
  }

  @Transactional
  public void formTeam(Participant p, String name, String track, String wanted) {
    formTeam(p, name, track, wanted, 3);
  }

  @Transactional
  public void formTeam(Participant p, String name, String track, String wanted, int teammates) {
    gate.accepting();
    if (teammates < 1 || teammates > 3)
      throw new EventRuleException("Choose between one and three teammates.");
    createTeam(p, name, track, Rules.text(wanted, "Skills wanted", 180), teammates + 1);
  }

  private void createTeam(Participant p, String name, String track, String wanted, int capacity) {
    ensureSolo(p);
    name = Rules.text(name, "Team name", 60);
    checkTeamName(name, 0);
    db.update(
        "insert into team(name,track,looking_for,capacity) values(?,?,?,?)",
        name,
        Rules.text(track, "Track", 60),
        wanted, capacity);
    db.update(
        "update account set team_id=(select id from team where name=?) where id=?", name, p.id());
  }

  @Transactional
  public void editTeam(Organiser actor, long team, String name, String track, String wanted) {
    gate.mutable();
    name = Rules.text(name, "Team name", 60);
    checkTeamName(name, team);
    if (db.update("update team set name=?, track=?, looking_for=? where id=?", name,
        Rules.text(track, "Track", 60), wanted.isBlank() ? "" : Rules.text(wanted, "Skills wanted", 180), team) == 0) {
      throw new EventRuleException("This team no longer exists.");
    }
  }

  private void checkTeamName(String name, long exceptTeam) {
    if (Boolean.TRUE.equals(db.queryForObject(
        "select exists(select 1 from team where lower(name)=lower(?) and id<>?)",
        Boolean.class, name, exceptTeam))) {
      throw new EventRuleException("Another team has this name.");
    }
  }

  @Transactional
  public void join(Participant p, long teamId) {
    gate.accepting();
    ensureSolo(p);
    var team = people.team(teamId);
    if (team.submitted() || team.places() < 1)
      throw new EventRuleException("This team is full or has already submitted.");
    db.update("update account set team_id=? where id=?", teamId, p.id());
  }

  private void ensureSolo(Participant p) {
    if (requireHackathon(p).teamId() != null)
      throw new EventRuleException("Leave your current team before joining another.");
  }

  private Directory.Member requireHackathon(Participant participant) {
    var member = people.member(participant.id());
    if (!member.hackathonMember()) throw new EventRuleException("Join the hackathon from My workspace first.");
    return member;
  }

  @Transactional
  public void leave(Participant p) {
    gate.accepting();
    Long team = requireHackathon(p).teamId();
    if (team == null) return;
    if (people.team(team).submitted())
      throw new EventRuleException("Team membership is fixed after the first submission.");
    db.update("update account set team_id=null where id=?", p.id());
    db.update(
        "delete from team where id=? and not exists(select 1 from account where team_id=?)",
        team,
        team);
  }

  @Transactional
  public boolean checkIn(Organiser actor, String code) {
    gate.mutable();
    String token = Rules.text(code, "Pass reference", 20).toUpperCase(Locale.ROOT);
    if (db.queryForObject(
            "select count(*) from account where role='PARTICIPANT' and hackathon_member and pass_code=?",
            Integer.class,
            token)
        == 0) throw new EventRuleException("No participant has that pass reference.");
    return db.update(
            "update account set checked_at=? where pass_code=? and checked_at is null",
            clock.millis(),
            token)
        == 1;
  }
}
