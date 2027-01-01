package college.invictus.web;

import college.invictus.data.EventStore;
import college.invictus.domain.*;
import college.invictus.service.CampusEventService;
import college.invictus.service.CareerService;
import college.invictus.service.OpportunityService;
import college.invictus.service.ScreeningService;
import college.invictus.service.CodeLabService;
import college.invictus.service.InterviewService;
import college.invictus.service.PaymentService;
import college.invictus.service.IntegrationService;
import java.time.Clock;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/explore")
public class ExploreController {
  private final Workspace ws;
  private final CareerService career;
  private final OpportunityService offers;
  private final CampusEventService campus;
  private final EventStore events;
  private final Clock clock;
  private final ScreeningService screening;
  private final CodeLabService lab;
  private final InterviewService interviews;
  private final PaymentService payments;
  private final IntegrationService integrations;

  public ExploreController(Workspace ws, CareerService career, OpportunityService offers,
      CampusEventService campus, EventStore events, Clock clock, ScreeningService screening,
      CodeLabService lab,InterviewService interviews,PaymentService payments,IntegrationService integrations) {
    this.ws = ws;
    this.career = career;
    this.offers = offers;
    this.campus = campus;
    this.events = events;
    this.clock = clock;
    this.screening = screening;
    this.lab=lab;
    this.interviews=interviews;
    this.payments=payments;
    this.integrations=integrations;
  }

  private record Event(String key, String title, String kind, String venue, String description,
                       String skills, String href, long date, boolean closed, String banner) {}

  private List<Event> directory() {
    var items = new ArrayList<Event>();
    var judged = events.event();
    if (judged.active()) {
      var config = events.config();
      items.add(new Event("hack-"+judged.slug(),judged.title(),"Hackathon",judged.venue(),config.description(),
          String.join(", ",config.tracks()),"/hackathon",judged.deadline().toEpochMilli(),
          !judged.acceptingAt(clock.instant()),judged.banner()));
    }
    for (var event : campus.directory()) {
      var d = event.details();
      items.add(new Event("campus-"+event.slug(),d.title(),d.category(),d.venue(),d.description(),"",
          "/events/"+event.slug(),d.startsAt(),(d.endsAt()==null?d.startsAt():d.endsAt())<=clock.millis(),event.banner()));
    }
    return items;
  }

  @GetMapping({"","/{tab:learn|people|activity|studio|inbox|profile|showcase|code|interview|integrations}",
      "/{tab:item|person|chat|studio|code|interview}/{key:[a-z0-9-]{1,100}}"})
  public ModelAndView board(@PathVariable(required=false) String tab, @PathVariable(required=false) String key) {
    var actor = ws.viewer();
    long id = actor==null ? 0 : actor.id();
    String section = tab==null ? "discover" : tab;
    var payload = new LinkedHashMap<String,Object>();
    payload.put("tab",section);
    payload.put("key",key);
    payload.put("now",clock.millis());
    payload.put("kinds",OpportunityService.KINDS);
    payload.put("listings",offers.catalogue(actor));
    payload.put("events",directory());
    payload.put("lessons",Practice.lessons());
    payload.put("briefs",Practice.BRIEFS);
    payload.put("tasks",CodeLabService.tasks());
    payload.put("checkoutMode",payments.mode());
    payload.put("coach",interviews.provider());
    if (section.equals("item") && key.startsWith("job-"))
      payload.put("exam",screening.state(number(key.substring(4)),id));
    if (Set.of("people","person","inbox").contains(section)) payload.put("people",career.people(id));
    if (Set.of("showcase","profile","person","item","activity").contains(section)) payload.put("entries",career.entries(id));
    if (actor!=null) {
      payload.put("saved",career.saved(id));
      payload.put("notices",career.inbox(id));
      if (actor instanceof Participant p) {
        payload.put("profile",career.profile(id));
        if (Set.of("code","learn","item").contains(section))payload.put("solutions",lab.saved(p));
        if (section.equals("interview"))payload.put("interviews",interviews.mine(p));
        if (Set.of("activity","item").contains(section)) payload.put("receipts",payments.mine(p));
        payload.put("alerts",career.alerts(id));
        payload.put("scores",career.scores(id));
        payload.put("applications",offers.mine(p));
        payload.put("agenda",offers.agenda(id));
        if (Set.of("inbox","chat","people","person").contains(section)) payload.put("connections",career.connections(id));
        if (section.equals("chat")) payload.put("messages",career.messages(id,number(key)));
      }
      if (actor instanceof Admin admin && section.equals("integrations"))
        payload.put("integrations",integrations.console(admin));
      if (actor instanceof Organiser host && section.equals("studio") && key!=null) {
        payload.put("pipeline",offers.pipeline(host,number(key)));
        payload.put("receipts",payments.ledger(host,number(key)));
        payload.put("reports",screening.reports(host,number(key)));
        payload.put("interviews",interviews.shared(host,number(key)));
      }
    }
    var label = switch (section) {
      case "studio" -> "Host studio";
      case "interview" -> "AI interviews";
      case "code" -> "Code lab";
      case "integrations" -> "Integrations";
      case "learn" -> "Learn & practice";
      case "people","person" -> "Find teammates";
      case "activity" -> "My activity";
      case "inbox","chat" -> "Inbox";
      case "profile" -> "Career profile";
      case "showcase" -> "Showcase";
      default -> "Explore";
    };
    String next = "/explore"+(tab==null?"":"/"+tab)+(key==null?"":"/"+key);
    return ws.page("explore",label,label,null).addObject("next",next)
        .addObject("explorePayload",ws.writeJson(payload));
  }

