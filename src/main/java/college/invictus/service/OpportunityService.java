package college.invictus.service;

import static college.invictus.domain.CampusEvent.*;
import static college.invictus.service.CareerService.*;
import college.invictus.domain.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpportunityService {
  private final JdbcTemplate db;
  private final CareerService career;
  private final Clock clock;
  private final ScreeningService screening;
  private final IntegrationService integrations;
  private final PaymentService payments;

  public OpportunityService(JdbcTemplate db, CareerService career, Clock clock, ScreeningService screening,
      IntegrationService integrations,PaymentService payments) {
    this.db = db;
    this.career = career;
    this.clock = clock;
    this.screening = screening;
    this.integrations=integrations;
    this.payments=payments;
  }

  public static final List<String> KINDS = List.of("Job","Internship","Mentorship","Workshop","Competition","Scholarship");
  public record Posting(String kind, String title, String company, String mode, String location, String reward,
                        String skills, String description, String eligibility, long closesAt, Long startsAt,
                        Integer duration, Integer seats, String meeting, String assessment, boolean blind,
                        ScreeningService.Exam exam, Integer fee, String codingTask) {}
  public record Listing(long id, String kind, String title, String company, String mode, String location, String reward,
                        String skills, String description, String eligibility, long closesAt, Long startsAt,
                        Integer duration, Integer seats, String assessment, boolean blind, long createdAt,
                        boolean closed, int booked, boolean managed, int fee, String codingTask) {}
  public record Application(long id, long listing, String name, String email, String pitch, String link,
                            String skills, String proofs, String stage, String note, long sentAt, long updatedAt,
                            String meeting) {}
  public record CalendarItem(String title, long start, Long end, String href) {}

  private static boolean session(String kind) {
    return kind.equals("Mentorship") || kind.equals("Workshop");
  }

  @Transactional
  public long publish(Organiser actor, Posting p) {
    require(p.kind()!=null && KINDS.contains(p.kind()),"Choose an opportunity type.");
    require(p.mode()!=null && List.of("Remote","On site","Hybrid").contains(p.mode()),"Choose a work mode.");
    long now = clock.millis();
    require(p.closesAt()>now && p.closesAt()-now<=5L*366*86400000,"Choose a future deadline within five years.");
    boolean session = session(p.kind());
    int fee=p.fee()==null?0:p.fee();
    require(fee==0 || (session && fee>=50 && fee<=50000 && !payments.mode().equals("Off")
        && p.closesAt()>=now+33*60000L),"Paid sessions require checkout, ₹50–50,000 and at least 33 minutes of intake.");
    String task=optionalLine(p.codingTask(),"Coding challenge",32);
    require(task.isEmpty() || CodeLabService.tasks().stream().anyMatch(t->t.key().equals(task)),"Unknown coding task.");
    if (session) {
      require(p.startsAt()!=null && p.startsAt()>=p.closesAt() && p.startsAt()-now<=5L*366*86400000,
          "Schedule the session at or after its booking deadline, within five years.");
      require(p.duration()!=null && p.duration()>=10 && p.duration()<=480,"Use a session length of 10–480 minutes.");
      require(p.seats()!=null && p.seats()>0 && p.seats()<=10000,"Choose a capacity of 1–10,000 seats.");
    }
    String meeting = session ? link(p.meeting()) : "";
    require(!session || p.mode().equals("On site") || !meeting.isEmpty(),"Enter the private HTTPS session link.");
    String track = optionalLine(p.assessment(),"Assessment",32);
    if (!track.isEmpty()) Practice.lesson(track);
    String location = p.mode().equals("Remote") ? "" : line(p.location(),"Location",100);
    career.lock(actor.id());
    if (session && p.kind().equals("Mentorship")) {
      require(db.queryForObject("""
          select count(*) from opportunity where owner_id=? and kind='Mentorship'
            and starts_at < ? and starts_at + duration_minutes*60000 > ?
            and (not closed or exists(select 1 from candidacy c where c.opportunity_id=opportunity.id and stage in ('Booked','Payment pending')))
          """,Integer.class,actor.id(),p.startsAt()+p.duration()*60000L,p.startsAt())==0,
          "You already host a mentoring session at this time.");
    }
    long id = db.queryForObject("""
        select id from final table (insert into opportunity(owner_id,kind,title,company,mode,location,reward,
          skills,description,eligibility,closes_at,starts_at,duration_minutes,seats,meeting,assessment,blind,created_at)
          values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?))
        """,Long.class,actor.id(),p.kind(),line(p.title(),"Title",100),line(p.company(),"Organisation",100),p.mode(),
        location,optionalLine(p.reward(),"Reward",100),line(p.skills(),"Skills",240),Rules.text(p.description(),"Description",4000),
        line(p.eligibility(),"Eligibility",240),p.closesAt(),session?p.startsAt():null,session?p.duration():null,
        session?p.seats():null,meeting,track,!session && p.blind(),now);
    screening.create(id,p.exam());
    db.update("update opportunity set fee_inr=?,coding_task=? where id=?",fee,task,id);
    integrations.record("listing.published",id,null,"Open");
    String context = String.join(" ",p.title(),p.company(),p.kind(),p.skills(),location,p.mode()).toLowerCase(Locale.ROOT);
    db.update("""
        insert into career_notice(member_id,body,destination,created_at)
        select distinct c.member_id,?,?,? from career_alert c join account a on a.id=c.member_id
        where a.enabled and locate(c.keyword,?)>0
        ""","New match · "+p.title().strip()+" at "+p.company().strip(),"/explore/item/job-"+id,now,context);
    return id;
  }

  private boolean manages(Account actor, long owner) {
    return actor instanceof Admin || (actor instanceof Organiser && actor.id()==owner);
  }

  public List<Listing> catalogue(Account viewer) {
    return db.query("""
        select o.*,(select count(*) from candidacy c where c.opportunity_id=o.id and stage in ('Booked','Payment pending')) booked
        from opportunity o order by o.created_at desc,o.id desc
        """,(r,i) -> new Listing(r.getLong("id"),r.getString("kind"),r.getString("title"),r.getString("company"),
        r.getString("mode"),r.getString("location"),r.getString("reward"),r.getString("skills"),r.getString("description"),
        r.getString("eligibility"),r.getLong("closes_at"),r.getObject("starts_at",Long.class),
        r.getObject("duration_minutes",Integer.class),r.getObject("seats",Integer.class),r.getString("assessment"),
        r.getBoolean("blind"),r.getLong("created_at"),r.getBoolean("closed"),r.getInt("booked"),
        manages(viewer,r.getLong("owner_id")),r.getInt("fee_inr"),r.getString("coding_task")));
  }

  private record Locked(long owner, String kind, String title, boolean closed, long deadline, long start,
                        int minutes, int seats, String assessment,int fee,String codingTask) {}

  private Locked locked(long id, Organiser host) {
    var row = db.query("select * from opportunity where id=? for update",
        (r,i) -> new Locked(r.getLong("owner_id"),r.getString("kind"),r.getString("title"),r.getBoolean("closed"),
            r.getLong("closes_at"),r.getLong("starts_at"),r.getInt("duration_minutes"),r.getInt("seats"),
            r.getString("assessment"),r.getInt("fee_inr"),r.getString("coding_task")),id).stream().findFirst()
        .orElseThrow(() -> new EventRuleException("This opportunity is unavailable."));
    require(host==null || manages(host,row.owner()),"You can only manage your own opportunities.");
    return row;
  }

  @Transactional
  public void setClosed(Organiser host, long listing, boolean closed) {
    var item = locked(listing,host);
    require(closed || item.deadline()>clock.millis(),"The deadline has passed.");
    db.update("update opportunity set closed=? where id=?",closed,listing);
    if(item.closed()!=closed) integrations.record("listing.updated",listing,null,closed?"Closed":"Open");
  }

  @Transactional
  public void invite(Organiser host, long listing, long member) {
    career.lock(member);
    var item = locked(listing,host);
    require(!item.closed() && item.deadline()>clock.millis(),"Intake is closed.");
    require(Boolean.TRUE.equals(db.queryForObject(
        "select exists(select 1 from career_profile where member_id=? and discoverable)",Boolean.class,member)),
        "Only public profiles can receive an invitation.");
    require(db.queryForObject("select count(*) from talent_invite where listing_id=? and member_id=?",
        Integer.class,listing,member)==0,"An invitation has already been sent.");
    db.update("insert into talent_invite values(?,?)",listing,member);
    career.notifyMember(member,host.name()+" invited you to respond · "+item.title(),"/explore/item/job-"+listing);
  }

  public List<CalendarItem> agenda(long id) {
    return db.query("""
        select a.title,a.starts_at,a.ends_at,'/events/'||e.slug||'/activities/'||a.id
        from campus_registration r join campus_activity a on r.activity_id=a.id
        join campus_event e on a.event_id=e.id where r.participant_id=? and r.status='APPROVED'
        union all
        select o.title,o.starts_at,o.starts_at + o.duration_minutes*60000,'/explore/item/job-'||o.id
        from candidacy c join opportunity o on o.id=c.opportunity_id
        where c.member_id=? and c.stage in ('Booked','Payment pending') order by 2
        """,(r,i) -> new CalendarItem(r.getString(1),r.getLong(2),r.getObject(3,Long.class),r.getString(4)),id,id);
  }

  @Transactional
  public String apply(Participant actor, long listing, String pitch, String url) {
    career.lock(actor.id());
    var item = locked(listing,null);
    long now = clock.millis();
    require(!item.closed() && now<item.deadline(),"This opportunity has closed.");
    var profile = career.profile(actor.id());
    require(item.assessment().isEmpty() || profile.badges().contains(item.assessment()),
        "Complete the required practice track with full marks first.");
    boolean booking = session(item.kind());
    var previous = db.queryForList("select stage from candidacy where member_id=? and opportunity_id=?",
        String.class,actor.id(),listing);
    require(previous.isEmpty() || (booking && Set.of("Cancelled","Payment expired").contains(previous.getFirst())),"You have already responded.");
    if (booking) {
      require(db.queryForObject("select count(*) from candidacy where opportunity_id=? and stage in ('Booked','Payment pending')",
          Integer.class,listing)<item.seats(),"This session is fully booked.");
      for (var event : agenda(actor.id())) {
        long end = event.end()==null ? event.start()+1 : event.end();
        require(item.start()>=end || item.start()+item.minutes()*60000L<=event.start(),
            "This overlaps your booking for "+event.title()+".");
      }
    }
    String stage = item.fee()>0?"Payment pending":booking ? "Booked" : "Applied";
    String proofs = profile.badges().stream().map(k -> Practice.lesson(k).skill()).collect(Collectors.joining(", "));
    if(!item.codingTask().isEmpty()) {
      require(db.queryForObject("select count(*) from coding_solution where member_id=? and task=? and solved",
          Integer.class,actor.id(),item.codingTask())==1,"Solve the coding challenge first.");
      proofs+=(proofs.isEmpty()?"":" · ")+"JavaScript / "+item.codingTask();
    }
    var test = screening.state(listing,actor.id());
    if (test!=null) {
      require(test.score()!=null && test.score()>=test.passMark(),"Pass the timed assessment before responding.");
      proofs = (proofs.isEmpty()?"":proofs+" · ")+"Screening "+test.score()+"/"+test.count();
    }
    db.update("""
        merge into candidacy(opportunity_id,member_id,pitch,work_link,skills,proofs,stage,note,sent_at,updated_at)
        key(opportunity_id,member_id) values(?,?,?,?,?,?,?,'',?,?)
        """,listing,actor.id(),booking ? optional(pitch,"Question",2000) : Rules.text(pitch,"Pitch",2000),
        booking ? "" : item.kind().equals("Competition") ? Rules.projectLink(url) : link(url),
        profile.skills(),proofs,stage,now,now);
    long app=db.queryForObject("select id from candidacy where opportunity_id=? and member_id=?",Long.class,listing,actor.id());
    String checkout=item.fee()>0?payments.reserve(actor.id(),listing,item.fee(),item.title(),item.deadline()):"";
    integrations.record("response.created",listing,app,stage);
    if(item.fee()==0)career.notifyMember(item.owner(),(booking ? "New booking for " : "New application for ")+item.title(),"/explore/studio/"+listing);
    return checkout;
  }

  private static Application application(ResultSet r, boolean host) throws SQLException {
    String stage = r.getString("stage");
    boolean blind = host && r.getBoolean("blind") && Set.of("Applied","Declined").contains(stage);
    boolean hidden = host && Set.of("Withdrawn","Cancelled").contains(stage);
    return new Application(r.getLong("id"),r.getLong("opportunity_id"),
        hidden || blind ? "Candidate #"+r.getLong("id") : r.getString("display_name"),
        hidden || blind ? "" : r.getString("email"),hidden ? "" : r.getString("pitch"),
        hidden || blind ? "" : r.getString("work_link"),hidden ? "" : r.getString("skills"),
        hidden ? "" : r.getString("proofs"),stage,r.getString("note"),r.getLong("sent_at"),r.getLong("updated_at"),
        stage.equals("Booked") ? r.getString("meeting") : "");
  }

  private static final String APPLICATIONS = """
      select c.*,a.display_name,a.email,o.blind,o.meeting from candidacy c
      join opportunity o on o.id=c.opportunity_id join account a on a.id=c.member_id
      """;

  public List<Application> mine(Participant actor) {
    return db.query(APPLICATIONS+" where c.member_id=? order by c.updated_at desc",(r,i) -> application(r,false),actor.id());
  }

  public List<Application> pipeline(Organiser actor, long listing) {
    return db.query(APPLICATIONS+" where o.id=? and (o.owner_id=? or ?) order by c.sent_at desc",
        (r,i) -> application(r,true),listing,actor.id(),actor instanceof Admin);
  }

  private static final Map<String,Set<String>> HOST = Map.of(
      "Applied", Set.of("Shortlisted","Declined"),
      "Shortlisted", Set.of("Interview","Offered","Declined"),
      "Interview", Set.of("Offered","Declined"),
      "Booked", Set.of("Cancelled by host"));
  private static final Map<String,Set<String>> MEMBER = Map.of(
      "Applied", Set.of("Withdrawn"), "Shortlisted", Set.of("Withdrawn"), "Interview", Set.of("Withdrawn"),
      "Offered", Set.of("Accepted","Turned down"), "Booked", Set.of("Cancelled"));

  @Transactional
  public void decide(Account actor, long listing, long id, String expected, String next, String note) {
    boolean host = actor instanceof Organiser;
    var item = locked(listing,host ? (Organiser)actor : null);
    var member = db.queryForList("select member_id from candidacy where id=? and opportunity_id=? and stage=?",
        Long.class,id,listing,expected);
    require(!member.isEmpty(),"This response has changed. Refresh the page.");
    require(host || (actor instanceof Participant && actor.id()==member.getFirst()),"This is not your application.");
    require((host ? HOST : MEMBER).getOrDefault(expected,Set.of()).contains(next),"That change is unavailable.");
    if (expected.equals("Booked")) require(clock.millis()<item.start(),"This session has already started.");
    if (host && Set.of("Interview","Offered","Cancelled by host").contains(next))
      Rules.text(note,"Instructions for the participant",1000);
    if (host) db.update("update candidacy set stage=?,note=?,updated_at=? where id=?",
        next,optional(note,"Message",1000),clock.millis(),id);
    else db.update("update candidacy set stage=?,updated_at=? where id=?",next,clock.millis(),id);
    if(expected.equals("Booked") && item.fee()>0)payments.queueRefund(listing,member.getFirst());
    integrations.record("response.updated",listing,id,next);
    career.notifyMember(host ? member.getFirst() : item.owner(),item.title()+" · "+next,
        host ? "/explore/item/job-"+listing : "/explore/studio/"+listing);
  }
}
