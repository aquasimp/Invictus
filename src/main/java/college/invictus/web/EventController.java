package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.EventStore;
import college.invictus.data.EventStore.DeckPolicy;
import college.invictus.data.EventStore.RubricCriterion;
import college.invictus.data.EventStore.ScreeningMode;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import college.invictus.service.CompetitionService.ConfigUpdate;
import java.time.Clock;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class EventController {
  private final Workspace ws;
  private final EventStore events;
  private final CompetitionService service;
  private final Clock clock;

  public EventController(Workspace ws, EventStore events, CompetitionService service, Clock clock) {
    this.ws = ws;
    this.events = events;
    this.service = service;
    this.clock = clock;
  }

  @GetMapping("/organiser/event")
  public ModelAndView editor() {
    ws.require(Organiser.class);
    var event = events.event();
    var config = events.config();
    return ws.page(
            "event",
            "Event & deadline",
            "Event operations",
            "Configure hackathon rules, submission options, announcements and cutoff.")
        .addObject("event", event)
        .addObject("config", config)
        .addObject("tracksText", String.join(", ", config.tracks()))
        .addObject("allDeckExtensions", FormSchema.ALL_FILE_EXTENSIONS)
        .addObject("open", event.acceptingAt(clock.instant()))
        .addObject("scheduleItems", events.schedule())
        .addObject("notices", events.bulletins());
  }

  @PostMapping("/organiser/schedule")
  public ResponseEntity<Void> addSchedule(
      @RequestParam String startsAt,
      @RequestParam(defaultValue = "") String endsAt,
      @RequestParam String title,
      @RequestParam(defaultValue = "Session") String kind,
      @RequestParam(defaultValue = "") String location,
      @RequestParam(defaultValue = "") String description) {
    var actor = ws.require(Organiser.class);
    try {
      var start = EventTime.fromLocal(startsAt);
      var end = endsAt.isBlank() ? null : EventTime.fromLocal(endsAt);
      service.addScheduleItem(actor, start, end, title, kind, location, description);
    } catch (java.time.DateTimeException | ArithmeticException ex) {
      throw new EventRuleException("Enter valid IST dates and times for the session.");
    }
    ws.flash("Schedule session added.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/schedule/{id}/delete")
  public ResponseEntity<Void> deleteSchedule(@PathVariable long id) {
    service.deleteScheduleItem(ws.require(Organiser.class), id);
    ws.flash("Schedule session removed.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/schedule/starter")
  public ResponseEntity<Void> starterSchedule() {
    service.seedStarterSchedule(ws.require(Organiser.class));
    ws.flash("Starter schedule generated around the hackathon window.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/announce")
  public ResponseEntity<Void> announce(@RequestParam String title, @RequestParam String body) {
    service.announce(ws.require(Organiser.class), title, body);
    ws.flash("Announcement published.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/event/details")
  public ResponseEntity<Void> details(@RequestParam String title, @RequestParam String venue) {
    service.eventDetails(ws.require(Organiser.class), title, venue);
    ws.flash("Hackathon details updated.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/event/config")
  public ResponseEntity<Void> config(
      @RequestParam(value = "_version", required = false) String version,
      @RequestParam String title,
      @RequestParam(defaultValue = "") String venue,
      @RequestParam(defaultValue = "") String description,
      @RequestParam(defaultValue = "") String tracksText,
      @RequestParam(defaultValue = "false") boolean allowCustomTrack,
      @RequestParam(defaultValue = "1") int minTeamSize,
      @RequestParam(defaultValue = "6") int maxTeamSize,
      @RequestParam(required = false) Integer teamLimit,
      @RequestParam(defaultValue = "false") boolean requireWoman,
      @RequestParam(defaultValue = "AUTO_ACCEPT") ScreeningMode screeningMode,
      @RequestParam(defaultValue = "OPTIONAL") DeckPolicy deckPolicy,
      @RequestParam(value = "allowedDeckTypes", required = false) List<String> allowedDeckTypes,
      @RequestParam(defaultValue = "15") int maxDeckMb,
      @RequestParam(defaultValue = "false") boolean requireRepoLink,
      @RequestParam(defaultValue = "false") boolean requireVideoLink,
      @RequestParam(defaultValue = "false") boolean publicProjectDecks,
      @RequestParam(defaultValue = "false") boolean allowResponseEdits,
      @RequestParam(defaultValue = "Impact") String impactLabel,
      @RequestParam(defaultValue = "40") int impactWeight,
      @RequestParam(defaultValue = "") String impactGuidance,
      @RequestParam(defaultValue = "Execution") String executionLabel,
      @RequestParam(defaultValue = "40") int executionWeight,
      @RequestParam(defaultValue = "") String executionGuidance,
      @RequestParam(defaultValue = "Originality") String originalityLabel,
      @RequestParam(defaultValue = "20") int originalityWeight,
      @RequestParam(defaultValue = "") String originalityGuidance) {
    var rubric = List.of(
        new RubricCriterion("impact", impactLabel, impactWeight, impactGuidance),
        new RubricCriterion("execution", executionLabel, executionWeight, executionGuidance),
        new RubricCriterion("originality", originalityLabel, originalityWeight, originalityGuidance)
    );
    service.updateHackathonConfig(ws.require(Organiser.class), new ConfigUpdate(
        title, venue, description, tracksText, allowCustomTrack, minTeamSize, maxTeamSize, teamLimit, requireWoman,
        screeningMode, deckPolicy, allowedDeckTypes, maxDeckMb,
        requireRepoLink, requireVideoLink, publicProjectDecks, allowResponseEdits, rubric), version);
    ws.flash("Hackathon settings and rules saved.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/deadline")
  public ResponseEntity<Void> deadline(
      @RequestParam long expected, @RequestParam String when, @RequestParam String reason) {
    var actor = ws.require(Organiser.class);
    try {
      service.deadline(actor, expected, EventTime.fromLocal(when), reason);
    } catch (java.time.DateTimeException | ArithmeticException ex) {
      throw new EventRuleException("Enter a valid local cutoff date and time.");
    }
    ws.flash("Deadline changed and recorded in the feed.");
    return go("/organiser/event");
  }

  @PostMapping("/organiser/close")
  public ResponseEntity<Void> close(@RequestParam long expected, @RequestParam String reason) {
    service.closeSubmissions(ws.require(Organiser.class), expected, reason);
    ws.flash("Submissions closed.");
    return go("/organiser/event");
  }
}
