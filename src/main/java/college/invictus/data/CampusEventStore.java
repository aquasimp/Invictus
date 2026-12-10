package college.invictus.data;

import college.invictus.domain.CampusEvent;
import college.invictus.domain.CampusEvent.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CampusEventStore {
  private static final String ACTIVITIES = """
      select a.*,
             (select count(*) from campus_registration r where r.activity_id=a.id) registered,
             (select count(*) from campus_registration r where r.activity_id=a.id
              and r.checked_at is not null) checked_in,
             mine.registered_at joined_at, mine.checked_at
      from campus_activity a
      left join campus_registration mine on mine.activity_id=a.id and mine.participant_id=?
      where a.event_id=?
      """;

  private final JdbcTemplate db;

  public CampusEventStore(JdbcTemplate db) {
    this.db = db;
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

  private String lockClause(boolean lock) {
    return lock ? " for update" : "";
  }

  private CampusEvent event(ResultSet r, int row) throws SQLException {
    return new CampusEvent(r.getLong("id"), r.getString("slug"), new Details(
        r.getString("title"), r.getString("category"), r.getString("description"),
        r.getString("venue"), r.getLong("starts_at"), r.getObject("ends_at", Long.class)),
        r.getBoolean("published"));
  }

  public List<Activity> activities(long event, Long participant) {
    return db.query(ACTIVITIES + " order by a.starts_at, a.id", this::activity, participant, event);
  }

  public Optional<Activity> activity(long event, long activity, Long participant) {
    return db.query(ACTIVITIES + " and a.id=?", this::activity, participant, event, activity)
        .stream().findFirst();
  }

  private Activity activity(ResultSet r, int row) throws SQLException {
    var details = new ActivityDetails(
        r.getString("title"), r.getString("description"), r.getString("venue"),
        r.getLong("starts_at"), r.getObject("ends_at", Long.class),
        r.getObject("opens_at", Long.class), r.getObject("closes_at", Long.class),
        r.getObject("capacity", Integer.class), r.getString("question"));
    return new Activity(r.getLong("id"), details, r.getBoolean("registration_open"),
        r.getInt("registered"), r.getInt("checked_in"), r.getObject("joined_at", Long.class),
        r.getObject("checked_at", Long.class));
  }

  public List<RosterEntry> roster(long activity) {
    return db.query("""
        select p.id, p.display_name, p.email, r.answer, r.registered_at, r.checked_at
        from campus_registration r join account p on p.id=r.participant_id
        where r.activity_id=? order by p.display_name, p.id
        """, (r, row) -> new RosterEntry(
            r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getLong(5),
            r.getObject(6, Long.class)), activity);
  }

  public List<Signup> signups(long participant) {
    return db.query("""
        select e.slug, e.title, a.title, a.starts_at, r.checked_at
        from campus_registration r join campus_activity a on a.id=r.activity_id
        join campus_event e on e.id=a.event_id where r.participant_id=?
        order by a.starts_at, a.id
        """, (r, row) -> new Signup(
            r.getString(1), r.getString(2), r.getString(3), r.getLong(4),
            r.getObject(5, Long.class)), participant);
  }

  public void insertEvent(long organiser, String slug, Details d) {
    db.update("""
        insert into campus_event(organiser_id,slug,title,category,description,venue,starts_at,ends_at)
        values(?,?,?,?,?,?,?,?)
        """, organiser, slug, d.title(), d.category(), d.description(), d.venue(), d.startsAt(), d.endsAt());
  }

  public void updateEvent(long id, Details d) {
    db.update("""
        update campus_event set title=?, category=?, description=?, venue=?, starts_at=?, ends_at=?
        where id=?
        """, d.title(), d.category(), d.description(), d.venue(), d.startsAt(), d.endsAt(), id);
  }

  public void publish(long id) {
    db.update("update campus_event set published=true where id=?", id);
  }

  public void insertActivity(long event, ActivityDetails d) {
    db.update("""
        insert into campus_activity(title,description,venue,starts_at,ends_at,opens_at,closes_at,
                                    capacity,question,event_id)
        values(?,?,?,?,?,?,?,?,?,?)
        """, d.title(), d.description(), d.venue(), d.startsAt(), d.endsAt(), d.opensAt(),
        d.closesAt(), d.capacity(), d.question(), event);
  }

  public void updateActivity(long id, ActivityDetails d) {
    db.update("""
        update campus_activity set title=?, description=?, venue=?, starts_at=?, ends_at=?,
               opens_at=?, closes_at=?, capacity=?, question=? where id=?
        """, d.title(), d.description(), d.venue(), d.startsAt(), d.endsAt(), d.opensAt(),
        d.closesAt(), d.capacity(), d.question(), id);
  }

  public void registrationOpen(long activity, boolean open) {
    db.update("update campus_activity set registration_open=? where id=?", open, activity);
  }

  public void register(long activity, long participant, long at, String answer) {
    db.update("""
        insert into campus_registration(activity_id,participant_id,registered_at,answer)
        values(?,?,?,?)
        """, activity, participant, at, answer);
  }

  public void withdraw(long activity, long participant) {
    db.update("delete from campus_registration where activity_id=? and participant_id=?",
        activity, participant);
  }

  public int attendance(long activity, long participant, Long checkedAt) {
    return db.update("""
        update campus_registration
        set checked_at=case when cast(? as bigint) is null then null else coalesce(checked_at, ?) end
        where activity_id=? and participant_id=?
        """, checkedAt, checkedAt, activity, participant);
  }
}
