package college.invictus.service;

import college.invictus.data.Directory;
import college.invictus.domain.*;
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

  public Account signIn(String email, String password) {
    var account = people.byEmail(Rules.email(email));
    if (account.isPresent()
        && password.getBytes(StandardCharsets.UTF_8).length <= 72
        && encoder.matches(
            password,
            db.queryForObject(
                "select pass_hash from account where id=?", String.class, account.get().id())))
      return account.get();
    throw new EventRuleException("Check your email address and password.");
  }

  @Transactional
  public Participant register(String name, String email, String password, String skills) {
    gate.accepting();
    return (Participant)
        create(name, email, password, Rules.text(skills, "Skills", 160), "PARTICIPANT");
  }

  @Transactional
  public void addJudge(Organiser organiser, String name, String email, String password) {
    gate.mutable();
    create(name, email, password, "", "JUDGE");
  }

  private Account create(String name, String email, String password, String skills, String role) {
    email = Rules.email(email);
    name = Rules.text(name, "Display name", 80);
    if (name.contains("\n") || name.contains("\r"))
      throw new EventRuleException("Enter a single-line display name.");
    if (password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72)
      throw new EventRuleException(
          "Use a password of at least 10 characters and at most 72 UTF-8 bytes.");
    if (people.byEmail(email).isPresent())
      throw new EventRuleException("This email address is already registered.");
    String code =
        UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    db.update(
        "insert into account(display_name,email,pass_hash,role,skills,pass_code)"
            + " values(?,?,?,?,?,?)",
        name,
        email,
        encoder.encode(password),
        role,
        skills,
        code);
    return people.byEmail(email).orElseThrow();
  }

  @Transactional
  public void profile(Participant p, String skills, boolean contact) {
    gate.accepting();
    db.update(
        "update account set skills=?, contact_opt_in=? where id=?",
        Rules.text(skills, "Skills", 160),
        contact,
        p.id());
  }

  @Transactional
  public void formTeam(Participant p, String name, String track, String wanted) {
    gate.accepting();
    ensureSolo(p);
    name = Rules.text(name, "Team name", 60);
    if (db.queryForObject(
            "select count(*) from team where lower(name)=lower(?)", Integer.class, name)
        > 0) throw new EventRuleException("Another team has this name.");
    db.update(
        "insert into team(name,track,looking_for) values(?,?,?)",
        name,
        Rules.text(track, "Track", 60),
        Rules.text(wanted, "Skills wanted", 180));
    db.update(
        "update account set team_id=(select id from team where name=?) where id=?", name, p.id());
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
    if (people.member(p.id()).teamId() != null)
      throw new EventRuleException("Leave your current team before joining another.");
  }

  @Transactional
  public void leave(Participant p) {
    gate.accepting();
    Long team = people.member(p.id()).teamId();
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
            "select count(*) from account where role='PARTICIPANT' and pass_code=?",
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