  private long number(String key) {
    try { return Long.parseLong(key); }
    catch (NumberFormatException invalid) { return -1; }
  }

  @ExceptionHandler(EventRuleException.class)
  @ResponseBody
  ResponseEntity<?> rule(EventRuleException ex) {
    return ResponseEntity.unprocessableContent().body(Map.of("message",ex.getMessage()));
  }

  @ExceptionHandler(ResponseStatusException.class)
  @ResponseBody
  ResponseEntity<?> forbidden(ResponseStatusException ex) {
    return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message","Sign in with the appropriate role."));
  }

  @PostMapping("/save")
  @ResponseBody
  void save(@RequestParam String key, @RequestParam boolean save) {
    career.save(ws.require(Account.class),key,save);
  }

  @PostMapping("/alert")
  @ResponseBody
  void alert(@RequestParam String keyword, @RequestParam boolean add) {
    career.alert(ws.require(Participant.class),keyword,add);
  }

  @PostMapping("/outreach")
  @ResponseBody
  void outreach(@RequestParam long listing, @RequestParam long member) {
    offers.invite(ws.require(Organiser.class),listing,member);
  }

  @GetMapping("/conversations/{id}")
  @ResponseBody
  List<CareerService.Message> messages(@PathVariable long id) {
    return career.messages(ws.require(Participant.class).id(),id);
  }

  @PostMapping("/start")
  @ResponseBody
  void start(@RequestParam long listing,@RequestParam(defaultValue="false") boolean consent) {
    screening.start(ws.require(Participant.class),listing,consent);
  }

  @PostMapping("/signal")
  @ResponseBody
  void signal(@RequestParam long listing,@RequestParam String kind) {
    screening.signal(ws.require(Participant.class),listing,kind);
  }

  @PostMapping("/review-signal")
  @ResponseBody
  void review(@RequestParam long listing,@RequestParam long application,@RequestParam String note) {
    screening.review(ws.require(Organiser.class),listing,application,note);
  }

  @PostMapping("/trial")
  @ResponseBody
  CodeLabService.Trial trial(@RequestParam String source, @RequestParam(defaultValue="") String input) {
    ws.require(Participant.class);
    return lab.trial(source,input);
  }

  @PostMapping("/run")
  @ResponseBody
  CodeLabService.Verdict run(@RequestParam String task,@RequestParam String source,@RequestParam boolean submit) {
    return lab.run(ws.require(Participant.class),task,source,submit);
  }

