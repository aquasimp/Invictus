package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Account;
import college.invictus.domain.Admin;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import tools.jackson.databind.json.JsonMapper;

/** Request-local identity, access checks and the shared page model. */
@Component
@RequestScope
public class Workspace {
  private record SessionIdentity(long id, long version) {}
  private static final Pattern CAMPUS_PATH = Pattern.compile(
      "/events(?:/[a-z0-9-]{1,80}(?:/activities/[0-9]{1,19}|#activity-[0-9]{1,19})?)?");
  private final HttpServletRequest request;
  private final Directory directory;
  private final EventTime time;
  private final EventStore events;
  private final Clock clock;
  private final JsonMapper json;

  public Workspace(HttpServletRequest request, Directory directory, EventTime time, Clock clock,
                   EventStore events, JsonMapper json) {
    this.events = events;
    this.request = request;
    this.directory = directory;
    this.time = time;
    this.clock = clock;
    this.json = json;
  }

  public String writeJson(Object value) {
    return json.writeValueAsString(value);
  }

  public Account viewer() {
    var session = request.getSession(false);
    if (session == null || !(session.getAttribute("identity") instanceof SessionIdentity identity)) return null;
    return directory.signedIn(identity.id(), identity.version()).orElse(null);
  }

  public <T extends Account> T require(Class<T> role) {
    var actor = viewer();
    if (!role.isInstance(actor))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign in with the appropriate role.");
    return role.cast(actor);
  }

  public void signIn(Account actor, long version) {
    request.getSession().invalidate();
    request.getSession(true).setAttribute("identity", new SessionIdentity(actor.id(), version));
  }

  public void signOut() {
    request.getSession().invalidate();
  }

  static String campusDestination(String path) {
    if (path != null && path.matches("/explore(?:/(?:learn|people|activity|studio|inbox|profile|showcase|code|interview|integrations|(?:item|person|chat|studio|code|interview)/[a-z0-9-]{1,100}))?"))
      return path;
    return path != null && CAMPUS_PATH.matcher(path).matches() ? path : null;
  }

  public ModelAndView page(String template, String section, String title, String subtitle) {
    var session = request.getSession();
    if (session.getAttribute("token") == null)
      session.setAttribute("token", UUID.randomUUID().toString());
    var page = new ModelAndView("workspace");
    var actor = viewer();
    var judged = events.event();
    boolean canOrganise = actor instanceof Organiser;
    boolean isAdmin = actor instanceof Admin;
    boolean hasTeam = actor instanceof Participant
        && directory.member(actor.id()).teamId() != null;
    String csrf = (String) session.getAttribute("token");
    String path = request.getRequestURI();
    page.addObject("judged", judged);
    page.addObject("template", template);
    page.addObject("section", section);
    page.addObject("title", title);
    page.addObject("subtitle", subtitle);
    page.addObject("viewer", actor);
    page.addObject("canOrganise", canOrganise);
    page.addObject("isAdmin", isAdmin);
    page.addObject("hasTeam", hasTeam);
    page.addObject("csrf", csrf);
    page.addObject("time", time);
    page.addObject("eventToday", EventTime.dateInIst(clock.instant()).toString());
    page.addObject("flash", session.getAttribute("flash"));
    // Keep the flash message for the page the user will actually see.
    if (!"preview".equals(request.getHeader("X-Invictus-Form"))) session.removeAttribute("flash");
    page.addObject("shellPayload", buildShellPayload(
        template, section, title, subtitle, judged.active(), actor,
        canOrganise, isAdmin, hasTeam, csrf, path));
    return page;
  }

