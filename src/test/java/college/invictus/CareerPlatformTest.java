package college.invictus;

import static org.assertj.core.api.Assertions.*;
import college.invictus.domain.*;
import college.invictus.service.*;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties={"invictus.admin-email="+TestRoster.EMAIL,"invictus.admin-password="+TestRoster.PASSWORD,
    "spring.datasource.url=jdbc:h2:mem:career","invictus.stripe.key=","invictus.ai.url=",
    "invictus.connect.ats=","invictus.connect.slack=","invictus.connect.token="})
class CareerPlatformTest {
  @Autowired OpportunityService offers;
  @Autowired CareerService career;
  @Autowired PeopleService people;
  @Autowired Clock clock;
  @Autowired ScreeningService screening;
  @Autowired IntegrationService integrations;
  @Autowired InterviewService interviews;
  @Autowired PaymentService payments;
  @Autowired CodeLabService lab;
  @Autowired org.springframework.jdbc.core.JdbcTemplate db;

  private Participant participant() {
    return people.registerCampus("River",UUID.randomUUID()+"@example.org","member-test-password");
  }

  private Admin admin() {
    return (Admin)people.signIn(TestRoster.EMAIL,TestRoster.PASSWORD).account();
  }

  private long post(Organiser actor, String kind, String assessment) {
    long now = clock.millis();
    return offers.publish(actor,new OpportunityService.Posting(kind,"Winter lab","Studio","Remote","","Free",
        "SQL, Analytics","Build it","All students",now+86400000L,now+172800000L,45,1,
        "https://private.example.org/meeting",assessment,true,null,0,""));
  }

  @Test void screeningIsScopedAndChangesAreConditional() {
    var host = admin();
    var member = participant();
    var other = participant();
    var outsider = new Organiser(other.id(),"Another host",other.email());
    long id = post(host,"Job","sql");
    assertThatThrownBy(() -> offers.apply(member,id,"I can help","")).hasMessageContaining("practice");
    assertThatThrownBy(() -> career.submit(member,"sql",List.of(1))).isInstanceOf(EventRuleException.class);
    assertThat(career.submit(member,"sql",List.of(1,0,2)).score()).isEqualTo(3);
    career.submit(member,"sql",List.of(2,1,1));
    assertThat(career.scores(member.id()).getFirst().best()).isEqualTo(3);
    offers.apply(member,id,"My work","https://example.org/cv");
    assertThatThrownBy(() -> offers.apply(member,id,"Again","")).isInstanceOf(EventRuleException.class);
    assertThat(offers.pipeline(outsider,id)).isEmpty();
    var masked = offers.pipeline(host,id).getFirst();
    assertThat(masked.email()).isEmpty();
    assertThat(masked.link()).isEmpty();
    assertThat(masked.proofs()).isEqualTo("SQL");
    assertThatThrownBy(() -> offers.decide(outsider,id,masked.id(),"Applied","Shortlisted","")).isInstanceOf(EventRuleException.class);
    assertThatThrownBy(() -> offers.decide(other,id,masked.id(),"Applied","Withdrawn","")).isInstanceOf(EventRuleException.class);
    offers.decide(host,id,masked.id(),"Applied","Shortlisted","Great work");
    assertThat(offers.pipeline(host,id).getFirst().email()).isEqualTo(member.email());
    assertThatThrownBy(() -> offers.decide(host,id,masked.id(),"Applied","Declined","")).isInstanceOf(EventRuleException.class);
    offers.decide(host,id,masked.id(),"Shortlisted","Offered","Start tomorrow");
    offers.decide(member,id,masked.id(),"Offered","Accepted","");
    assertThat(offers.mine(member).getFirst().stage()).isEqualTo("Accepted");
    assertThat(career.inbox(member.id())).hasSize(2);
    assertThat(career.inbox(other.id())).isEmpty();
  }

