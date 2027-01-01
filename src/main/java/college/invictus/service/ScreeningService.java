package college.invictus.service;

import static college.invictus.service.CareerService.require;
import static college.invictus.domain.CampusEvent.line;
import college.invictus.domain.*;
import java.time.Clock;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScreeningService {
  private final JdbcTemplate db;
  private final Clock clock;

  public ScreeningService(JdbcTemplate db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  public record Question(String prompt, List<String> options, Integer correct) {}
  public record Exam(int minutes, int passMark, List<Question> questions, Boolean monitored) {}
  public record State(int minutes, int passMark, int count, Long expires, Integer score,
                      long serverTime, List<Practice.Question> questions,boolean monitored) {}

  // Created atomically with the opportunity and frozen once published.
  void create(long listing, Exam exam) {
    if (exam==null) return;
    require(exam.minutes()>=1 && exam.minutes()<=60,"Set the assessment duration to 1–60 minutes.");
    require(exam.questions()!=null && exam.questions().size()<=12 && exam.passMark()>=1
        && exam.passMark()<=exam.questions().size(),"Add 1–12 questions and a valid pass mark.");
    db.update("insert into screening_round(listing_id,minutes,pass_mark,monitored) values(?,?,?,?)",
        listing,exam.minutes(),exam.passMark(),Boolean.TRUE.equals(exam.monitored()));
    int pos = 0;
    for (var q : exam.questions()) {
      require(q!=null && q.correct()!=null && q.correct()>=0 && q.correct()<3
          && q.options()!=null && q.options().size()==3,"Choose the correct option for every question.");
      var options = q.options().stream().map(o -> line(o,"Option",180)).toList();
      require(options.stream().distinct().count()==3,"Each question needs three different options.");
      db.update("insert into screening_question values(?,?,?,?,?,?,?)",listing,pos++,
          Rules.text(q.prompt(),"Prompt",500),options.get(0),options.get(1),options.get(2),q.correct());
    }
  }

  public State state(long listing, long actor) {
    long now = clock.millis();
    var info = db.query("""
        select s.minutes,s.pass_mark,(select count(*) from screening_question q where q.listing_id=s.listing_id),
          a.expires_at,a.score,s.monitored from screening_round s
        left join screening_attempt a on s.listing_id=a.listing_id and a.member_id=?
        where s.listing_id=?
        """,(r,i) -> new State(r.getInt(1),r.getInt(2),r.getInt(3),r.getObject(4,Long.class),
        r.getObject(5,Integer.class),now,List.of(),r.getBoolean(6)),actor,listing).stream().findFirst().orElse(null);
    if (info==null || info.expires()==null || info.expires()<=now || info.score()!=null) return info;
    var prompts = db.query("""
        select prompt,option_a,option_b,option_c from screening_question where listing_id=? order by position_no
        """,(r,i) -> new Practice.Question(r.getString(1),List.of(r.getString(2),r.getString(3),r.getString(4))),listing);
    return new State(info.minutes(),info.passMark(),info.count(),info.expires(),null,now,prompts,info.monitored());
  }

  private long lock(long listing) {
    var end = db.queryForList("select closes_at from opportunity where id=? and not closed for update",
        Long.class,listing);
    require(!end.isEmpty() && end.getFirst()>clock.millis(),"The opportunity is closed.");
    return end.getFirst();
  }

  @Transactional
  public void start(Participant actor, long listing) {
    start(actor,listing,false);
  }

  @Transactional
  public void start(Participant actor, long listing,boolean consent) {
    long end = lock(listing);
    var info = state(listing,actor.id());
    require(info!=null && info.expires()==null,"A new attempt is unavailable.");
    require(!info.monitored() || consent,"Review the monitoring disclosure and consent before starting.");
    Long now=info.monitored()?clock.millis():null;
    db.update("insert into screening_attempt(listing_id,member_id,expires_at,consent_at,last_ping) values(?,?,?,?,?)",
        listing,actor.id(),Math.min(end,clock.millis()+info.minutes()*60000L),now,now);
  }

  public void signal(Participant actor,long listing,String kind) {
    require(List.of("hidden","paste","heartbeat").contains(kind),"Unknown activity signal.");
    long now=clock.millis();
    db.update("""
        update screening_attempt set interruptions=least(999,interruptions+?),pastes=least(999,pastes+?),
          gaps=least(999,gaps+case when last_ping<? then 1 else 0 end),last_ping=?
        where listing_id=? and member_id=? and consent_at is not null and submitted_at is null and expires_at>?
        """,kind.equals("hidden")?1:0,kind.equals("paste")?1:0,now-45000,now,listing,actor.id(),now);
  }

  public record Report(long application,long consent,int interruptions,int pastes,int gaps,String note,Long reviewed) {}
  public List<Report> reports(Organiser host,long listing) {
    return db.query("""
        select c.id,s.consent_at,s.interruptions,s.pastes,s.gaps,s.review_note,s.reviewed_at
        from screening_attempt s join opportunity o on o.id=s.listing_id
        join candidacy c on c.opportunity_id=s.listing_id and c.member_id=s.member_id
        where o.id=? and (o.owner_id=? or ?) and s.consent_at is not null and s.submitted_at is not null
        and c.stage not in ('Withdrawn','Cancelled','Payment expired')
        """,(r,i)->new Report(r.getLong(1),r.getLong(2),r.getInt(3),r.getInt(4),r.getInt(5),
        r.getString(6),r.getObject(7,Long.class)),listing,host.id(),host instanceof Admin);
  }

  @Transactional
  public void review(Organiser host,long listing,long application,String note) {
    require(reports(host,listing).stream().anyMatch(r->r.application()==application),"No report available.");
    db.update("""
        update screening_attempt set review_note=?,reviewed_at=? where listing_id=? and member_id=
          (select member_id from candidacy where id=? and opportunity_id=?)
        """,Rules.text(note,"Review note",400),clock.millis(),listing,application,listing);
  }

  @Transactional
  public void finish(Participant actor, long listing, List<Integer> choices) {
    lock(listing);
    var info = state(listing,actor.id());
    require(info!=null && info.score()==null && info.expires()!=null && info.expires()>clock.millis(),
        "No active attempt. The timer may have expired.");
    var key = db.queryForList("select correct from screening_question where listing_id=? order by position_no",
        Integer.class,listing);
    require(choices.size()==key.size() && choices.stream().allMatch(v -> v!=null && v>=0 && v<3),
        "Answer every question before submitting.");
    int score=0;
    for (int i=0;i<key.size();i++) if (key.get(i).equals(choices.get(i))) score++;
    long now=clock.millis();
    require(now<info.expires(),"Time has expired.");
    if(info.monitored())signal(actor,listing,"heartbeat");
    db.update("update screening_attempt set score=?,submitted_at=? where listing_id=? and member_id=?",
        score,now,listing,actor.id());
  }
}
