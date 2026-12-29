package college.invictus.service;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.data.EventStore.HackathonConfig;
import college.invictus.data.FileStore.Scope;
import college.invictus.domain.Account;
import college.invictus.domain.Admin;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.Judge;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.domain.Rules;
import college.invictus.domain.SocialIdentity;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PeopleService {
  private static final Set<String> SCREENING_STATUSES =
      Set.of("PENDING_REVIEW", "APPROVED", "WAITLISTED", "REJECTED");

  private final JdbcTemplate db;
  private final Directory people;
  private final EventGate gate;
  private final EventStore events;
  private final FormService forms;
  private final FileService files;
  private final BCryptPasswordEncoder encoder;
  private final Clock clock;

  public PeopleService(
      JdbcTemplate db,
      Directory people,
      EventGate gate,
      EventStore events,
      FormService forms,
      FileService files,
      BCryptPasswordEncoder encoder,
      Clock clock) {
    this.db = db;
    this.people = people;
    this.gate = gate;
    this.events = events;
    this.forms = forms;
    this.files = files;
    this.encoder = encoder;
    this.clock = clock;
  }

  public record Login(Account account, long version) {}
  public record TeamSelection(
      Long team, int teammates, String teamName, String track, boolean inviteOnly, String inviteCode) {
    public TeamSelection(Long team, int teammates, String teamName, String track) {
      this(team, teammates, teamName, track, false, "");
    }
  }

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
    return register(name, email, password, skills, college, selection, null);
  }

  @Transactional
  public Participant register(String name, String email, String password, String skills, String college,
      TeamSelection selection, HttpServletRequest request) {
    return registerParticipant(name, email, password, skills, college, selection, request, null);
  }

  public Optional<Login> socialLogin(SocialIdentity identity) {
    var match = people.linkedAccount(identity);
    if (match.isPresent()) {
      var credentials = match.get();
      if (!credentials.enabled() || !(credentials.account() instanceof Participant))
        throw new EventRuleException("This account is unavailable for social sign-in.");
      return Optional.of(new Login(credentials.account(), credentials.version()));
    }
    if (people.byEmail(identity.email()).isPresent())
      throw new EventRuleException("Sign in with your usual method first. Participants can link this provider under Sign-in methods.");
    return Optional.empty();
  }

  @Transactional
  public void linkProvider(Participant actor, SocialIdentity identity) {
    gate.locked();
    attach(actor, identity);
  }

  private void attach(Participant actor, SocialIdentity identity) {
    if (!actor.email().equals(identity.email()))
      throw new EventRuleException("Choose a provider account with the same email as your Invictus account.");
    if (people.linkedAccount(identity).isPresent() || people.linkedProviders(actor.id()).contains(identity.provider()))
      throw new EventRuleException("This sign-in method is already linked.");
    db.update("insert into social_identity(provider,subject,account_id) values(?,?,?)",
        identity.provider(), identity.subject(), actor.id());
  }

  @Transactional
  public Participant registerSocial(SocialIdentity identity, String name, String skills, String college,
      TeamSelection selection, HttpServletRequest request) {
    return registerParticipant(name, identity.email(), null, skills, college, selection, request, identity);
  }

  private Participant registerParticipant(String name, String email, String password, String skills, String college,
      TeamSelection selection, HttpServletRequest request, SocialIdentity identity) {
    boolean hackathon = selection != null;
    if (identity == null) Rules.password(password, 10);
    // Do the slow password work outside the event row lock.
    String hash = identity == null ? encoder.encode(password) : null;
    if (hackathon) gate.accepting();
    else gate.locked();
    var participant = (Participant) create(name, email, hash,
        hackathon ? Rules.text(skills, "Skills", 160) : "", "PARTICIPANT", hackathon);
    if (identity != null) attach(participant, identity);
    if (!hackathon) return participant;
    String publicCollege = Rules.college(college);
    var config = events.config();
    if (!publicCollege.isEmpty()) {
      db.update("update account set college=? where id=?", publicCollege, participant.id());
    }
    recordHackathonAnswers(participant.id(), config, request);
    applyTeamSelection(participant, selection, config, request);
    return participant;
  }

  @Transactional
  public Participant registerCampus(String name, String email, String password) {
    return registerParticipant(name, email, password, "", "", null, null, null);
  }

  @Transactional
  public void joinHackathon(Participant actor) {
    joinHackathon(actor, new TeamSelection(null, 0, "", ""));
  }

  @Transactional
  public void joinHackathon(Participant actor, TeamSelection selection) {
    joinHackathon(actor, selection, null);
  }

  @Transactional
  public void joinHackathon(Participant actor, TeamSelection selection, HttpServletRequest request) {
    gate.accepting();
    var config = events.config();
    if (people.member(actor.id()).hackathonMember())
      throw new EventRuleException("You are already registered for this hackathon.");
    db.update("update account set hackathon_member=true where id=?", actor.id());
    recordHackathonAnswers(actor.id(), config, request);
    applyTeamSelection(actor, selection, config, request);
  }

  private void recordHackathonAnswers(long participantId, HackathonConfig config, HttpServletRequest request) {
    forms.checkRequest(request, events.event().slug(), config);
    if (config.requireWoman() && request != null)
      db.update("update account set female_member=? where id=?",
          "true".equals(request.getParameter("femaleMember")), participantId);
    String status = config.screeningEnabled() ? "PENDING_REVIEW" : "APPROVED";
    String answersJson = "{}";
    if (!config.registrationForm().isEmpty()) {
      Map<String, Answer> answers = forms.collectFromRequest(
          config.registrationForm(), request, Map.of(),
          Scope.HACKATHON_PARTICIPANT, participantId, null, null);
      answersJson = forms.writeAnswers(answers);
    }
    db.update("""
        update account set hackathon_answers_json=?, hackathon_status=?, hackathon_registered_at=?
        where id=?
        """, answersJson, status, clock.millis(), participantId);
  }

  @Transactional
  public void updateHackathonRegistration(Participant actor, HttpServletRequest request) {
    gate.accepting();
    var intake = people.participantIntake(actor.id())
        .orElseThrow(() -> new EventRuleException("Join the hackathon first."));
    requireHackathon(actor);
    var config = events.config();
    if (!config.allowResponseEdits()) {
      throw new EventRuleException("The organiser locked registration form edits.");
    }
    Map<String, Answer> existing = forms.parseAnswers(intake.answersJson());
    forms.checkRequest(request, events.event().slug(), config.registrationForm(), intake.answersJson());
    Map<String, Answer> updated = forms.collectFromRequest(
        config.registrationForm(), request, existing,
        Scope.HACKATHON_PARTICIPANT, actor.id(), null, null);
    db.update("update account set hackathon_answers_json=? where id=?",
        forms.writeAnswers(updated), actor.id());
    files.removeReplaced(existing, updated, Scope.HACKATHON_PARTICIPANT, actor.id(), null, null);
  }

  private void applyTeamSelection(
      Participant actor, TeamSelection selection, HackathonConfig config, HttpServletRequest request) {
    if (selection.teammates() < 0 || selection.teammates() > config.maxTeammates()) {
      throw new EventRuleException("Choose between zero and " + config.maxTeammates() + " teammates.");
    }
    if (selection.team() != null) {
      join(actor, selection.team(), selection.inviteCode());
    } else if (selection.teammates() > 0) {
      if (selection.teammates() < config.minTeammates()) {
        throw new EventRuleException("Open at least " + config.minTeammates() + " teammate places.");
      }
      createTeam(actor, selection.teamName(), selection.track(), "",
          selection.teammates() + 1, config, selection.inviteOnly(), request);
    }
  }

  public enum StaffRole { ORGANISER, JUDGE }

  @Transactional
  public void addStaff(Admin admin, StaffRole role, String name, String email, String password) {
    Rules.password(password, 12);
    String hash = encoder.encode(password);
    if (role == StaffRole.JUDGE) gate.mutable();
    else gate.locked();
    create(name, email, hash, "", role.name(), false);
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
      String name, String email, String hash, String skills, String role, boolean hackathon) {
    email = Rules.email(email);
    name = Rules.text(name, "Display name", 80);
    if (name.contains("\n") || name.contains("\r"))
      throw new EventRuleException("Enter a single-line display name.");
    if (people.byEmail(email).isPresent())
      throw new EventRuleException("This email address is already registered.");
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
    gate.locked();
    requireHackathon(p);
    db.update("update account set college=? where id=?", Rules.college(college), p.id());
  }

  @Transactional
  public void formTeam(Participant p, String name, String track, String wanted) {
    formTeam(p, name, track, wanted, 3);
  }

  @Transactional
  public void formTeam(Participant p, String name, String track, String wanted, int teammates) {
    formTeam(p, name, track, wanted, teammates, null);
  }

  @Transactional
  public void formTeam(
      Participant p, String name, String track, String wanted, int teammates, HttpServletRequest request) {
    formTeam(p, name, track, wanted, teammates, false, request);
  }

  @Transactional
  public void formTeam(
      Participant p,
      String name,
      String track,
      String wanted,
      int teammates,
      boolean inviteOnly,
      HttpServletRequest request) {
    gate.accepting();
    var config = events.config();
    forms.checkRequest(request, events.event().slug(), config);
    int minAdd = Math.max(0, config.minTeammates());
    int maxAdd = config.maxTeammates();
    if (teammates < minAdd || teammates > maxAdd) {
      throw new EventRuleException("Choose between " + minAdd + " and " + maxAdd + " teammates.");
    }
    String cleanWanted = wanted == null || wanted.isBlank() ? "" : Rules.text(wanted, "Skills wanted", 180);
    createTeam(p, name, track, cleanWanted, teammates + 1, config, inviteOnly, request);
  }

  private void createTeam(
      Participant p,
      String name,
      String track,
      String wanted,
      int capacity,
      HackathonConfig config,
      boolean inviteOnly,
      HttpServletRequest request) {
    ensureSolo(p);
    name = Rules.text(name, "Team name", 60);
    checkTeamName(name, 0);
    if (config.teamLimit() != null && db.queryForObject("select count(*) from team", Integer.class) >= config.teamLimit())
      throw new EventRuleException("The team limit has been reached. Join an existing team.");
    String cleanTrack = resolveTrack(track, config);

    Map<String, Answer> intakeAnswers = Map.of();
    if (!config.teamForm().isEmpty()) {
      intakeAnswers = forms.collectFromRequest(
          config.teamForm(), request, Map.of(),
          Scope.HACKATHON_TEAM, p.id(), null, null);
    }
    String status = config.screeningEnabled() ? "PENDING_REVIEW" : "APPROVED";
    String inviteCode = inviteOnly ? generateInviteCode() : "";

    db.update("""
        insert into team(
          name, track, looking_for, capacity, intake_answers_json,
          screening_status, intake_updated_at, invite_code)
        values(?,?,?,?,?,?,?,?)
        """, name, cleanTrack, wanted, capacity, forms.writeAnswers(intakeAnswers), status,
        intakeAnswers.isEmpty() ? null : clock.millis(), inviteCode);

    Long teamId = db.queryForObject("select id from team where name=?", Long.class, name);
    db.update("update account set team_id=? where id=?", teamId, p.id());
    if (teamId != null) {
      for (Answer ans : intakeAnswers.values()) {
        if (ans != null && ans.isFile()) {
          files.attachTeam(ans.fileToken(), teamId);
        }
      }
    }
  }

  private static String generateInviteCode() {
    return UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
  }

  @Transactional
  public void updateTeamIntake(
      Participant actor,
      long teamId,
      String name,
      String track,
      String wanted,
      HttpServletRequest request) {
    gate.accepting();
    var member = requireHackathon(actor);
    if (member.teamId() == null || member.teamId() != teamId) {
      throw new EventRuleException("You can only edit your own team's intake.");
    }
    var team = people.teamIntake(teamId)
        .orElseThrow(() -> new EventRuleException("This team no longer exists."));
    var config = events.config();
    forms.checkRequest(request, events.event().slug(), config, team);
    if (!config.allowResponseEdits() && team.updatedAt() != null) {
      throw new EventRuleException("The organiser locked team intake edits.");
    }

    int capacity = team.capacity();
    String updatedName = team.name();
    String updatedTrack = team.track();
    String updatedWanted = team.wanted();
    if (!team.submitted()) {
      if (request != null && request.getParameter("capacity") != null) {
        try {
          capacity = Integer.parseInt(request.getParameter("capacity"));
        } catch (NumberFormatException invalid) {
          throw new EventRuleException("Enter a whole number for team size.");
        }
        if (capacity < config.minimumPlaces(team.members()) || capacity > config.maxTeamSize())
          throw new EventRuleException("Choose enough places for the current roster within the event limits.");
      }
      updatedName = Rules.text(name, "Team name", 60);
      checkTeamName(updatedName, teamId);
      updatedTrack = resolveTrack(track, config);
      updatedWanted = wanted == null || wanted.isBlank() ? "" : Rules.text(wanted, "Skills wanted", 180);
    }

    Map<String, Answer> existing = forms.parseAnswers(team.answersJson());
    Map<String, Answer> updatedAnswers = forms.collectFromRequest(
        config.teamForm(), request, existing,
        Scope.HACKATHON_TEAM, actor.id(), teamId, null);

    db.update("""
        update team set name=?, track=?, looking_for=?, capacity=?, intake_answers_json=?, intake_updated_at=?
        where id=?
        """, updatedName, updatedTrack, updatedWanted, capacity, forms.writeAnswers(updatedAnswers), clock.millis(), teamId);
    files.removeReplaced(existing, updatedAnswers, Scope.HACKATHON_TEAM, actor.id(), teamId, null);
  }

  private String resolveTrack(String raw, HackathonConfig config) {
    String clean = Rules.text(raw, "Track", 60);
    if (!config.allowCustomTrack() && !config.tracks().isEmpty()) {
      for (String allowed : config.tracks()) {
        if (allowed.equalsIgnoreCase(clean)) return allowed;
      }
      throw new EventRuleException("Choose one of the configured tracks: " + String.join(", ", config.tracks()) + ".");
    }
    return clean;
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

  @Transactional
  public void screenParticipant(Organiser actor, long participantId, String status, String note) {
    gate.mutable();
    String normalized = normalizeScreeningStatus(status);
    String cleanNote = note == null || note.isBlank() ? "" : Rules.text(note, "Screening note", 400);
    if (db.update("""
        update account set hackathon_status=?, hackathon_note=?
        where id=? and role='PARTICIPANT' and hackathon_member
        """, normalized, cleanNote, participantId) == 0) {
      throw new EventRuleException("Hackathon participant not found.");
    }
  }

  @Transactional
  public void screenTeam(Organiser actor, long teamId, String status, String note) {
    gate.mutable();
    String normalized = normalizeScreeningStatus(status);
    String cleanNote = note == null || note.isBlank() ? "" : Rules.text(note, "Screening note", 400);
    if (db.update("update team set screening_status=?, screening_note=? where id=?",
        normalized, cleanNote, teamId) == 0) {
      throw new EventRuleException("Team not found.");
    }
  }

  @Transactional
  public int bulkScreenParticipants(Organiser actor, List<Long> ids, String status, String note) {
    gate.mutable();
    var selected = selection(ids, "participant");
    for (long id : selected) screenParticipant(actor, id, status, note);
    return selected.size();
  }

  @Transactional
  public int bulkScreenTeams(Organiser actor, List<Long> ids, String status, String note) {
    gate.mutable();
    var selected = selection(ids, "team");
    for (long id : selected) screenTeam(actor, id, status, note);
    return selected.size();
  }

  static Set<Long> selection(List<Long> ids, String label) {
    if (ids == null || ids.isEmpty()) throw new EventRuleException("Select at least one " + label + ".");
    if (ids.stream().anyMatch(id -> id == null || id <= 0))
      throw new EventRuleException("Check your selection and try again.");
    return new LinkedHashSet<>(ids);
  }

  @Transactional
  public String configureInviteCode(Participant actor, long teamId, boolean enable) {
    gate.accepting();
    var member = requireHackathon(actor);
    if (member.teamId() == null || member.teamId() != teamId) {
      throw new EventRuleException("Only team members can change this team's invite settings.");
    }
    String next = enable ? generateInviteCode() : "";
    db.update("update team set invite_code=? where id=?", next, teamId);
    return next;
  }

  @Transactional
  public void updateTeamLogistics(
      Organiser actor, long teamId, String booth, String demoSlot, String mentorNotes, String awardTitle) {
    gate.mutable();
    String cleanBooth = optionalLine(booth, "Booth / table", 60);
    String cleanSlot = optionalLine(demoSlot, "Demo slot", 60);
    String cleanNotes = mentorNotes == null || mentorNotes.isBlank() ? "" : Rules.text(mentorNotes, "Mentor notes", 500);
    String cleanAward = optionalLine(awardTitle, "Special award", 100);
    if (db.update("""
        update team set booth=?, demo_slot=?, mentor_notes=?, award_title=? where id=?
        """, cleanBooth, cleanSlot, cleanNotes, cleanAward, teamId) == 0) {
      throw new EventRuleException("Team not found.");
    }
  }

  private static String optionalLine(String raw, String label, int max) {
    if (raw == null || raw.isBlank()) return "";
    String clean = Rules.text(raw, label, max);
    if (clean.chars().anyMatch(Character::isISOControl)) {
      throw new EventRuleException(label + " must fit on one line.");
    }
    return clean;
  }

  private static String normalizeScreeningStatus(String raw) {
    String norm = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
    if (!SCREENING_STATUSES.contains(norm)) {
      throw new EventRuleException("Choose a valid screening status.");
    }
    return norm;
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
    join(p, teamId, "");
  }

  @Transactional
  public void join(Participant p, long teamId, String inviteCode) {
    gate.accepting();
    ensureSolo(p);
    var team = people.team(teamId);
    if (team.submitted() || team.places() < 1 || team.members() >= events.config().maxTeamSize())
      throw new EventRuleException("This team is full or has already submitted.");
    if (team.isInviteOnly()) {
      String entered = inviteCode == null ? "" : inviteCode.strip();
      if (!team.inviteCode().equalsIgnoreCase(entered)) {
        throw new EventRuleException("This team is invite-only. Enter a valid team invite code.");
      }
    }
    db.update("update account set team_id=? where id=?", teamId, p.id());
  }

  public boolean femaleMember(Participant actor) {
    return Boolean.TRUE.equals(db.queryForObject("select female_member from account where id=?", Boolean.class, actor.id()));
  }

  @Transactional
  public void confirmMember(Participant actor, boolean confirmed) {
    gate.accepting();
    var member = requireHackathon(actor);
    if (!events.config().requireWoman() || (member.teamId() != null && people.team(member.teamId()).submitted()))
      throw new EventRuleException("The team declaration is locked.");
    db.update("update account set female_member=? where id=?", confirmed, actor.id());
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
    leave(p, null);
  }

  @Transactional
  public void leave(Participant p, Long expectedTeam) {
    gate.accepting();
    Long team = requireHackathon(p).teamId();
    if (expectedTeam != null && !expectedTeam.equals(team))
      throw new EventRuleException("Your team changed. Review your current team before leaving.");
    if (team == null) return;
    if (people.team(team).submitted())
      throw new EventRuleException("Team membership is fixed after the first submission.");
    db.update("update account set team_id=null where id=?", p.id());
    // Personal uploads made with an older version may still carry a team ID.
    db.update("update uploaded_file set team_id=null where owner_id=? and scope='HACKATHON_PARTICIPANT'", p.id());
    if (!Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from account where team_id=?)",
        Boolean.class, team))) {
      db.update("update uploaded_file set team_id=null where team_id=? and scope='HACKATHON_PARTICIPANT'", team);
      db.update("delete from uploaded_file where team_id=? and scope='HACKATHON_TEAM'", team);
      db.update("delete from team where id=?", team);
    }
  }

  @Transactional
  public boolean checkIn(Organiser actor, String code) {
    gate.mutable();
    String token = Rules.text(code, "Pass reference", 20).toUpperCase(Locale.ROOT);
    List<String> statuses = db.queryForList(
        "select hackathon_status from account where role='PARTICIPANT' and hackathon_member and upper(pass_code)=?",
        String.class, token);
    if (statuses.isEmpty()) {
      throw new EventRuleException("No participant has that pass reference.");
    }
    if (statuses.size() != 1) throw new EventRuleException("Ambiguous pass reference. Contact the organiser.");
    if (events.config().screeningEnabled() && !"APPROVED".equals(statuses.getFirst())) {
      throw new EventRuleException("This participant has not been shortlisted/approved for check-in yet.");
    }
    return db.update(
            "update account set checked_at=? where role='PARTICIPANT' and hackathon_member and upper(pass_code)=? and checked_at is null",
            clock.millis(),
            token)
        == 1;
  }
}