  @PostMapping("/interview/start")
  @ResponseBody
  Map<String,Long> begin(@RequestParam(required=false) Long listing,@RequestParam(defaultValue="") String topic) {
    return Map.of("id",interviews.begin(ws.require(Participant.class),listing,topic));
  }

  @PostMapping("/interview/answer")
  @ResponseBody
  void answer(@RequestParam long id,@RequestParam int number,@RequestParam String answer) {
    interviews.answer(ws.require(Participant.class),id,number,answer);
  }

  @PostMapping("/interview/manage")
  @ResponseBody
  void manage(@RequestParam long id,@RequestParam String action) {
    interviews.manage(ws.require(Participant.class),id,action);
  }

  @GetMapping("/api/events")
  @ResponseBody
  ResponseEntity<?> feed(@RequestHeader(value="Authorization",required=false) String auth,
                         @RequestParam(defaultValue="0") long after) {
    if(!integrations.authenticated(auth))return ResponseEntity.status(401).build();
    return ResponseEntity.ok(integrations.events(Math.max(0,after),false));
  }

  @PostMapping("/integrations/retry")
  @ResponseBody
  void retry(@RequestParam long id,@RequestParam String channel) {
    integrations.retry(ws.require(Admin.class),id,channel);
  }

  @PostMapping("/checkout")
  @ResponseBody
  Map<String,String> checkout(@RequestParam String reference,@RequestParam String action) {
    return Map.of("checkout",payments.action(ws.require(Participant.class),reference,action));
  }

  @PostMapping("/finish")
  @ResponseBody
  void finish(@RequestParam long listing, @RequestParam List<Integer> choices) {
    screening.finish(ws.require(Participant.class),listing,choices);
  }

  @PostMapping("/profile")
  @ResponseBody
  void profile(@RequestBody CareerService.Bio bio) {
    career.update(ws.require(Participant.class),bio);
  }

  @PostMapping("/practice")
  @ResponseBody
  Practice.Result practice(@RequestParam String track, @RequestParam List<Integer> choices) {
    return career.submit(ws.require(Participant.class),track,choices);
  }

  @PostMapping("/entry")
  @ResponseBody
  void entry(@RequestBody CareerService.Submission entry) {
    career.submitEntry(ws.require(Participant.class),entry);
  }

  @PostMapping("/vote")
  @ResponseBody
  void vote(@RequestParam long id, @RequestParam boolean add) {
    career.vote(ws.require(Participant.class),id,add);
  }

  @PostMapping("/invite")
  @ResponseBody
  void invite(@RequestParam long peer, @RequestParam String intro) {
    career.invite(ws.require(Participant.class),peer,intro);
  }

  @PostMapping("/connection")
  @ResponseBody
  void connection(@RequestParam long id, @RequestParam String action, @RequestParam(defaultValue="") String text) {
    career.respond(ws.require(Participant.class),id,action,text);
  }

  @PostMapping("/read")
  @ResponseBody
  void read(@RequestParam long through) {
    career.read(ws.require(Account.class),through);
  }

  @PostMapping("/publish")
  @ResponseBody
  Map<String,Long> publish(@RequestBody OpportunityService.Posting posting) {
    return Map.of("id",offers.publish(ws.require(Organiser.class),posting));
  }

  @PostMapping("/status")
  @ResponseBody
  void close(@RequestParam long listing, @RequestParam boolean closed) {
    offers.setClosed(ws.require(Organiser.class),listing,closed);
  }

  @PostMapping("/apply")
  @ResponseBody
  Map<String,String> apply(@RequestParam long listing, @RequestParam(defaultValue="") String pitch,
             @RequestParam(defaultValue="") String link) {
    return Map.of("checkout",offers.apply(ws.require(Participant.class),listing,pitch,link));
  }

  @PostMapping("/decide")
  @ResponseBody
  void decide(@RequestParam long listing, @RequestParam long id, @RequestParam String expected,
              @RequestParam String next, @RequestParam(defaultValue="") String note) {
    offers.decide(ws.require(Account.class),listing,id,expected,next,note);
  }
}
