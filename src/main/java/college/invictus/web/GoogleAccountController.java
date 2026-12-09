package college.invictus.web;

import static college.invictus.web.Workspace.go;
import static college.invictus.web.Workspace.invalidAuth;

import college.invictus.domain.EventRuleException;
import college.invictus.domain.Rules;
import college.invictus.service.PeopleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

@Controller
class GoogleAccountController {
  private static final String CONFIRM = "/login/google/confirm";
  private static final String LINK = "googleLink";
  private static final String ERROR = "googleError";
  private static final String RESTART = "Start with Google again to link your account.";
  private static final Duration LINK_WINDOW = Duration.ofMinutes(5);
  private static final int LINK_ATTEMPTS = 3;

  private record PendingLink(String subject, String email, Instant expires, int attemptsLeft) {}

  private final Workspace workspace;
  private final PeopleService people;
  private final GoogleOAuthConfiguration google;
  private final Clock clock;

  GoogleAccountController(
      Workspace workspace, PeopleService people, GoogleOAuthConfiguration google, Clock clock) {
    this.workspace = workspace;
    this.people = people;
    this.google = google;
    this.clock = clock;
  }

  String finishSignIn(HttpServletRequest request, Authentication authentication) {
    if (!(authentication.getPrincipal() instanceof OidcUser user)
        || !Boolean.TRUE.equals(user.getIdToken().getEmailVerified())) {
      return fail(request, "Use a Google account with a verified email address.");
    }

    try {
      var token = user.getIdToken();
      String email = Rules.email(token.getEmail());
      String subject = token.getSubject();
      var account = people.signInWithGoogle(subject, email, token.getFullName());
      if (account.isPresent()) {
        workspace.signIn(account.get());
        return account.get().deskPath();
      }

      var session = request.getSession();
      session.removeAttribute(ERROR);
      session.setAttribute(LINK,
          new PendingLink(subject, email, clock.instant().plus(LINK_WINDOW), LINK_ATTEMPTS));
      return CONFIRM;
    } catch (EventRuleException problem) {
      return fail(request, problem.getMessage());
    }
  }

  String fail(HttpServletRequest request, String message) {
    var session = request.getSession();
    session.removeAttribute(LINK);
    session.setAttribute(ERROR, message);
    return "/login";
  }

  static String resetForLogin(HttpSession session) {
    if (session == null) return null;
    var error = session.getAttribute(ERROR);
    session.removeAttribute(ERROR);
    session.removeAttribute(LINK);
    return error instanceof String message ? message : null;
  }

  @GetMapping(CONFIRM)
  public Object confirm(HttpServletRequest request) {
    var link = pendingLink(request.getSession(false), false);
    if (link == null) return go(fail(request, RESTART));
    return linkPage(link);
  }

  @PostMapping(CONFIRM)
  public Object link(HttpServletRequest request, @RequestParam String password) {
    var link = pendingLink(request.getSession(false), true);
    if (link == null) return go(fail(request, RESTART));

    try {
      var participant = people.linkGoogle(link.subject(), link.email(), password);
      workspace.signIn(participant);
      workspace.flash("Google is now linked to your Invictus account.");
      return go(participant.deskPath());
    } catch (EventRuleException problem) {
      if (link.attemptsLeft() > 1) return invalidAuth(linkPage(link), problem.getMessage());
      return go(fail(request, problem.getMessage()));
    }
  }

  private ModelAndView linkPage(PendingLink link) {
    return workspace.authPage("google-link", "Link your account",
            "Confirm your Invictus password to use Google with your existing participant account.")
        .addObject("emailValue", link.email());
  }

  private PendingLink pendingLink(HttpSession session, boolean reserveAttempt) {
    if (!google.enabled() || session == null) return null;
    // Reserve an attempt before checking the password so two tabs share the same limit.
    synchronized (session) {
      if (!(session.getAttribute(LINK) instanceof PendingLink link)) return null;
      if (!clock.instant().isBefore(link.expires())) {
        session.removeAttribute(LINK);
        return null;
      }
      if (reserveAttempt) {
        int remaining = link.attemptsLeft() - 1;
        if (remaining == 0) session.removeAttribute(LINK);
        else session.setAttribute(LINK,
            new PendingLink(link.subject(), link.email(), link.expires(), remaining));
      }
      return link;
    }
  }
}
