package college.invictus.service;

import static college.invictus.domain.CampusEvent.*;
import college.invictus.domain.*;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CareerService {
  private final JdbcTemplate db;
  private final Clock clock;

  public CareerService(JdbcTemplate db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  public record Profile(long id, String name, String headline, String skills, String seeking, String about,
                        String portfolio, boolean discoverable, List<String> badges) {}
  public record Score(String track, int best, int attempts, long lastAt) {}
  public record Entry(long id, long author, String name, String brief, String title, String summary,
                      String link, boolean shared, int votes, boolean voted) {}
  public record Notice(long id, String body, String destination, long createdAt, boolean seen) {}
  public record Connection(long id, long other, String name, boolean incoming, String state, String intro) {}
  public record Message(long id, long connection, boolean mine, String body, long sentAt) {}
  public record Bio(String headline, String skills, String seeking, String about, String portfolio, boolean discoverable) {}
  public record Submission(String brief, String title, String summary, String link, boolean shared) {}

  static String optional(String input, String label, int max) {
    return input == null || input.isBlank() ? "" : Rules.text(input, label, max);
  }

  static String link(String input) {
    return input == null || input.isBlank() ? "" : Rules.projectLink(input);
  }

  static void require(boolean valid, String message) {
    if (!valid) throw new EventRuleException(message);
  }

  void notifyMember(long member, String text, String url) {
    db.update("insert into career_notice(member_id,body,destination,created_at) values(?,?,?,?)",
        member, text, url, clock.millis());
  }

  public List<Notice> inbox(long id) {
    return db.query("""
        select * from career_notice where member_id=? order by id desc limit 40
        """, (r,i) -> new Notice(r.getLong("id"),r.getString("body"),r.getString("destination"),
        r.getLong("created_at"),r.getBoolean("seen")), id);
  }

  public void read(Account actor, long through) {
    db.update("update career_notice set seen=true where member_id=? and id<=?", actor.id(),through);
  }

  void lock(long id) {
    require(!db.queryForList("select id from account where enabled and id=? for update",Long.class,id).isEmpty(),
        "This account is unavailable.");
  }

  public List<String> saved(long id) {
    return db.queryForList("select item_key from career_save where member_id=?",String.class,id);
  }

  public List<String> alerts(long id) {
    return db.queryForList("select keyword from career_alert where member_id=? order by keyword",String.class,id);
  }

  @Transactional
  public void alert(Participant actor, String phrase, boolean add) {
    lock(actor.id());
    String keyword = line(phrase,"Alert keyword",60).toLowerCase(Locale.ROOT);
    if (add) {
      require(alerts(actor.id()).size()<12,"Remove an alert before adding more than twelve.");
      db.update("merge into career_alert(member_id,keyword) key(member_id,keyword) values(?,?)",actor.id(),keyword);
    } else db.update("delete from career_alert where member_id=? and keyword=?",actor.id(),keyword);
  }

  @Transactional
  public void save(Account actor, String key, boolean save) {
    require(key.matches("(job|campus|hack|lab|brief)-[a-z0-9-]{1,80}"),"Choose an item from Explore.");
    if (save) db.update("merge into career_save(member_id,item_key) key(member_id,item_key) values(?,?)",actor.id(),key);
    else db.update("delete from career_save where member_id=? and item_key=?",actor.id(),key);
  }

  public List<Score> scores(long id) {
    return db.query("select * from practice_result where member_id=? order by last_at desc",
        (r,i) -> new Score(r.getString("track"),r.getInt("best"),r.getInt("attempts"),r.getLong("last_at")),id);
  }

  @Transactional
  public Practice.Result submit(Participant actor, String track, List<Integer> choices) {
    var result = Practice.grade(track,choices);
    lock(actor.id());
    int updated = db.update("""
        update practice_result set best=greatest(best,?), attempts=attempts+1,last_at=?
        where member_id=? and track=?
        """,result.score(),clock.millis(),actor.id(),track);
    if (updated == 0) db.update("insert into practice_result values(?,?,?,1,?)",actor.id(),track,result.score(),clock.millis());
    return result;
  }

  @Transactional
  public void update(Participant actor, Bio bio) {
    lock(actor.id());
    db.update("""
        merge into career_profile(member_id,headline,skills,seeking,about,portfolio,discoverable)
        key(member_id) values(?,?,?,?,?,?,?)
        """, actor.id(),line(bio.headline(),"Headline",120),line(bio.skills(),"Skills",240),
        optionalLine(bio.seeking(),"Looking for",160),optional(bio.about(),"Bio",1200),link(bio.portfolio()),bio.discoverable());
    if (!bio.discoverable()) {
      db.update("update project_entry set shared=false where member_id=?",actor.id());
      db.update("delete from collaboration where (sender=? or recipient=?) and state='Pending'",actor.id(),actor.id());
    }
  }

  // Profile visibility never opts someone into sharing contact details or event form answers.
  private List<Profile> profiles(long member, boolean directory) {
    return db.query("""
        select a.id,a.display_name,p.headline,coalesce(p.skills,a.skills) skill_list,p.seeking,p.about,p.portfolio,
          p.discoverable,(select listagg(track, ',') within group (order by track) from practice_result t
                          where t.member_id=a.id and best=3) mastered
        from account a left join career_profile p on p.member_id=a.id
        where a.enabled and a.role='PARTICIPANT' and
        """ + (directory ? "p.discoverable and a.id<>? order by a.id desc" : "a.id=?"),
        (r,i) -> new Profile(r.getLong("id"),r.getString("display_name"),r.getString("headline"),
            r.getString("skill_list"),r.getString("seeking"),r.getString("about"),r.getString("portfolio"),
            r.getBoolean("discoverable"),r.getString("mastered")==null ? List.of() : List.of(r.getString("mastered").split(","))),member);
  }

  public Profile profile(long id) {
    return profiles(id,false).getFirst();
  }

  public List<Profile> people(long id) {
    return profiles(id,true);
  }

  public List<Entry> entries(long viewer) {
    return db.query("""
        select e.*,a.display_name,
          (select count(*) from project_vote v where v.entry_id=e.id) votes,
          exists(select 1 from project_vote v where v.entry_id=e.id and v.member_id=?) voted
        from project_entry e join account a on a.id=e.member_id left join career_profile p on p.member_id=a.id
        where a.enabled and (e.member_id=? or (e.shared and p.discoverable)) order by votes desc,e.updated_at desc
        """, (r,i) -> new Entry(r.getLong("id"),r.getLong("member_id"),r.getString("display_name"),r.getString("brief"),
        r.getString("title"),r.getString("summary"),r.getString("work_link"),r.getBoolean("shared"),
        r.getInt("votes"),r.getBoolean("voted")),viewer,viewer);
  }

  @Transactional
  public void submitEntry(Participant actor, Submission entry) {
    require(Practice.BRIEFS.stream().anyMatch(b -> b.key().equals(entry.brief())),"Choose an existing brief.");
    lock(actor.id());
    require(!entry.shared() || profile(actor.id()).discoverable(),"Enable your public profile before sharing work.");
    String title = line(entry.title(),"Project title",100);
    String summary = Rules.text(entry.summary(),"Project summary",1200);
    String url = Rules.projectLink(entry.link());
    // Votes belong to the exact work people endorsed.
    db.update("""
        delete from project_vote where entry_id in (select id from project_entry where member_id=? and brief=?
          and (title<>? or summary<>? or work_link<>?))
        """,actor.id(),entry.brief(),title,summary,url);
    db.update("""
        merge into project_entry(brief,member_id,title,summary,work_link,shared,updated_at)
        key(member_id,brief) values (?,?,?,?,?,?,?)
        """,entry.brief(),actor.id(),title,summary,url,entry.shared(),clock.millis());
  }

  @Transactional
  public void vote(Participant actor, long id, boolean add) {
    var authors = db.queryForList("""
        select member_id from project_entry where id=? and shared and member_id<>?
        and exists(select 1 from account a where a.id=project_entry.member_id and a.enabled) for update
        """,Long.class,id,actor.id());
    require(!authors.isEmpty(),"Choose a shared project by another participant.");
    if (add) db.update("merge into project_vote(entry_id,member_id) key(entry_id,member_id) values(?,?)",id,actor.id());
    else db.update("delete from project_vote where entry_id=? and member_id=?",id,actor.id());
  }

  public List<Connection> connections(long id) {
    return db.query("""
        select c.*,a.id peer,a.display_name from collaboration c
        join account a on a.id=case when c.sender=? then c.recipient else c.sender end
        where (c.sender=? or c.recipient=?) and a.enabled order by updated_at desc
        """,(r,i) -> new Connection(r.getLong("id"),r.getLong("peer"),r.getString("display_name"),
        r.getLong("recipient")==id,r.getString("state"),r.getString("intro")),id,id,id);
  }

  public List<Message> messages(long id, long connection) {
    return db.query("""
        select m.* from collaboration_message m join collaboration c on c.id=m.connection_id
        where c.id=? and (c.sender=? or c.recipient=?) and c.state='Connected'
        and exists(select 1 from account a where a.id=c.sender and a.enabled)
        and exists(select 1 from account a where a.id=c.recipient and a.enabled)
        order by m.id desc limit 100
        """, (r,i) -> new Message(r.getLong("id"),connection,r.getLong("author_id")==id,r.getString("body"),
        r.getLong("sent_at")),connection,id,id);
  }

  @Transactional
  public void invite(Participant actor, long peer, String intro) {
    long id = actor.id();
    require(peer!=id,"Choose another participant.");
    lock(Math.min(peer,id));
    lock(Math.max(peer,id));
    require(db.queryForObject("select count(*) from career_profile where member_id in (?,?) and discoverable",
        Integer.class,id,peer)==2,"Both profiles must be public to start a conversation.");
    require(db.queryForObject("""
        select count(*) from collaboration where (sender=? and recipient=?) or (sender=? and recipient=?)
        """,Integer.class,id,peer,peer,id)==0,"You already have a request or conversation with this person.");
    db.update("insert into collaboration(sender,recipient,state,intro,updated_at) values(?,?,'Pending',?,?)",
        id,peer,Rules.text(intro,"Introduction",500),clock.millis());
    notifyMember(peer,actor.name()+" wants to team up.","/explore/inbox");
  }

  @Transactional
  public void respond(Participant actor, long connection, String action, String text) {
    long id = actor.id();
    var pair = db.query("""
        select * from collaboration where id=? and (sender=? or recipient=?) for update
        """,(r,i) -> new Connection(connection,r.getLong("sender")==id ? r.getLong("recipient") : r.getLong("sender"),
            "",r.getLong("recipient")==id,r.getString("state"),""),connection,id,id);
    require(!pair.isEmpty(),"Conversation unavailable.");
    var c = pair.getFirst();
    boolean pending = c.state().equals("Pending");
    boolean connected = c.state().equals("Connected");
    if (pending && !c.incoming() && action.equals("Cancel")) {
      db.update("delete from collaboration where id=?",connection);
      return;
    }
    String next;
    if (action.equals("Accept") && pending && c.incoming()) {
      next = "Connected";
      notifyMember(c.other(),actor.name()+" accepted your request.","/explore/chat/"+connection);
    } else if (action.equals("Close") && (connected || (pending && c.incoming()))) {
      next = "Closed";
    } else if (action.equals("Message") && connected) {
      require(db.queryForObject("select enabled from account where id=?",Boolean.class,c.other()),"Conversation unavailable.");
      db.update("insert into collaboration_message(connection_id,author_id,body,sent_at) values(?,?,?,?)",
          connection,id,Rules.text(text,"Message",1000),clock.millis());
      next = "Connected";
      notifyMember(c.other(),"New message from "+actor.name(),"/explore/chat/"+connection);
    } else throw new EventRuleException("This conversation has changed. Refresh and try again.");
    db.update("update collaboration set state=?,updated_at=? where id=?",next,clock.millis(),connection);
  }
}
