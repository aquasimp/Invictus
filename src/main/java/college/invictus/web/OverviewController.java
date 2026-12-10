package college.invictus.web;

import college.invictus.data.EventStore;
import java.time.Clock;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class OverviewController {
  private final EventStore events;
  private final Clock clock;
  private final Workspace ws;

  public OverviewController(EventStore events, Clock clock, Workspace ws) {
    this.events = events;
    this.clock = clock;
    this.ws = ws;
  }

  @GetMapping("/")
  public ModelAndView home() {
    return ws.page("home", "Home", "Invictus Event Manager", null)
        .addObject("hackathon", events.event());
  }

  @GetMapping("/hackathon")
  public ModelAndView overview() {
    var event = events.event();
    return ws.page("overview", "Hackathon", event.title(), null)
        .addObject("event", event)
        .addObject("open", event.acceptingAt(clock.instant()))
        .addObject("counts", events.counts())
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
        .addObject("open", event.acceptingAt(clock.instant()));
  }

  @GetMapping("/announcements")
  public ModelAndView notices() {
    return ws.page(
            "announcements", "Announcements", "Announcements", "Updates from the organising desk.")
        .addObject("notices", events.bulletins());
  }
}
