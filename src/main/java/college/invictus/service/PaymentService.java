package college.invictus.service;

import static college.invictus.service.CareerService.require;
import college.invictus.domain.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reconcile with Stripe independently of any browser redirect. Never accept card details or a client amount. */
@Service
public class PaymentService {
  public record Receipt(String reference,long listing,int paise,String provider,String state,long expires,long updated) {}
  private record Order(Receipt receipt,long member,String session,String checkout,String intent,String refund) {}
  private final JdbcTemplate db;
  private final Clock clock;
  private final TransactionTemplate tx;
  private final CareerService career;
  private final IntegrationService integrations;
  private final JsonMapper json;
  private final String key,origin,api,provider;
  private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
  private final Set<String> checking=ConcurrentHashMap.newKeySet();

  public PaymentService(JdbcTemplate db, Clock clock, TransactionTemplate tx, CareerService career,
      IntegrationService integrations, JsonMapper json,@Value("${invictus.stripe.key:}") String key,
      @Value("${invictus.stripe.origin:}") String origin,@Value("${invictus.preview.gateway:}") String fixture,
      @Value("${spring.datasource.url}") String database,@Value("${server.address:}") String bind) {
    this.db=db;
    this.clock=clock;
    this.tx=tx;
    this.career=career;
    this.integrations=integrations;
    this.json=json;
    this.origin=origin.replaceAll("/+$","");
    this.key=key;
    if(!fixture.isBlank()) {
      if(!key.isBlank() || !database.startsWith("jdbc:h2:mem:") || !bind.equals("127.0.0.1") ||
          !fixture.matches("http://127[.]0[.]0[.]1:[0-9]{1,5}"))
        throw new IllegalArgumentException("Demo checkout requires a loopback-only, in-memory preview without credentials.");
      api=fixture;
      provider="Demo";
    } else {
      api="https://api.stripe.com";
      provider=key.isBlank()?"Off":key.startsWith("sk_test_")?"Stripe test":"Stripe";
    }
    if(!provider.equals("Off")) {
      URI base=IntegrationService.endpoint(this.origin);
      if(!base.getPath().isEmpty() || base.getQuery()!=null || (provider.equals("Stripe") && !"https".equals(base.getScheme())))
        throw new IllegalArgumentException("Set the checkout return origin to the public HTTPS origin.");
    }
  }

  public String mode() {return provider;}
  private static String encode(String value) { return URLEncoder.encode(value,StandardCharsets.UTF_8); }
  private JsonNode stripe(String path,Map<String,String> fields,String idempotency) {
    try {
      var request=HttpRequest.newBuilder(URI.create(api+"/v1/"+path)).timeout(Duration.ofSeconds(9))
          .header("Authorization","Bearer "+(key.isBlank()?"preview":key));
      if(fields!=null) {
        String body=fields.entrySet().stream().map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(Collectors.joining("&"));
        request.header("Content-Type","application/x-www-form-urlencoded").header("Idempotency-Key",idempotency)
            .POST(HttpRequest.BodyPublishers.ofString(body));
      }
      var response=client.send(request.build(),HttpResponse.BodyHandlers.ofString());
      if(response.statusCode()/100==2)return json.readTree(response.body());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception ignored) {
      // Provider bodies and checkout tokens must not reach logs or client errors.
    }
    throw new EventRuleException("Checkout could not be confirmed. Check My activity before retrying.");
  }

  String reserve(long member,long listing,int fee,String title,long deadline) {
    require(!provider.equals("Off"),"Payments are unavailable.");
    long now=clock.millis();
    long expires=((now+32*60000L)/1000)*1000;
    require(deadline>=expires,"Paid registration closes 32 minutes before the deadline to allow checkout.");
    String reference=UUID.randomUUID().toString();
    String back=origin+"/explore/item/job-"+listing;
    var fields=new LinkedHashMap<String,String>();
    fields.put("mode","payment");
    fields.put("payment_method_types[0]","card");
    fields.put("line_items[0][quantity]","1");
    fields.put("line_items[0][price_data][currency]","inr");
    fields.put("line_items[0][price_data][unit_amount]",Integer.toString(fee*100));
    fields.put("line_items[0][price_data][product_data][name]",title);
    fields.put("adaptive_pricing[enabled]","false");
    fields.put("client_reference_id",reference);
    fields.put("expires_at",Long.toString(expires/1000));
    fields.put("success_url",back+"?checkout=return");
    fields.put("cancel_url",back);
    var session=stripe("checkout/sessions",fields,"checkout-"+reference);
    String sessionId=session.path("id").asString("");
    String url=session.path("url").asString("");
    require(sessionId.matches("cs_[A-Za-z0-9_]+") && url.startsWith(provider.equals("Demo")?api+"/":"https://checkout.stripe.com/"),
        "The provider returned an invalid checkout.");
    db.update("""
        insert into session_payment(reference_id,listing_id,member_id,amount_paise,provider,state,created_at,
          expires_at,session_key,checkout_url,updated_at,next_check) values(?,?,?,?,?,'Pending',?,?,?,?,?,?)
        """,reference,listing,member,fee*100,provider,now,expires,sessionId,url,now,now+10000);
    return url;
  }

  private List<Order> orders(String where,Object... args) {
    return db.query("select * from session_payment where "+where,(r,i)->new Order(
        new Receipt(r.getString("reference_id"),r.getLong("listing_id"),r.getInt("amount_paise"),r.getString("provider"),
            r.getString("state"),r.getLong("expires_at"),r.getLong("updated_at")),r.getLong("member_id"),
        r.getString("session_key"),r.getString("checkout_url"),r.getString("intent_key"),r.getString("refund_key")),args);
  }

