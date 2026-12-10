package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.EventStore;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import java.time.Clock;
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
    return ws.page(
            "event",
            "Event & deadline",
            "Event operations",
            "Publish event updates and manage the submission window.")
        .addObject("event", event)
        .addObject("open", event.acceptingAt(clock.instant()))
        .addObject("notices", events.bulletins());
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