  @Test void onlyOneWinnerForTheLastSeatAndCancellationReleasesIt() throws Exception {
    var host = admin();
    long slot = post(host,"Mentorship","");
    long second = post(host,"Workshop","");
    var a = participant();
    var b = participant();
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var futures = List.of(a,b).stream().map(p -> pool.submit(() -> {
        start.await();
        try { offers.apply(p,slot,"",""); return p; }
        catch (EventRuleException full) { assertThat(full).hasMessageContaining("fully booked"); return null; }
      })).toList();
      start.countDown();
      var first = futures.getFirst().get(10,TimeUnit.SECONDS);
      var last = futures.getLast().get(10,TimeUnit.SECONDS);
      assertThat((first==null) ^ (last==null)).isTrue();
      var winner = first==null ? b : a;
      var booking = offers.mine(winner).getFirst();
      assertThat(booking.meeting()).contains("private.example");
      assertThatThrownBy(() -> offers.apply(winner,second,"","")).hasMessageContaining("overlaps");
      offers.decide(winner,slot,booking.id(),"Booked","Cancelled","");
      assertThat(offers.mine(winner).getFirst().meeting()).isEmpty();
      offers.apply(winner,slot,"",""); // rebooking
      offers.decide(winner,slot,booking.id(),"Booked","Cancelled","");
      offers.apply(winner==a ? b : a,slot,"","");
      assertThat(offers.pipeline(host,slot)).hasSize(2);
      assertThat(offers.catalogue(null).stream().filter(l -> l.id()==slot).findFirst().orElseThrow().booked()).isEqualTo(1);
    }
  }

  @Test void publicWorkAndPrivateConversationsHaveSeparateVisibility() {
    var a = participant();
    var b = participant();
    var stranger = participant();
    var bio = new CareerService.Bio("Builder","Java","SQL","","",true);
    career.update(a,bio);
    assertThatThrownBy(() -> career.invite(a,b.id(),"Hello")).isInstanceOf(EventRuleException.class);
    career.update(b,bio);
    career.invite(a,b.id(),"Hello");
    var id = career.connections(b.id()).getFirst().id();
    assertThatThrownBy(() -> career.respond(a,id,"Accept","")).isInstanceOf(EventRuleException.class);
    career.respond(b,id,"Accept","");
    career.respond(a,id,"Message","Private");
    assertThat(career.messages(b.id(),id)).hasSize(1);
    assertThat(career.messages(stranger.id(),id)).isEmpty();
    career.respond(b,id,"Close","");
    assertThatThrownBy(() -> career.respond(a,id,"Message","late")).isInstanceOf(EventRuleException.class);
    var work = new CareerService.Submission("night","Transit","A route","https://example.org/bus",true);
    career.submitEntry(a,work);
    long entry = career.entries(0).getFirst().id();
    career.vote(b,entry,true);
    career.vote(b,entry,true);
    assertThat(career.entries(0).getFirst().votes()).isEqualTo(1);
    assertThatThrownBy(() -> career.vote(a,entry,true)).isInstanceOf(EventRuleException.class);
    career.update(a,new CareerService.Bio("Builder","Java","","","",false));
    assertThat(career.entries(0)).noneMatch(e -> e.id()==entry);
    assertThat(career.entries(a.id())).hasSize(1);
    assertThat(career.people(0)).noneMatch(p -> p.id()==a.id());
    assertThatThrownBy(() -> career.submitEntry(a,work)).isInstanceOf(EventRuleException.class);
  }

  @Test void monitoredRoundsRequireConsentAndLimitReviewToTheHiringTeam() {
    var host=admin();
    var member=participant();
    var other=participant();
    var outsider=new Organiser(other.id(),"Another host",other.email());
    var exam=new ScreeningService.Exam(2,1,List.of(
        new ScreeningService.Question("Pick one",List.of("One","Two","Three"),0)),true);
    long id=offers.publish(host,new OpportunityService.Posting("Internship","Design role","Studio",
        "Remote","","","Design","Build a flow","All",clock.millis()+86400000L,null,null,null,"","",false,exam,0,""));
    assertThatThrownBy(()->screening.start(member,id,false)).hasMessageContaining("consent");
    assertThat(screening.state(id,member.id()).questions()).isEmpty();
    screening.start(member,id,true);
    screening.signal(other,id,"paste");
    screening.signal(member,id,"hidden");
    db.update("update screening_attempt set last_ping=? where listing_id=?",clock.millis()-46000,id);
    screening.signal(member,id,"heartbeat");
    screening.finish(member,id,List.of(0));
    screening.signal(member,id,"paste");
    assertThat(screening.reports(host,id)).isEmpty();
    offers.apply(member,id,"My application","");
    var r=screening.reports(host,id).getFirst();
    assertThat(r.gaps()).isOne();
    assertThat(r.pastes()).isZero();
    assertThat(r.interruptions()).isOne();
    assertThat(screening.reports(outsider,id)).isEmpty();
    assertThatThrownBy(()->screening.review(outsider,id,r.application(),"Hidden")).isInstanceOf(EventRuleException.class);
    screening.review(host,id,r.application(),"Discussed");
    assertThat(screening.reports(host,id).getFirst().note()).isEqualTo("Discussed");
    offers.decide(member,id,r.application(),"Applied","Withdrawn","");
    assertThat(screening.reports(host,id)).isEmpty();
  }

  @Test void prerequisitesAndProviderAccessAreEnforcedByTheServer() {
    var host=admin();
    var member=participant();
    long now=clock.millis();
    assertThatThrownBy(()->offers.publish(host,new OpportunityService.Posting("Workshop","Data lab","Studio",
        "Remote","","","SQL","Learn","All",now+86400000L,now+172800000L,30,2,
        "https://example.com/meeting","",false,null,499,""))).hasMessageContaining("checkout");
    assertThat(payments.mode()).isEqualTo("Off");
    assertThatThrownBy(()->interviews.begin(member,null,"Data analyst")).hasMessageContaining("model");
    assertThatThrownBy(()->lab.trial("function solve(input){return 1}", "1,broken")).isInstanceOf(EventRuleException.class);
    long id=offers.publish(host,new OpportunityService.Posting("Job","Platform role","Studio",
        "Remote","","","JavaScript","Build a queue","All",now+86400000L,null,null,null,"","",true,null,0,"peak"));
    assertThatThrownBy(()->offers.apply(member,id,"My pitch","")).hasMessageContaining("coding");
    assertThat(offers.pipeline(host,id)).isEmpty();
    assertThat(integrations.authenticated("Bearer ")).isFalse();
    assertThat(integrations.events(0,true).stream().filter(e->e.listing()==id).toList())
        .singleElement().satisfies(e->assertThat(e.kind()).isEqualTo("listing.published"));
  }

  @Test void screeningHasARealDeadlineAndNoticesAreOptIn() {
    var host = admin();
    var a = participant();
    var b = participant();
    var c = participant();
    career.alert(a,"Design",true);
    var one = new ScreeningService.Question("Pick the middle one",List.of("Left","Centre","Right"),1);
    var exam = new ScreeningService.Exam(5,1,List.of(one),false);
    long listing=offers.publish(host,new OpportunityService.Posting("Internship","Design intern","Studio",
        "Remote","","","Design","Build a flow","All",clock.millis()+86400000L,null,null,null,"","",false,exam,0,""));
    assertThat(career.inbox(a.id())).hasSize(1);
    assertThat(career.inbox(b.id())).isEmpty();
    assertThatThrownBy(()->offers.invite(host,listing,b.id())).isInstanceOf(EventRuleException.class);
    career.update(b,new CareerService.Bio("Designer","Design","","","",true));
    offers.invite(host,listing,b.id());
    assertThatThrownBy(()->offers.invite(host,listing,b.id())).isInstanceOf(EventRuleException.class);
    assertThat(career.inbox(b.id())).hasSize(1);
    assertThat(screening.state(listing,0).questions()).isEmpty();
    assertThatThrownBy(()->offers.apply(a,listing,"Ready","")).hasMessageContaining("assessment");
    screening.start(a,listing);
    assertThat(screening.state(listing,a.id()).questions()).hasSize(1);
    assertThat(screening.state(listing,b.id()).questions()).isEmpty();
    assertThatThrownBy(()->screening.start(a,listing)).isInstanceOf(EventRuleException.class);
    screening.finish(a,listing,List.of(1));
    offers.apply(a,listing,"My pitch","");
    assertThat(offers.pipeline(host,listing).getFirst().proofs()).contains("Screening 1/1");
    screening.start(b,listing);
    screening.finish(b,listing,List.of(0));
    assertThatThrownBy(()->screening.finish(b,listing,List.of(1))).isInstanceOf(EventRuleException.class);
    assertThatThrownBy(()->offers.apply(b,listing,"Ready","")).isInstanceOf(EventRuleException.class);
    screening.start(c,listing);
    db.update("update screening_attempt set expires_at=0 where member_id=?",c.id());
    assertThatThrownBy(()->screening.finish(c,listing,List.of(1))).isInstanceOf(EventRuleException.class);
    assertThat(screening.state(listing,c.id()).questions()).isEmpty();
  }
}
