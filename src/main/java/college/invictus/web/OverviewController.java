package college.invictus.web;

import college.invictus.data.EventStore;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.service.CampusEventService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class OverviewController {
  private final EventStore events;
  private final CampusEventService campusEvents;
  private final Clock clock;
  private final Workspace ws;
  private final EventTime time;

  public OverviewController(
      EventStore events, CampusEventService campusEvents, Clock clock, Workspace ws, EventTime time) {
    this.events = events;
    this.campusEvents = campusEvents;
    this.clock = clock;
    this.ws = ws;
    this.time = time;
  }

  @GetMapping("/")
  public ModelAndView home() {
    var event = events.event();
    var config = events.config();
    var homepage = campusEvents.homepage();
    var directory = campusEvents.directory();
    var counts = events.counts();
    boolean open = event.acceptingAt(clock.instant());
    var featured = directory.stream().filter(e -> e.slug().equals(homepage.banner())).findFirst().orElse(null);
    var campusList = directory.stream().limit(6).toList();
    var actor = ws.viewer();
    var page = ws.page("home", "Home", "Invictus Event Manager", null)
        .addObject("hackathon", event)
        .addObject("config", config)
        .addObject("open", open)
        .addObject("counts", counts)
        .addObject("homepage", homepage)
        .addObject("featured", featured)
        .addObject("campusEvents", campusList);
    boolean hasTeam = Boolean.TRUE.equals(page.getModel().get("hasTeam"));

    boolean highlight = event.active()
        && ("JUDGED".equals(homepage.banner())
            || ("DEFAULT".equals(homepage.banner()) && homepage.showFeature()));
    boolean secondary = event.active() && homepage.showFeature() && !highlight;
    String deadline = event.active()
        ? time.format(event.deadline(), "dd MMM yyyy · HH:mm") + " IST" : "";

    Map<String, Object> banner = null;
    if (featured != null) {
      List<Map<String, Object>> links = new ArrayList<>();
      links.add(link("View event & register", "/" + featured.slug(), false, "primary"));
      if (!featured.brochure().isEmpty()) {
        links.add(link("Brochure", "/files/" + featured.brochure(), true, "secondary"));
      }
      banner = new LinkedHashMap<>();
      banner.put("kind", "featured");
      banner.put("title", featured.details().title());
      banner.put("status", featured.details().category());
      banner.put("open", true);
      banner.put("date", time.formatMillis(featured.details().startsAt(), "dd MMM yyyy · HH:mm") + " IST");
      banner.put("venue", featured.details().venue());
      banner.put("cover", featured.banner().isEmpty() ? null : "/files/" + featured.banner() + "?inline=1");
      banner.put("links", links);
    } else if (highlight) {
      List<Map<String, Object>> links = new ArrayList<>();
      if (open && actor == null) {
        links.add(link("Register now",
            "JUDGED".equals(homepage.banner()) ? "/" + event.slug() : "/register", false, "primary"));
      }
      if (actor != null) {
        links.add(link(hasTeam && open ? "Team submission" : actor.deskLabel(),
            hasTeam && open ? "/submission" : actor.deskPath(), false, "primary"));
      }
      links.add(link("View hackathon", "/hackathon", false, "secondary"));
      banner = new LinkedHashMap<>();
      banner.put("kind", "judged");
      banner.put("title", event.title());
      banner.put("status", event.published() != null ? "Results published"
          : (open ? "Submissions open" : "Judging in progress"));
      banner.put("open", open);
      banner.put("date", "Deadline · " + deadline);
      banner.put("team", "Teams of " + config.minTeamSize() + "–" + config.maxTeamSize());
      banner.put("cover", event.banner().isEmpty() ? null : "/files/" + event.banner() + "?inline=1");
      banner.put("links", links);
    } else if ("DEFAULT".equals(homepage.banner())) {
      List<Map<String, Object>> links = new ArrayList<>();
      links.add(link("Browse campus events", "/events", false, "primary"));
      if (actor != null) {
        links.add(link(actor.deskLabel(), actor.deskPath(), false, "secondary"));
      }
      banner = new LinkedHashMap<>();
      banner.put("kind", "welcome");
      banner.put("title", "Invictus Event Manager");
      banner.put("status", "Campus");
      banner.put("open", true);
      banner.put("description", "Explore campus events and manage your registrations.");
      banner.put("links", links);
    }

    List<Map<String, Object>> metrics = null;
    if (event.active() && homepage.showCounts()) {
      metrics = eventMetrics(counts);
    }
    List<Map<String, Object>> eventItems = new ArrayList<>();
    for (var ev : campusList) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("href", "/events/" + ev.slug());
      item.put("title", ev.details().title());
      item.put("category", ev.details().category());
      item.put("venue", ev.details().venue());
      item.put("day", time.formatMillis(ev.details().startsAt(), "dd"));
      item.put("month", time.formatMillis(ev.details().startsAt(), "MMM"));
      item.put("time", time.formatMillis(ev.details().startsAt(), "HH:mm"));
      item.put("cover", ev.banner().isEmpty() ? null : "/files/" + ev.banner() + "?inline=1");
      eventItems.add(item);
    }
    Map<String, Object> homePayload = new LinkedHashMap<>();
    homePayload.put("banner", banner);
    homePayload.put("metrics", metrics);
    if (metrics != null) {
      homePayload.put("activity", events.recentActivity(clock.instant()));
      homePayload.put("competition", event.title());
    }
    homePayload.put("summary", highlight && homepage.showFeature() && !config.description().isEmpty()
        ? config.description() : null);
    homePayload.put("tracks", highlight && homepage.showFeature() ? config.tracks() : List.of());
    if (secondary) {
      Map<String, Object> sec = new LinkedHashMap<>();
      sec.put("title", event.title());
      sec.put("deadline", deadline);
      sec.put("open", open);
      sec.put("published", event.published() != null);
      homePayload.put("secondaryCompetition", sec);
    } else {
      homePayload.put("secondaryCompetition", null);
    }
    homePayload.put("events", eventItems);
    homePayload.put("canCreateEvent", actor instanceof Organiser);
    return page.addObject("homePayload", ws.writeJson(homePayload));
  }

  @GetMapping("/hackathon")
  public ModelAndView overview() {
    var event = events.event();
    if (!event.active()) throw new CampusEventService.NotFound("There is no active judged hackathon.");
    var config = events.config();
    boolean open = event.acceptingAt(clock.instant());
    var counts = events.counts();
    var schedule = events.schedule();
    var notices = events.bulletins().stream().limit(2).toList();
    var actor = ws.viewer();
    var page = ws.page("overview", "Hackathon", event.title(), null)
        .addObject("event", event)
        .addObject("config", config)
        .addObject("open", open)
        .addObject("counts", counts)
        .addObject("scheduleItems", schedule)
        .addObject("notices", notices);
    boolean hasTeam = Boolean.TRUE.equals(page.getModel().get("hasTeam"));

    Map<String, Object> primaryAction;
    if (actor == null && open) {
      primaryAction = link("Register for this hackathon", "/register", false, "primary");
    } else if (actor != null) {
      primaryAction = link(hasTeam && open ? "Team submission" : actor.deskLabel(),
          hasTeam && open ? "/submission" : actor.deskPath(), false, "primary");
    } else {
      primaryAction = link("View standings", "/leaderboard", false, "primary");
    }
    List<Map<String, Object>> secondaryActions = new ArrayList<>();
    secondaryActions.add(link(open ? "Browse teams" : "Project gallery",
        open ? "/teams" : "/projects", false, "secondary"));
    secondaryActions.add(link("Browse campus events", "/events", false, "secondary"));

    var imp = config.criterion("impact");
    var exe = config.criterion("execution");
    var ori = config.criterion("originality");
    List<String> eligibility = new ArrayList<>();
    if (config.requireWoman()) eligibility.add("At least one female member per team");
    if (config.teamLimit() != null) eligibility.add(config.teamLimit() + " teams maximum");

    List<Map<String, Object>> timeline = List.of(
        step("done", "Check-in opens", time.format(event.opens(), "dd MMM · h:mm a") + " IST", "Complete"),
        step(open ? "current" : "done", "Build sprint", "Teams design, build and submit", open ? "In progress" : "Complete"),
        step(open ? "" : "done", "Submission deadline", time.format(event.deadline(), "dd MMM · h:mm a") + " IST", open ? "Upcoming" : "Complete"),
        step(event.published() != null ? "done" : (open ? "" : "current"), "Results & certificates",
            event.published() == null ? (open ? "After panel review" : "Judging & publication in progress")
                : time.format(event.published(), "dd MMM · h:mm a") + " IST",
            event.published() == null ? (open ? "Pending" : "In progress") : "Published")
    );

    List<Map<String, Object>> sessions = new ArrayList<>();
    for (int i = 0; i < Math.min(3, schedule.size()); i++) {
      var item = schedule.get(i);
      Map<String, Object> s = new LinkedHashMap<>();
      s.put("title", item.title());
      s.put("kind", item.kind());
      s.put("time", time.format(item.startsAt(), "dd MMM · HH:mm") + " IST");
      s.put("location", item.location());
      s.put("description", item.description());
      sessions.add(s);
    }

    List<Map<String, Object>> noticeList = new ArrayList<>();
    for (var n : notices) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("category", n.category());
      item.put("title", n.title());
      item.put("body", n.body());
      item.put("posted", time.format(n.posted(), "dd MMM · h:mm a"));
      noticeList.add(item);
    }

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("title", event.title());
    payload.put("status", event.published() != null ? "Results published"
        : (open ? "Build sprint live" : "Judging in progress"));
    payload.put("open", open);
    payload.put("published", event.published() != null);
    payload.put("description", !config.description().isEmpty()
        ? config.description()
        : (open ? "Find teammates, build your prototype and submit your project before the deadline."
            : "Explore team projects and follow the final standings."));
    payload.put("tracks", config.tracks());
    payload.put("deadlineMs", event.deadline().toEpochMilli());
    payload.put("deadlineText", time.format(event.deadline(), "dd MMM yyyy · HH:mm") + " IST");
    payload.put("venue", event.venue());
    payload.put("rubricText", imp.weight() + "% " + imp.label() + " · "
        + exe.weight() + "% " + exe.label() + " · " + ori.weight() + "% " + ori.label());
    payload.put("eligibility", eligibility);
    payload.put("teamSizeText", config.minTeamSize() + "–" + config.maxTeamSize() + " members · Deck: " + config.deckPolicy().label());
    payload.put("cover", event.banner().isEmpty() ? null : "/files/" + event.banner() + "?inline=1");
    payload.put("brochureHref", event.brochure().isEmpty() ? null : "/files/" + event.brochure());
    payload.put("primaryAction", primaryAction);
    payload.put("secondaryActions", secondaryActions);
    payload.put("metrics", eventMetrics(counts));
    payload.put("timeline", timeline);
    payload.put("sessions", sessions);
    payload.put("notices", noticeList);
    return page.addObject("hackathonPayload", ws.writeJson(payload));
  }

  private static List<Map<String, Object>> eventMetrics(EventStore.Counts counts) {
    return List.of(
        metric("Participants", counts.participants(), "participants", "violet"),
        metric("Teams formed", counts.teams(), "teams", "blue"),
        metric("Checked in", counts.checked(), "checked", "mint"),
        metric("Projects submitted", counts.projects(), "projects", "orange"));
  }

  private static Map<String, Object> metric(String label, int value, String icon, String tone) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("label", label);
    m.put("value", value);
    m.put("icon", icon);
    m.put("tone", tone);
    return m;
  }

  private static Map<String, Object> link(String label, String href, boolean download, String variant) {
    Map<String, Object> l = new LinkedHashMap<>();
    l.put("label", label);
    l.put("href", href);
    l.put("download", download);
    l.put("variant", variant);
    return l;
  }

  private static Map<String, Object> step(String state, String label, String detail, String badge) {
    Map<String, Object> s = new LinkedHashMap<>();
    s.put("state", state);
    s.put("label", label);
    s.put("detail", detail);
    s.put("badge", badge);
    return s;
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
