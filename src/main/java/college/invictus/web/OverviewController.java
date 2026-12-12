package college.invictus.web;

import college.invictus.data.EventStore;
import college.invictus.service.CampusEventService;
import java.time.Clock;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class OverviewController {
  private final EventStore events;
  private final CampusEventService campusEvents;
  private final Clock clock;
  private final Workspace ws;

  public OverviewController(
      EventStore events, CampusEventService campusEvents, Clock clock, Workspace ws) {
    this.events = events;
    this.campusEvents = campusEvents;
    this.clock = clock;
    this.ws = ws;
  }

  @GetMapping("/")
  public ModelAndView home() {
    var event = events.event();
    var homepage = campusEvents.homepage();
    var directory = campusEvents.directory();
    var featured = directory.stream().filter(e -> e.slug().equals(homepage.banner())).findFirst().orElse(null);
    return ws.page("home", "Home", "Invictus Event Manager", null)
        .addObject("hackathon", event)
        .addObject("config", events.config())
        .addObject("open", event.acceptingAt(clock.instant()))
        .addObject("counts", events.counts())
        .addObject("homepage", homepage)
        .addObject("featured", featured)
        .addObject("campusEvents", directory.stream().limit(6).toList());
  }

  @GetMapping("/hackathon")
  public ModelAndView overview() {
    var event = events.event();
    if (!event.active()) throw new CampusEventService.NotFound("There is no active judged hackathon.");
    return ws.page("overview", "Hackathon", event.title(), null)
        .addObject("event", event)
        .addObject("config", events.config())
        .addObject("open", event.acceptingAt(clock.instant()))
        .addObject("counts", events.counts())
        .addObject("scheduleItems", events.schedule())
        .addObject("notices", events.bulletins().stream().limit(2).toList());
  }

  @GetMapping("/schedule")
  public ModelAndView schedule() {
    var event = events.event();
    return ws.page(
            "schedule",
            "Schedule",
            "Event schedule",
            "All times are in India Standard Time (UTC+05:30).")
        .addObject("event", event)
        .addObject("config", events.config())
        .addObject("scheduleItems", events.schedule())
        .addObject("open", event.acceptingAt(clock.instant()));
  }

  @GetMapping("/announcements")
  public ModelAndView notices() {
    return ws.page(
            "announcements", "Announcements", "Announcements", "Updates from the organising desk.")
        .addObject("notices", events.bulletins());
  }
}
