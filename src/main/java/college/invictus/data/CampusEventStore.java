package college.invictus.data;

import college.invictus.domain.CampusEvent;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.FormSchema.Field;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class CampusEventStore {
  private static final TypeReference<List<Field>> FIELD_LIST = new TypeReference<>() {};
  private static final TypeReference<List<Member>> MEMBERS = new TypeReference<>() {};
  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};

  private static final String ACTIVITIES = """
      select a.*,
             (select count(*) from campus_registration r where r.activity_id=a.id
              and r.status in ('APPROVED','PENDING_REVIEW')) registered,
             (select count(*) from campus_registration r where r.activity_id=a.id
              and r.checked_at is not null) checked_in,
             mine.registered_at joined_at, mine.checked_at,
             mine.status mine_status, mine.team_name mine_team,
             mine.pass_code mine_pass, mine.answers_json mine_answers
      from campus_activity a
      left join campus_registration mine on mine.activity_id=a.id and mine.participant_id=?
      where a.event_id=?
      """;

  private final JdbcTemplate db;
  private final JsonMapper json;

  public CampusEventStore(JdbcTemplate db, JsonMapper json) {
    this.db = db;
    this.json = json;
  }

  public List<CampusEvent> publishedEvents() {
    return db.query("select * from campus_event where published order by starts_at, id", this::event);
  }

  public List<CampusEvent> ownedEvents(long organiser) {
    return db.query("select * from campus_event where organiser_id=? order by starts_at, id",
        this::event, organiser);
  }

  public List<CampusEvent> allEvents() {
    return db.query("select * from campus_event order by starts_at, id", this::event);
  }

  public Optional<CampusEvent> event(String slug, boolean lock) {
    return db.query("select * from campus_event where slug=?" + lockClause(lock),
        this::event, slug).stream().findFirst();
  }

  public Optional<CampusEvent> publishedEvent(String slug, boolean lock) {
    return db.query("select * from campus_event where slug=? and published" + lockClause(lock),
        this::event, slug).stream().findFirst();
  }

  public Optional<CampusEvent> ownedEvent(String slug, long organiser, boolean lock) {
    return db.query("select * from campus_event where slug=? and organiser_id=?" + lockClause(lock),
        this::event, slug, organiser).stream().findFirst();
  }

  public boolean isActivityOwnedBy(long activityId, long organiserId) {
    return Boolean.TRUE.equals(db.queryForObject("""
        select exists(
          select 1 from campus_activity a join campus_event e on e.id=a.event_id
          where a.id=? and e.organiser_id=?
        )
        """, Boolean.class, activityId, organiserId));
  }

  private String lockClause(boolean lock) {
    return lock ? " for update" : "";
  }

  private CampusEvent event(ResultSet r, int row) throws SQLException {
    return new CampusEvent(r.getLong("id"), r.getString("slug"), new Details(
        r.getString("title"), r.getString("category"), r.getString("description"),
        r.getString("venue"), r.getLong("starts_at"), r.getObject("ends_at", Long.class)),
        r.getBoolean("published"), r.getString("banner_token"), r.getString("brochure_token"),
        r.getObject("created_at", Long.class));
  }

  public List<Activity> activities(long event, Long participant) {
    return db.query(ACTIVITIES + " order by a.starts_at, a.id", this::activity, participant, event);
  }

  public Optional<Activity> activity(long event, long activity, Long participant) {
    return db.query(ACTIVITIES + " and a.id=?", this::activity, participant, event, activity)
        .stream().findFirst();
  }

  private Activity activity(ResultSet r, int row) throws SQLException {
    List<Field> fields = parseList(r.getString("form_schema_json"), FIELD_LIST);
    var details = new ActivityDetails(
        r.getString("title"), r.getString("description"), r.getString("venue"),
        r.getLong("starts_at"), r.getObject("ends_at", Long.class),
        r.getObject("opens_at", Long.class), r.getObject("closes_at", Long.class),
        r.getObject("capacity", Integer.class), r.getString("question"),
        parseParticipation(r.getString("participation_mode")),
        r.getInt("min_team_size"), r.getInt("max_team_size"),
        r.getBoolean("allow_waitlist"), parseApproval(r.getString("approval_mode")),
        r.getBoolean("allow_edit"), fields, r.getString("rules_json") == null
            ? ActivityRules.DEFAULT : json.readValue(r.getString("rules_json"), ActivityRules.class));
    return new Activity(r.getLong("id"), details, r.getBoolean("registration_open"),
        r.getInt("registered"), r.getInt("checked_in"), r.getObject("joined_at", Long.class),
        r.getObject("checked_at", Long.class),
        nonNull(r.getString("mine_status"), "APPROVED"),
        nonNull(r.getString("mine_team"), ""),
        nonNull(r.getString("mine_pass"), ""),
        nonNull(r.getString("mine_answers"), "{}"));
  }

  public List<RosterEntry> roster(long activity) {
    return db.query("""
        select p.id, p.display_name, p.email, r.answer, r.registered_at, r.checked_at,
               r.team_name, r.team_members_json, r.status, r.review_note, r.pass_code,
               r.answers_json, r.updated_at, r.award_label, cc.code cert_code,
               r.members_json, r.submission_token, r.submitted_at, f.original_name
        from campus_registration r
        left join uploaded_file f on f.token=r.submission_token
        join account p on p.id=r.participant_id
        left join campus_certificate cc on cc.activity_id=r.activity_id and cc.participant_id=r.participant_id
        where r.activity_id=? order by r.registered_at, p.display_name, p.id
        """, (r, row) -> new RosterEntry(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getLong(5),
            r.getObject(6, Long.class), nonNull(r.getString(7), ""),
            parseList(r.getString(8), STRING_LIST),
            nonNull(r.getString(9), "APPROVED"), nonNull(r.getString(10), ""),
            nonNull(r.getString(11), ""), nonNull(r.getString(12), "{}"),
            r.getObject(13, Long.class), nonNull(r.getString(14), ""),
            nonNull(r.getString(15), ""), parseList(r.getString(16), MEMBERS),
            r.getString(17), r.getObject(18, Long.class), r.getString(19)), activity);
  }

  public Optional<RosterEntry> registration(long activity, long participant) {
    return db.query("""
        select p.id, p.display_name, p.email, r.answer, r.registered_at, r.checked_at,
               r.team_name, r.team_members_json, r.status, r.review_note, r.pass_code,
               r.answers_json, r.updated_at, r.award_label, cc.code cert_code,
               r.members_json, r.submission_token, r.submitted_at, f.original_name
        from campus_registration r
        left join uploaded_file f on f.token=r.submission_token
        join account p on p.id=r.participant_id
        left join campus_certificate cc on cc.activity_id=r.activity_id and cc.participant_id=r.participant_id
        where r.activity_id=? and r.participant_id=?
        """, (r, row) -> new RosterEntry(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getLong(5),
            r.getObject(6, Long.class), nonNull(r.getString(7), ""),
            parseList(r.getString(8), STRING_LIST),
            nonNull(r.getString(9), "APPROVED"), nonNull(r.getString(10), ""),
            nonNull(r.getString(11), ""), nonNull(r.getString(12), "{}"),
            r.getObject(13, Long.class), nonNull(r.getString(14), ""),
            nonNull(r.getString(15), ""), parseList(r.getString(16), MEMBERS),
            r.getString(17), r.getObject(18, Long.class), r.getString(19)), activity, participant).stream().findFirst();
  }

  public List<Signup> signups(long participant) {
    return db.query("""
        select e.slug, e.title, a.title, a.id, a.starts_at, r.checked_at, r.status,
               r.team_name, r.pass_code, r.award_label, cc.code cert_code
        from campus_registration r
        join campus_activity a on a.id=r.activity_id
        join campus_event e on e.id=a.event_id
        left join campus_certificate cc on cc.activity_id=r.activity_id and cc.participant_id=r.participant_id
        where r.participant_id=?
        order by a.starts_at, a.id
        """, (r, row) -> new Signup(
            r.getString(1), r.getString(2), r.getString(3), r.getLong(4), r.getLong(5),
            r.getObject(6, Long.class), nonNull(r.getString(7), "APPROVED"),
            nonNull(r.getString(8), ""), nonNull(r.getString(9), ""),
            nonNull(r.getString(10), ""), nonNull(r.getString(11), "")), participant);
  }

  public List<CampusBulletin> bulletins(long eventId) {
    return db.query("""
        select id, title, body, posted_at, author_name
        from campus_bulletin where event_id=? order by posted_at desc, id desc
        """, (r, row) -> new CampusBulletin(
            r.getLong(1), r.getString(2), r.getString(3), r.getLong(4), r.getString(5)), eventId);
  }

  public void insertBulletin(long eventId, String title, String body, long postedAt, String authorName) {
    db.update("""
        insert into campus_bulletin(event_id, title, body, posted_at, author_name)
        values(?,?,?,?,?)
        """, eventId, title, body, postedAt, authorName);
  }

  // The caller holds the event_state row lock until it saves the new event.
  public String availableSlug(String title) {
    String prefix = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKD)
        .toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    if (prefix.length() > 60) prefix = prefix.substring(0, 60).replaceAll("-$", "");
    if (prefix.isEmpty()) prefix = "event";
    if (Set.of("demo", "new", "events", "login", "logout", "register", "admin", "organiser", "participant", "judge",
        "hackathon", "schedule", "announcements", "teams", "projects", "leaderboard", "certificates",
        "verify", "submission", "error", "account", "files", "oauth2", "api").contains(prefix)) prefix += "-event";
    String slug = prefix;
    for (int n = 2; linkTaken(slug); n++) slug = prefix + "-" + n;
    return slug;
  }

  private boolean linkTaken(String slug) {
    return Boolean.TRUE.equals(db.queryForObject("""
        select exists(select 1 from campus_event where slug=?)
            or exists(select 1 from retired_event_link where slug=?)
            or exists(select 1 from event_state where judged_slug=?)
        """, Boolean.class, slug, slug, slug));
  }

  public void insertEvent(long organiser, String slug, Details d, long createdAt) {
    db.update("""
        insert into campus_event(organiser_id,slug,title,category,description,venue,starts_at,ends_at,created_at)
        values(?,?,?,?,?,?,?,?,?)
        """, organiser, slug, d.title(), d.category(), d.description(), d.venue(), d.startsAt(), d.endsAt(), createdAt);
  }

  public void updateEvent(long id, Details d) {
    db.update("""
        update campus_event set title=?, category=?, description=?, venue=?, starts_at=?, ends_at=?
        where id=?
        """, d.title(), d.category(), d.description(), d.venue(), d.startsAt(), d.endsAt(), id);
  }

  public Homepage homepage(boolean lock) {
    return db.queryForObject("""
        select home_banner,show_feature,show_counts,allow_organisers from event_state where id=1
        """ + lockClause(lock), (r, n) -> new Homepage(r.getString(1), r.getBoolean(2), r.getBoolean(3), r.getBoolean(4)));
  }

  public void homepage(Homepage settings) {
    if (!settings.allowOrganisers())
      db.update("update account set session_version=session_version+1 where role='ORGANISER'");
    db.update("update event_state set home_banner=?,show_feature=?,show_counts=?,allow_organisers=? where id=1",
        settings.banner(), settings.showFeature(), settings.showCounts(), settings.allowOrganisers());
  }

  public boolean publicMedia(String token) {
    return Boolean.TRUE.equals(db.queryForObject("""
        select exists(select 1 from campus_event where published and (banner_token=? or brochure_token=?))
          or exists(select 1 from event_state where judged_slug is not null and (banner_token=? or brochure_token=?))
        """, Boolean.class, token, token, token, token));
  }

  public void media(long event, String banner, String brochure) {
    db.update("update campus_event set banner_token=?, brochure_token=? where id=?", banner, brochure, event);
  }

  public void removeFile(String token) {
    if (token != null && !token.isEmpty())
      db.update("delete from uploaded_file where token=? and scope in ('EVENT_MEDIA','CAMPUS_SUBMISSION')", token);
  }

  public void unpublish(CampusEvent event) {
    db.update("update event_state set home_banner='OFF' where home_banner=?", event.slug());
    db.update("update campus_event set published=false where id=?", event.id());
  }

  public void deleteActivity(long id) {
    db.update("delete from campus_certificate where activity_id=?", id);
    db.update("delete from campus_registration where activity_id=?", id);
    db.update("delete from uploaded_file where activity_id=?", id);
    db.update("delete from campus_activity where id=?", id);
  }

  public void deleteEvent(CampusEvent event) {
    unpublish(event);
    for (var activity : activities(event.id(), null)) deleteActivity(activity.id());
    db.update("delete from campus_bulletin where event_id=?", event.id());
    db.update("insert into retired_event_link(slug) values(?)", event.slug());
    db.update("delete from campus_event where id=?", event.id());
    removeFile(event.banner());
    removeFile(event.brochure());
  }

  public void members(long activity, long participant, List<Member> members) {
    db.update("update campus_registration set members_json=? where activity_id=? and participant_id=?",
        json.writeValueAsString(members), activity, participant);
  }

  public void submit(long activity, long participant, String token, long now) {
    db.update("update campus_registration set submission_token=?, submitted_at=? where activity_id=? and participant_id=?",
        token, now, activity, participant);
  }

  public void publish(long id) {
    db.update("update campus_event set published=true where id=?", id);
  }

  public void insertActivity(long event, ActivityDetails d) {
    db.update("""
        insert into campus_activity(
          title, description, venue, starts_at, ends_at, opens_at, closes_at,
          capacity, question, participation_mode, min_team_size, max_team_size,
          allow_waitlist, approval_mode, allow_edit, form_schema_json, rules_json, event_id)
        values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
        """, d.title(), d.description(), d.venue(), d.startsAt(), d.endsAt(), d.opensAt(),
        d.closesAt(), d.capacity(), d.question(), d.participationMode().name(),
        d.minTeamSize(), d.maxTeamSize(), d.allowWaitlist(), d.approvalMode().name(),
        d.allowEdit(), json.writeValueAsString(d.formFields()), json.writeValueAsString(d.rules()), event);
  }

  public void updateActivity(long id, ActivityDetails d) {
    db.update("""
        update campus_activity
        set title=?, description=?, venue=?, starts_at=?, ends_at=?,
            opens_at=?, closes_at=?, capacity=?, question=?,
            participation_mode=?, min_team_size=?, max_team_size=?,
            allow_waitlist=?, approval_mode=?, allow_edit=?, form_schema_json=?, rules_json=?
        where id=?
        """, d.title(), d.description(), d.venue(), d.startsAt(), d.endsAt(), d.opensAt(),
        d.closesAt(), d.capacity(), d.question(), d.participationMode().name(),
        d.minTeamSize(), d.maxTeamSize(), d.allowWaitlist(), d.approvalMode().name(),
        d.allowEdit(), json.writeValueAsString(d.formFields()), json.writeValueAsString(d.rules()), id);
  }

  public void registrationOpen(long activity, boolean open) {
    db.update("update campus_activity set registration_open=? where id=?", open, activity);
  }

  public void register(
      long activity, long participant, long at, String answer,
      String teamName, List<String> teamMembers, String status, String passCode, String answersJson) {
    db.update("""
        insert into campus_registration(
          activity_id, participant_id, registered_at, answer,
          team_name, team_members_json, status, pass_code, answers_json)
        values(?,?,?,?,?,?,?,?,?)
        """, activity, participant, at, answer,
        teamName == null ? "" : teamName,
        json.writeValueAsString(teamMembers == null ? List.of() : teamMembers),
        status, passCode, answersJson == null ? "{}" : answersJson);
  }

  public void updateRegistration(
      long activity, long participant, String answer,
      String teamName, List<String> teamMembers, String answersJson, long updatedAt) {
    db.update("""
        update campus_registration
        set answer=?, team_name=?, team_members_json=?, answers_json=?, updated_at=?
        where activity_id=? and participant_id=?
        """, answer, teamName == null ? "" : teamName,
        json.writeValueAsString(teamMembers == null ? List.of() : teamMembers),
        answersJson == null ? "{}" : answersJson, updatedAt, activity, participant);
  }

  public int updateStatus(long activity, long participant, String status, String note) {
    return db.update("""
        update campus_registration set status=?, review_note=?
        where activity_id=? and participant_id=?
        """, status, note == null ? "" : note, activity, participant);
  }

  public int updateAward(long activity, long participant, String awardLabel) {
    return db.update("""
        update campus_registration set award_label=?
        where activity_id=? and participant_id=?
        """, awardLabel == null ? "" : awardLabel, activity, participant);
  }

  public Optional<Long> findParticipantByPassCode(long activity, String passCode) {
    return db.queryForList("""
        select participant_id from campus_registration
        where activity_id=? and upper(pass_code)=upper(?)
        """, Long.class, activity, passCode).stream().findFirst();
  }

  public int issueCertificatesForActivity(
      long eventId, String eventTitle, long activityId, String activityTitle, long issuedAt) {
    return db.update("""
        merge into campus_certificate(
          code, event_id, activity_id, participant_id, holder,
          event_title, activity_title, team_name, award_label, issued_at, recipient)
        key(activity_id, participant_id)
        select coalesce(existing.code,
                 concat('CAM-', upper(substring(replace(cast(random_uuid() as varchar), '-', ''), 1, 16)))),
               ?, ?, a.id, a.display_name, ?, ?, coalesce(r.team_name, ''),
               case when coalesce(r.award_label, '') <> '' then r.award_label else 'Participant' end,
               coalesce(existing.issued_at, ?), a.email
        from campus_registration r
        join account a on a.id = r.participant_id
        left join campus_certificate existing
          on existing.activity_id = r.activity_id and existing.participant_id = r.participant_id
        where r.activity_id = ?
          and r.status = 'APPROVED'
          and (r.checked_at is not null or coalesce(r.award_label, '') <> '')
        """, eventId, activityId, eventTitle, activityTitle, issuedAt, activityId);
  }

  public void withdraw(long activity, long participant) {
    db.update("delete from campus_registration where activity_id=? and participant_id=?",
        activity, participant);
    db.update("delete from uploaded_file where activity_id=? and owner_id=?", activity, participant);
  }

  public int attendance(long activity, long participant, Long checkedAt) {
    return db.update("""
        update campus_registration
        set checked_at=case when cast(? as bigint) is null then null else coalesce(checked_at, ?) end
        where activity_id=? and participant_id=?
        """, checkedAt, checkedAt, activity, participant);
  }

  private <T> List<T> parseList(String raw, TypeReference<List<T>> type) {
    if (raw == null || raw.isBlank()) return List.of();
    try {
      List<T> val = json.readValue(raw, type);
      return val == null ? List.of() : List.copyOf(val);
    } catch (JacksonException ex) {
      return List.of();
    }
  }

  private static ParticipationMode parseParticipation(String raw) {
    try {
      return raw == null ? ParticipationMode.INDIVIDUAL : ParticipationMode.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      return ParticipationMode.INDIVIDUAL;
    }
  }

  private static ApprovalMode parseApproval(String raw) {
    try {
      return raw == null ? ApprovalMode.INSTANT : ApprovalMode.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      return ApprovalMode.INSTANT;
    }
  }

  private static String nonNull(String value, String fallback) {
    return value == null ? fallback : value;
  }
}
