package college.invictus.service;

import static college.invictus.service.CareerService.require;
import college.invictus.domain.Admin;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** The event and delivery rows commit with the business change. No network I/O in that transaction. */
@Service
public class IntegrationService {
  public record Event(long id, long occurredAt, long listing, Long application, String kind, String stage) {}
  public record Delivery(long id, String channel, String state, int attempts, Integer status, long retryAt) {}
  public record Console(boolean ats, boolean slack, boolean feed, List<Event> events,List<Delivery> deliveries) {}
  private final JdbcTemplate db;
  private final Clock clock;
  private final JsonMapper json;
  private final String token,secret;
  private final Map<String,URI> targets=new LinkedHashMap<>();
  private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

  public IntegrationService(JdbcTemplate db, Clock clock, JsonMapper json,
      @Value("${invictus.connect.ats:}") String ats,@Value("${invictus.connect.secret:}") String secret,
      @Value("${invictus.connect.slack:}") String slack,@Value("${invictus.connect.token:}") String token) {
    this.db=db;
    this.clock=clock;
    this.json=json;
    this.token=token;
    this.secret=secret;
    if(!ats.isBlank()) {
      if(secret.length()<32)throw new IllegalArgumentException("Use a webhook signing secret of at least 32 characters.");
      targets.put("ATS",endpoint(ats));
    }
    if(!slack.isBlank()) targets.put("Slack",endpoint(slack));
    if(!token.isBlank() && token.length()<32)throw new IllegalArgumentException("Use a feed token of at least 32 characters.");
  }

  static URI endpoint(String address) {
    URI uri=URI.create(address);
    if(uri.getHost()==null || uri.getUserInfo()!=null || uri.getFragment()!=null ||
        !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) &&
            List.of("localhost","127.0.0.1","[::1]").contains(uri.getHost()))))
      throw new IllegalArgumentException("Integration endpoints require HTTPS or loopback HTTP.");
    return uri;
  }

  void record(String kind, long listing, Long application, String stage) {
    // Serialise allocation so a monotonically advancing feed cursor cannot skip an uncommitted earlier ID.
    db.queryForObject("select id from integration_cursor where id=1 for update",Integer.class);
    long id=db.queryForObject("""
        select id from final table(insert into integration_event(occurred_at,listing_id,application_id,event_kind,stage)
        values(?,?,?,?,?))
        """,Long.class,clock.millis(),listing,application,kind,stage);
    for(String channel:targets.keySet())
      db.update("insert into integration_delivery(event_id,channel,delivery_state,retry_at) values(?,?,'Pending',?)",
          id,channel,clock.millis());
  }

  public boolean authenticated(String auth) {
    return !token.isBlank() && auth!=null && MessageDigest.isEqual(
        ("Bearer "+token).getBytes(StandardCharsets.UTF_8),auth.getBytes(StandardCharsets.UTF_8));
  }

  public List<Event> events(long after, boolean recent) {
    return db.query("select * from integration_event where id>? order by id "+(recent?"desc limit 30":"asc limit 100"),
        (r,i)->new Event(r.getLong("id"),r.getLong("occurred_at"),r.getLong("listing_id"),
            r.getObject("application_id",Long.class),r.getString("event_kind"),r.getString("stage")),after);
  }

  public Console console(Admin actor) {
    return new Console(targets.containsKey("ATS"),targets.containsKey("Slack"),!token.isBlank(),events(0,true),
        db.query("select * from integration_delivery order by event_id desc limit 60",
            (r,i)->new Delivery(r.getLong("event_id"),r.getString("channel"),r.getString("delivery_state"),
            r.getInt("attempts"),r.getObject("response_code",Integer.class),r.getLong("retry_at"))));
  }

  public void retry(Admin admin,long id,String channel) {
    require(targets.containsKey(channel) && db.update("""
        update integration_delivery set attempts=0,retry_at=?,delivery_state='Pending'
        where event_id=? and channel=? and delivery_state='Failed'
        """,clock.millis(),id,channel)==1,"This delivery is not available for retry.");
  }

  private int deliver(Event event,String channel) {
    try {
      var request=HttpRequest.newBuilder(targets.get(channel)).timeout(Duration.ofSeconds(5))
          .header("Content-Type","application/json");
      byte[] body;
      if("ATS".equals(channel)) {
        body=json.writeValueAsBytes(event);
        String timestamp=Long.toString(clock.instant().getEpochSecond());
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        mac.update((timestamp+".").getBytes(StandardCharsets.UTF_8));
        request.header("X-Invictus-Timestamp",timestamp)
            .header("X-Invictus-Event",Long.toString(event.id()))
            .header("X-Invictus-Signature","v1="+HexFormat.of().formatHex(mac.doFinal(body)));
      } else {
        body=json.writeValueAsBytes(Map.of("text","Invictus · Listing #"+event.listing()+
            (event.application()==null?"":" · Response #"+event.application())+" · "+event.kind()+" · "+event.stage()));
      }
      return client.send(request.POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),
          HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return 0;
    } catch(Exception e) { return 0; }
  }

  @Scheduled(fixedDelay=5000,initialDelay=5000)
  public synchronized void flush() {
    if(targets.isEmpty())return;
    var pending=db.query("""
        select * from integration_delivery where delivery_state='Pending' and retry_at<=?
        order by event_id limit 20
        """,(r,i)->new Delivery(r.getLong(1),r.getString(2),"Pending",r.getInt(3),null,0),clock.millis());
    for(var job:pending) {
      int n=job.attempts()+1;
      var event=events(job.id()-1,false).getFirst();
      int status=targets.containsKey(job.channel())?deliver(event,job.channel()):0;
      String next=status>=200 && status<300?"Sent":n>=6?"Failed":"Pending";
      db.update("""
          update integration_delivery set delivery_state=?,attempts=?,response_code=?,retry_at=?
          where event_id=? and channel=?
          """,next,n,status,clock.millis()+(5000L<<n),job.id(),job.channel());
    }
  }
}