  public List<Receipt> mine(Participant actor) {
    return orders("member_id=? order by created_at desc",actor.id()).stream().map(Order::receipt).toList();
  }

  public List<Receipt> ledger(Organiser actor,long listing) {
    return orders("listing_id=? and (? or listing_id in (select id from opportunity where owner_id=?)) order by created_at desc",
        listing,actor instanceof Admin,actor.id()).stream().map(Order::receipt).toList();
  }

  void queueRefund(long listing,long member) {
    require(db.update("""
        update session_payment set state='Refund pending',next_check=?,updated_at=?
        where listing_id=? and member_id=? and state='Paid'
        """,clock.millis(),clock.millis(),listing,member)==1,"Unable to start the refund.");
  }

  private void settle(Order order,JsonNode session) {
    var r=order.receipt();
    require(order.session().equals(session.path("id").asString("")) &&
        r.reference().equals(session.path("client_reference_id").asString("")) &&
        r.paise()==session.path("amount_total").asInt(-1) && "inr".equals(session.path("currency").asString("")) &&
        "payment".equals(session.path("mode").asString("")),"Checkout details did not match the reservation.");
    String status=session.path("status").asString("");
    boolean paid="complete".equals(status) && "paid".equals(session.path("payment_status").asString(""));
    if(!paid && !"expired".equals(status))return;
    String intent=paid?session.path("payment_intent").asString(""):null;
    require(!paid || intent.matches("pi_[A-Za-z0-9_]+"),"Missing payment reference.");
    tx.executeWithoutResult(ignored->{
      long now=clock.millis();
      long owner=db.queryForObject("select owner_id from opportunity where id=? for update",Long.class,r.listing());
      if(db.update("""
          update session_payment set state=?,intent_key=?,updated_at=?,checkout_url=null
          where reference_id=? and state='Pending'
          """,paid?"Paid":"Expired",intent,now,r.reference())==0)return;
      String next=paid?"Booked":"Payment expired";
      require(db.update("""
          update candidacy set stage=?,updated_at=? where member_id=? and opportunity_id=? and stage='Payment pending'
          """,next,now,order.member(),r.listing())==1,"Payment needs reconciliation.");
      var app=db.queryForObject("select id from candidacy where member_id=? and opportunity_id=?",Long.class,order.member(),r.listing());
      integrations.record("checkout.updated",r.listing(),app,next);
      career.notifyMember(order.member(),paid?"Payment confirmed · Seat booked":"Checkout expired · Seat released",
          "/explore/item/job-"+r.listing());
      if(paid)career.notifyMember(owner,"Paid session booked","/explore/studio/"+r.listing());
    });
  }

  private void refund(Order order) {
    var r=order.receipt();
    var result=order.refund()==null?
        stripe("refunds",Map.of("payment_intent",order.intent(),"amount",Integer.toString(r.paise())),"refund-"+r.reference()):
        stripe("refunds/"+order.refund(),null,null);
    String id=result.path("id").asString("");
    require(id.matches("re_[a-zA-Z0-9_]+") && order.intent().equals(result.path("payment_intent").asString("")) &&
        result.path("amount").asInt(-1)==r.paise() && "inr".equals(result.path("currency").asString("")),"Unexpected refund result.");
    String state=switch(result.path("status").asString("")) {
      case "succeeded"->"Refunded";
      case "failed","canceled","requires_action"->"Refund review";
      default->"Refund pending";
    };
    tx.executeWithoutResult(ignored->{
      if(db.update("update session_payment set state=?,refund_key=?,updated_at=? where reference_id=? and state='Refund pending'",
          state,id,clock.millis(),r.reference())==1 && !state.equals("Refund pending")){
        integrations.record("refund.updated",r.listing(),null,state);
        career.notifyMember(order.member(),"Checkout · "+state,"/explore/activity");
      }
    });
  }

  private void sync(Order o,boolean expire) {
    String ref=o.receipt().reference();
    require(provider.equals(o.receipt().provider()) && !provider.equals("Off"),"The original payment provider is unavailable.");
    if(!checking.add(ref))return;
    try {
      db.update("update session_payment set next_check=? where reference_id=?",clock.millis()+30000,ref);
      if(o.receipt().state().equals("Pending")) {
        var path="checkout/sessions/"+o.session();
        settle(o,expire?stripe(path+"/expire",Map.of(),"expire-"+ref):stripe(path,null,null));
      } else if(o.receipt().state().equals("Refund pending")) refund(o);
    } finally {checking.remove(ref);}
  }

  public String action(Participant actor,String reference,String action) {
    var o=orders("reference_id=? and member_id=?",reference,actor.id()).stream().findFirst()
        .orElseThrow(()->new EventRuleException("Unknown checkout."));
    if("Resume".equals(action)) {
      require(o.receipt().state().equals("Pending") && o.receipt().expires()>clock.millis(),"Checkout is no longer open.");
      return o.checkout();
    }
    require(Set.of("Release","Refresh").contains(action),"Unknown action.");
    sync(o,action.equals("Release"));
    return "";
  }

  @Scheduled(fixedDelay=10000,initialDelay=10000)
  public void reconcile() {
    if(provider.equals("Off"))return;
    for(var o:orders("state in ('Pending','Refund pending') and next_check<=? order by next_check limit 12",clock.millis())){
      try {sync(o,false);} catch (EventRuleException ignored) {
        db.update("update session_payment set next_check=? where reference_id=?",clock.millis()+120000,o.receipt().reference());
      }
    }
  }
}
