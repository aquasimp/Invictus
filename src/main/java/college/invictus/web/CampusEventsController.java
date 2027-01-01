package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.CampusEventStore;
import college.invictus.data.CertificateStore;
import college.invictus.data.EventStore;
import college.invictus.domain.CampusEvent.RosterEntry;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.Participant;
import college.invictus.export.PassQr;
import college.invictus.service.CampusEventService;
import college.invictus.service.FormService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@Controller
class CampusEventsController {
  private final Workspace ws;
  private final CampusEventService events;
  private final CampusEventStore store;
  private final CertificateStore certs;
  private final FormService forms;
  private final Clock clock;
  private final EventStore judged;

  private final EventTime time;

  CampusEventsController(
      Workspace ws,
      CampusEventService events,
      CampusEventStore store,
      CertificateStore certs,
      FormService forms,
      Clock clock, EventStore judged, EventTime time) {
    this.judged = judged;
    this.ws = ws;
    this.events = events;
    this.store = store;
    this.certs = certs;
    this.forms = forms;
    this.clock = clock;
    this.time = time;
  }

  @GetMapping("/events")
  ModelAndView directory() {
    var list = events.directory();
    var items = list.stream().map(ev -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("href", "/events/" + ev.slug());
      m.put("slug", ev.slug());
      m.put("title", ev.details().title());
      m.put("category", ev.details().category());
      m.put("date", time.formatMillis(ev.details().startsAt(), "dd MMM yyyy · HH:mm"));
      m.put("venue", ev.details().venue());
      m.put("cover", ev.banner().isEmpty() ? null : "/files/" + ev.banner() + "?inline=1");
      return m;
    }).toList();
    return ws.page("campus-events", "Campus events", "Campus events",
            "Find festivals, tournaments, hackathons and more from your college.")
        .addObject("events", list)
        .addObject("eventsPayload", ws.writeJson(items))
        .addObject("next", "/events");
  }

  @GetMapping("/{slug:(?!demo$)[a-z0-9-]+}")
  Object share(@PathVariable String slug) {
    var competition = judged.event();
    if (!slug.equals(competition.slug())) return event(slug);
    if (!competition.acceptingAt(clock.instant())) return go("/hackathon");
    if (ws.viewer() == null) return go("/register");
    return go(ws.viewer() instanceof Participant ? "/participant" : "/hackathon");
  }

  @GetMapping("/events/{slug}")
  ModelAndView event(@PathVariable String slug) {
    Participant viewer = ws.viewer() instanceof Participant p ? p : null;
    var page = events.publicPage(slug, viewer);
    Map<Long, Map<String, Answer>> answersByActivity = new LinkedHashMap<>();
    Map<Long, String> schemasByActivity = new LinkedHashMap<>();
    Map<Long, RosterEntry> registrationsByActivity = new LinkedHashMap<>();
    for (var activity : page.activities()) {
      schemasByActivity.put(activity.id(), forms.writeSchema(activity.details().formFields()));
      if (viewer != null && activity.joinedAt() != null) {
        answersByActivity.put(activity.id(), forms.parseAnswers(activity.answersJson()));
        store.registration(activity.id(), viewer.id())
            .ifPresent(reg -> registrationsByActivity.put(activity.id(), reg));
      }
    }
    return ws.page("campus-event", "Campus events", page.event().details().title(), null)
        .addObject("event", page.event())
        .addObject("activities", page.activities())
        .addObject("bulletins", events.bulletins(slug))
        .addObject("answersByActivity", answersByActivity)
        .addObject("schemasByActivity", schemasByActivity)
        .addObject("registrationsByActivity", registrationsByActivity)
        .addObject("now", clock.millis())
        .addObject("next", "/events/" + slug);
  }

  @GetMapping("/events/{slug}/activities/{activity}")
  ModelAndView singleActivity(@PathVariable String slug, @PathVariable long activity) {
    Participant viewer = ws.viewer() instanceof Participant p ? p : null;
    var page = events.publicPage(slug, viewer);
    var found = page.activities().stream()
        .filter(a -> a.id() == activity)
        .findFirst()
        .orElseThrow(() -> new CampusEventService.NotFound("Activity unavailable for this event."));
    Map<String, Answer> myAnswers = Map.of();
    RosterEntry myReg = null;
    if (viewer != null && found.joinedAt() != null) {
      myAnswers = forms.parseAnswers(found.answersJson());
      myReg = store.registration(found.id(), viewer.id()).orElse(null);
    }
    return ws.page("campus-activity-view", "Campus events", found.details().title(), page.event().details().title())
        .addObject("event", page.event())
        .addObject("activity", found)
        .addObject("myAns", myAnswers)
        .addObject("myReg", myReg)
        .addObject("now", clock.millis())
        .addObject("next", "/events/" + slug + "/activities/" + activity);
  }

  @GetMapping(value = "/events/{slug}/activities/{activity}/pass.png", produces = "image/png")
  @ResponseBody
  byte[] activityPass(@PathVariable String slug, @PathVariable long activity) {
    var actor = ws.require(Participant.class);
    var page = events.publicPage(slug, actor);
    var found = page.activities().stream()
        .filter(a -> a.id() == activity)
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity unavailable."));
    if (found.joinedAt() == null || found.passCode().isEmpty()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Register for this activity first.");
    }
    return PassQr.png(found.passCode());
  }

  @PostMapping("/events/{slug}/activities/{activity}/submit")
  ResponseEntity<Void> submit(@PathVariable String slug, @PathVariable long activity,
      @RequestParam org.springframework.web.multipart.MultipartFile submission,
      @RequestParam(value = "_version", required = false) String version,
      @RequestParam(defaultValue = "") String returnTo) {
    events.submit(ws.require(Participant.class), slug, activity, submission, version);
    ws.flash("Submission received.");
    return go("/events/" + slug + ("standalone".equals(returnTo) ? "/activities/" : "#activity-") + activity);
  }

  @PostMapping("/events/{slug}/activities/{activity}/join")
  ResponseEntity<Void> join(
      @PathVariable String slug,
      @PathVariable long activity,
      @RequestParam(defaultValue = "") String question,
      @RequestParam(defaultValue = "") String answer,
      @RequestParam(defaultValue = "") String teamName,
      @RequestParam(defaultValue = "") String teamMembers,
      @RequestParam(defaultValue = "") String returnTo,
      HttpServletRequest request) {
    String status = events.join(ws.require(Participant.class), slug, activity,
        question, answer, teamName, teamMembers, request);
    String message = switch (status) {
      case "WAITLISTED" -> "You have been added to the waitlist for this activity.";
      case "PENDING_REVIEW" -> "Registration submitted for organiser review.";
      case "REJECTED" -> "This registration was not selected. Review the organiser's decision.";
      default -> "You're registered for this activity.";
    };
    ws.flash(message);
    if ("standalone".equals(returnTo)) {
      return go("/events/" + slug + "/activities/" + activity);
    }
    return go("/events/" + slug + "#activity-" + activity);
  }

  @PostMapping("/events/{slug}/activities/{activity}/edit-response")
  ResponseEntity<Void> editResponse(
      @PathVariable String slug,
      @PathVariable long activity,
      @RequestParam(defaultValue = "") String question,
      @RequestParam(defaultValue = "") String answer,
      @RequestParam(defaultValue = "") String teamName,
      @RequestParam(defaultValue = "") String teamMembers,
      @RequestParam(defaultValue = "") String returnTo,
      HttpServletRequest request) {
    events.editResponse(ws.require(Participant.class), slug, activity,
        question, answer, teamName, teamMembers, request);
    ws.flash("Your registration response was updated.");
    if ("standalone".equals(returnTo)) {
      return go("/events/" + slug + "/activities/" + activity);
    }
    return go("/events/" + slug + "#activity-" + activity);
  }

  @PostMapping("/events/{slug}/activities/{activity}/withdraw")
  ResponseEntity<Void> withdraw(
      @PathVariable String slug,
      @PathVariable long activity,
      @RequestParam(value = "_version", required = false) String version,
      @RequestParam(defaultValue = "") String returnTo) {
    events.withdraw(ws.require(Participant.class), slug, activity, version);
    ws.flash("Your registration was withdrawn.");
    if ("standalone".equals(returnTo)) {
      return go("/events/" + slug + "/activities/" + activity);
    }
    return go("/events/" + slug + "#activity-" + activity);
  }

  @GetMapping("/participant/events")
  ModelAndView signups() {
    var actor = ws.require(Participant.class);
    return ws.page("campus-signups", "My registrations", "My registrations", null)
        .addObject("signups", events.signups(actor))
        .addObject("campusCerts", certs.campusForPerson(actor.id()));
  }
}
