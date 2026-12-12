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
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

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

  public Workspace(HttpServletRequest request, Directory directory, EventTime time, Clock clock, EventStore events) {
    this.events = events;
    this.request = request;
    this.directory = directory;
    this.time = time;
    this.clock = clock;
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
    return path != null && CAMPUS_PATH.matcher(path).matches() ? path : null;
  }

  public ModelAndView page(String template, String section, String title, String subtitle) {
    var session = request.getSession();
    if (session.getAttribute("token") == null)
      session.setAttribute("token", UUID.randomUUID().toString());
    var page = new ModelAndView("workspace");
    var actor = viewer();
    page.addObject("judged", events.event());
    page.addObject("template", template);
    page.addObject("section", section);
    page.addObject("title", title);
    page.addObject("subtitle", subtitle);
    page.addObject("viewer", actor);
    page.addObject("canOrganise", actor instanceof Organiser);
    page.addObject("isAdmin", actor instanceof Admin);
    page.addObject(
        "hasTeam",
        actor instanceof Participant
            && directory.member(actor.id()).teamId() != null);
    page.addObject("csrf", session.getAttribute("token"));
    page.addObject("time", time);
    page.addObject("eventToday", EventTime.dateInIst(clock.instant()).toString());
    page.addObject("flash", session.getAttribute("flash"));
    // Keep the flash message for the page the user will actually see.
    if (!"preview".equals(request.getHeader("X-Invictus-Form"))) session.removeAttribute("flash");
    return page;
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
