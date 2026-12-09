package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.domain.Account;
import college.invictus.domain.Participant;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

/** Request-local identity, access checks and the shared page model. */
@Component
@RequestScope
public class Workspace {
  private final HttpServletRequest request;
  private final Directory directory;
  private final EventTime time;

  public Workspace(HttpServletRequest request, Directory directory, EventTime time) {
    this.request = request;
    this.directory = directory;
    this.time = time;
  }

  public Account viewer() {
    var session = request.getSession(false);
    if (session == null || !(session.getAttribute("identity") instanceof Long id)) return null;
    return directory.byId(id).orElse(null);
  }

  public <T extends Account> T require(Class<T> role) {
    var actor = viewer();
    if (!role.isInstance(actor))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign in with the appropriate role.");
    return role.cast(actor);
  }

  public void signIn(Account actor) {
    request.getSession().invalidate();
    request.getSession(true).setAttribute("identity", actor.id());
  }

  public void signOut() {
    request.getSession().invalidate();
  }

  public ModelAndView page(String template, String section, String title, String subtitle) {
    var session = request.getSession();
    if (session.getAttribute("token") == null)
      session.setAttribute("token", UUID.randomUUID().toString());
    var page = new ModelAndView("workspace");
    var actor = viewer();
    page.addObject("template", template);
    page.addObject("section", section);
    page.addObject("title", title);
    page.addObject("subtitle", subtitle);
    page.addObject("viewer", actor);
    page.addObject(
        "hasTeam",
        actor instanceof Participant
            && directory.member(actor.id()).teamId() != null);
    page.addObject("csrf", session.getAttribute("token"));
    page.addObject("time", time);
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