  private String buildShellPayload(
      String template, String section, String title, String subtitle,
      boolean judgedActive, Account actor, boolean canOrganise, boolean isAdmin,
      boolean hasTeam, String csrf, String path) {
    List<Map<String, Object>> nav = new ArrayList<>();
    addNav(nav, "/", "Home", "Invictus", "home", section, path);
    addNav(nav, "/explore", "Explore", "Invictus", "compass", section, path);
    addNav(nav, "/explore/learn", "Learn & practice", "Invictus", "learn", section, path);
    addNav(nav, "/explore/people", "Find teammates", "Invictus", "people", section, path);
    if (canOrganise) addNav(nav, "/explore/studio", "Host studio", "Invictus", "desk", section, path);
    if (actor != null) {
      addNav(nav, "/explore/activity", "My activity", "Invictus", "saved", section, path);
      addNav(nav, "/explore/inbox", "Inbox", "Invictus", "inbox", section, path);
    }
    addNav(nav, "/events", "Campus events", "Campus", "calendar", section, path);
    if (canOrganise) {
      addNav(nav, "/organiser/events", "Manage campus events", "Campus", "settings", section, path);
    }
    if (actor != null && "Participant".equals(actor.roleLabel())) {
      addNav(nav, "/participant/events", "My registrations", "Campus", "check", section, path);
    }
    if (judgedActive) {
      addNav(nav, "/hackathon", "Hackathon", "Competition", "trophy", section, path);
      addNav(nav, "/teams", "Teams", "Competition", "teams", section, path);
      addNav(nav, "/projects", "Projects", "Competition", "projects", section, path);
      addNav(nav, "/leaderboard", "Leaderboard", "Competition", "medal", section, path);
      addNav(nav, "/schedule", "Schedule", "Event desk", "schedule", section, path);
      addNav(nav, "/announcements", "Announcements", "Event desk", "bell", section, path);
    }
    addNav(nav, "/certificates", "Certificates", judgedActive ? "Event desk" : "Campus", "award", section, path);
    if (actor != null) {
      addNav(nav, actor.deskPath(), actor.deskLabel(), "My account", isAdmin ? "admin" : "desk", section, path);
      if (isAdmin) {
        addNav(nav, "/organiser", "Organiser desk", "My account", "flag", section, path);
      }
      addNav(nav, "/account/password", "Sign-in methods", "My account", "shield", section, path);
      if (hasTeam) {
        addNav(nav, "/submission", "Team submission", "My account", "bolt", section, path);
      }
      if (canOrganise && judgedActive) {
        addNav(nav, "/organiser/event", "Event & deadline", "My account", "clock", section, path);
        addNav(nav, "/organiser/forms", "Form studio", "My account", "clipboard", section, path);
        addNav(nav, "/organiser/responses", "Form responses", "My account", "responses", section, path);
        addNav(nav, "/organiser/results", "Results gate", "My account", "results", section, path);
      }
    }
    boolean exactPathMatch = nav.stream().anyMatch(item -> path.equals(item.get("href")));
    if (exactPathMatch) {
      for (var item : nav) {
        item.put("current", path.equals(item.get("href")));
      }
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("page", template);
    payload.put("section", section);
    payload.put("title", title);
    payload.put("subtitle", subtitle);
    payload.put("judgedActive", judgedActive);
    payload.put("canOrganise", canOrganise);
    payload.put("isAdmin", isAdmin);
    payload.put("hasTeam", hasTeam);
    int notices = judgedActive ? events.bulletins().size() : 0;
    payload.put("hasAnnouncements", notices > 0);
    payload.put("announcementCount", notices);
    payload.put("csrf", csrf);
    if (actor != null) {
      String name = actor.name() == null ? "" : actor.name();
      String initial = name.isEmpty() ? "U" : name.substring(0, 1).toUpperCase(Locale.ROOT);
      Map<String, Object> user = new LinkedHashMap<>();
      user.put("name", name);
      user.put("role", actor.roleLabel());
      user.put("initial", initial);
      user.put("deskPath", actor.deskPath());
      user.put("deskLabel", actor.deskLabel());
      payload.put("user", user);
    } else {
      payload.put("user", null);
    }
    payload.put("nav", nav);
    return writeJson(payload);
  }

  private static void addNav(
      List<Map<String, Object>> nav, String href, String label,
      String group, String icon, String section, String path) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("href", href);
    item.put("label", label);
    item.put("group", group);
    item.put("icon", icon);
    item.put("current", label.equals(section) || href.equals(path));
    nav.add(item);
  }

  public void flash(String message) {
    request.getSession().setAttribute("flash", message);
  }

  ModelAndView authPage(String template, String title, String subtitle) {
    var page = page(template, title, title, subtitle);
    page.setViewName("auth");
    return page;
  }

  static ModelAndView invalidAuth(ModelAndView page, String message) {
    page.setStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    return page.addObject("authError", message);
  }

  public static ResponseEntity<Void> go(String path) {
    return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(path)).build();
  }
}
