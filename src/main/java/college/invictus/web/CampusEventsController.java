package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.domain.Participant;
import college.invictus.service.CampusEventService;
import java.time.Clock;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
class CampusEventsController {
  private final Workspace ws;
  private final CampusEventService events;
  private final Clock clock;

  CampusEventsController(Workspace ws, CampusEventService events, Clock clock) {
    this.ws = ws;
    this.events = events;
    this.clock = clock;
  }

  @GetMapping("/events")
  ModelAndView directory() {
    return ws.page("campus-events", "Campus events", "Campus events",
            "Find festivals, tournaments, hackathons and more from your college.")
        .addObject("events", events.directory())
        .addObject("next", "/events");
  }

  @GetMapping("/events/{slug}")
  ModelAndView event(@PathVariable String slug) {
    var page = events.publicPage(slug, ws.viewer() instanceof Participant p ? p : null);
    return ws.page("campus-event", "Campus events", page.event().details().title(), null)
        .addObject("event", page.event())
        .addObject("activities", page.activities())
        .addObject("now", clock.millis())
        .addObject("next", "/events/" + slug);
  }

  @PostMapping("/events/{slug}/activities/{activity}/join")
  ResponseEntity<Void> join(@PathVariable String slug, @PathVariable long activity,
      @RequestParam(defaultValue = "") String question, @RequestParam(defaultValue = "") String answer) {
    events.join(ws.require(Participant.class), slug, activity, question, answer);
    ws.flash("You're registered for this activity.");
    return go("/events/" + slug + "#activity-" + activity);
  }

  @PostMapping("/events/{slug}/activities/{activity}/withdraw")
  ResponseEntity<Void> withdraw(@PathVariable String slug, @PathVariable long activity) {
    events.withdraw(ws.require(Participant.class), slug, activity);
    ws.flash("Your registration was withdrawn.");
    return go("/events/" + slug + "#activity-" + activity);
  }

  @GetMapping("/participant/events")
  ModelAndView signups() {
    return ws.page("campus-signups", "My registrations", "My registrations", null)
        .addObject("signups", events.signups(ws.require(Participant.class)));
  }
}
