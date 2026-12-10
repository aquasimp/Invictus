package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.domain.CampusEvent.ActivityDetails;
import college.invictus.domain.CampusEvent.Details;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Organiser;
import college.invictus.export.CampusRosterCsv;
import college.invictus.service.CampusEventService;
import java.time.Clock;
import java.time.DateTimeException;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/organiser/events")
class CampusOrganiserController {
  private static final String BASE = "/organiser/events";
  private static final String SECTION = "Manage campus events";
  private final Workspace ws;
  private final CampusEventService events;
  private final Clock clock;

  CampusOrganiserController(Workspace ws, CampusEventService events, Clock clock) {
    this.ws = ws;
    this.events = events;
    this.clock = clock;
  }

  @GetMapping
  ModelAndView dashboard() {
    var actor = ws.require(Organiser.class);
    return ws.page("campus-organiser", SECTION, "Manage campus events",
            "Publish one event link for your activities, registrations and schedule.")
        .addObject("events", events.ownedBy(actor));
  }

  @GetMapping("/new")
  ModelAndView newEvent() {
    ws.require(Organiser.class);
    return ws.page("campus-event-form", SECTION, "Create an event", null);
  }

  @PostMapping
  ResponseEntity<Void> create(@ModelAttribute EventForm form) {
    var slug = events.create(ws.require(Organiser.class), form.details());
    ws.flash("Draft created. Add the activities students can register for.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}")
  ModelAndView manage(@PathVariable String slug) {
    var page = events.manage(ws.require(Organiser.class), slug);
    return ws.page("campus-manage", SECTION, page.event().details().title(), null)
        .addObject("event", page.event())
        .addObject("activities", page.activities())
        .addObject("now", clock.millis());
  }

  @GetMapping("/{slug}/edit")
  ModelAndView editEvent(@PathVariable String slug) {
    var event = events.manage(ws.require(Organiser.class), slug).event();
    return ws.page("campus-event-form", SECTION, "Edit event details", event.details().title())
        .addObject("event", event);
  }

  @PostMapping("/{slug}/edit")
  ResponseEntity<Void> edit(@PathVariable String slug, @ModelAttribute EventForm form) {
    events.edit(ws.require(Organiser.class), slug, form.details());
    ws.flash("Event details saved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/publish")
  ResponseEntity<Void> publish(@PathVariable String slug) {
    events.publish(ws.require(Organiser.class), slug);
    ws.flash("Your event is live. Share its public link with students.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/new")
  ModelAndView newActivity(@PathVariable String slug) {
    var event = events.manage(ws.require(Organiser.class), slug).event();
    return ws.page("campus-activity-form", SECTION, "Add an activity", event.details().title())
        .addObject("event", event);
  }

  @PostMapping("/{slug}/activities")
  ResponseEntity<Void> addActivity(@PathVariable String slug, @ModelAttribute ActivityForm form) {
    events.addActivity(ws.require(Organiser.class), slug, form.details());
    ws.flash("Activity added.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/{activity}/edit")
  ModelAndView editActivity(@PathVariable String slug, @PathVariable long activity) {
    var data = events.manageActivity(ws.require(Organiser.class), slug, activity);
    return ws.page("campus-activity-form", SECTION, "Edit activity", data.event().details().title())
        .addObject("event", data.event())
        .addObject("activity", data.activity());
  }

  @PostMapping("/{slug}/activities/{activity}/edit")
  ResponseEntity<Void> saveActivity(
      @PathVariable String slug, @PathVariable long activity, @ModelAttribute ActivityForm form) {
    events.editActivity(ws.require(Organiser.class), slug, activity, form.details());
    ws.flash("Activity details saved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/activities/{activity}/registration")
  ResponseEntity<Void> registration(
      @PathVariable String slug, @PathVariable long activity, @RequestParam boolean open) {
    events.setRegistrationOpen(ws.require(Organiser.class), slug, activity, open);
    ws.flash(open ? "Registration follows the activity window." : "Registration paused.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/{activity}/roster")
  ModelAndView roster(@PathVariable String slug, @PathVariable long activity) {
    var data = events.roster(ws.require(Organiser.class), slug, activity);
    return ws.page("campus-roster", SECTION, "Activity roster", data.activity().details().title())
        .addObject("event", data.event())
        .addObject("activity", data.activity())
        .addObject("checkedIn", data.checkedIn())
        .addObject("entries", data.entries());
  }

  @GetMapping("/{slug}/activities/{activity}/roster.csv")
  ResponseEntity<String> csv(@PathVariable String slug, @PathVariable long activity) {
    var data = events.roster(ws.require(Organiser.class), slug, activity);
    return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"activity-" + data.activity().id() + "-roster.csv\"")
        .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
        .body(CampusRosterCsv.export(data.activity().details().question(), data.entries()));
  }

  @PostMapping("/{slug}/activities/{activity}/attendance")
  ResponseEntity<Void> attendance(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam long participant, @RequestParam boolean checked) {
    events.attendance(ws.require(Organiser.class), slug, activity, participant, checked);
    ws.flash(checked ? "Participant checked in." : "Check-in cleared.");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  record EventForm(String title, String category, String description, String venue,
                   String startsAt, String endsAt) {
    Details details() {
      return new Details(title, category, description, venue, start(startsAt), time(endsAt));
    }
  }

  record ActivityForm(String title, String description, String venue, String startsAt,
                      String endsAt, String opensAt, String closesAt, String capacity,
                      String question) {
    ActivityDetails details() {
      return new ActivityDetails(title, description, venue, start(startsAt), time(endsAt),
          time(opensAt), time(closesAt), seats(capacity), question);
    }
  }

  private static long start(String entered) {
    Long value = time(entered);
    if (value == null) throw new EventRuleException("Enter a start date and time.");
    return value;
  }

  private static Long time(String entered) {
    if (entered == null || entered.isBlank()) return null;
    try {
      return EventTime.fromLocal(entered).toEpochMilli();
    } catch (DateTimeException | ArithmeticException invalid) {
      throw new EventRuleException("Enter a valid date and time in IST.");
    }
  }

  private static Integer seats(String entered) {
    if (entered == null || entered.isBlank()) return null;
    try {
      return Integer.valueOf(entered);
    } catch (NumberFormatException ex) {
      throw new EventRuleException("Enter a whole number for capacity.");
    }
  }
}
