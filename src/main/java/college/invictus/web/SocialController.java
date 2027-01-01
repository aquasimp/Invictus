package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.domain.EventRuleException;
import college.invictus.domain.Participant;
import college.invictus.domain.SocialIdentity;
import college.invictus.service.PeopleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Controller
class SocialController {
  private static final String FLOW = "socialFlow";
  private static final String PROFILE = "socialProfile";
  private static final String SETTINGS = "/account/password";
  private static final String RETRY = "Sign-in did not finish. Try again or choose another method.";

  private record Flow(String provider, OAuth2AuthorizationRequest authorization, Instant expires,
                      String next, boolean hackathon, Long team, Long linkAccount) {}

  record Profile(String key, SocialIdentity identity, Instant expires, String next, Long team, Long linkAccount) {
    static Profile require(HttpSession session, String key, Long accountId, Clock clock) {
      if (session.getAttribute(PROFILE) instanceof Profile profile && profile.key.equals(key)
          && java.util.Objects.equals(profile.linkAccount, accountId) && clock.instant().isBefore(profile.expires))
        return profile;
      throw new EventRuleException("This sign-in has expired. Start again.");
    }
  }

  private final Workspace ws;
  private final PeopleService people;
  private final SocialProviders providers;
  private final Clock clock;

  SocialController(Workspace ws, PeopleService people, SocialProviders providers, Clock clock) {
    this.ws = ws;
    this.people = people;
    this.providers = providers;
    this.clock = clock;
  }

  @GetMapping("/oauth2/authorization/{provider}")
  ResponseEntity<Void> begin(@PathVariable String provider, @RequestParam(required = false) String next,
      @RequestParam(required = false) Long team, @RequestParam(defaultValue = "false") boolean hackathon,
      @RequestParam(defaultValue = "false") boolean link, HttpServletRequest request) {
    Long account = link ? ws.require(Participant.class).id() : null;
    var authorization = providers.begin(request, provider);
    var session = request.getSession();
    session.removeAttribute(PROFILE);
    session.setAttribute(FLOW, new Flow(provider, authorization, clock.instant().plusSeconds(600),
        Workspace.campusDestination(next), hackathon, hackathon ? team : null, account));
    return go(authorization.getAuthorizationRequestUri());
  }

  @GetMapping("/login/oauth2/code/{provider}")
  ResponseEntity<Void> callback(@PathVariable String provider, @RequestParam(required = false) String code,
      @RequestParam(required = false) String state, @RequestParam(required = false) String error,
      HttpSession session) {
    Flow flow;
    synchronized (session) {
      if (!(session.getAttribute(FLOW) instanceof Flow started) || !started.provider.equals(provider)
          || !started.authorization.getState().equals(state)) {
        ws.flash(RETRY);
        return go("/login");
      }
      flow = started;
      session.removeAttribute(FLOW);
    }
    String fallback = flow.linkAccount != null ? SETTINGS : loginPath(flow.next);
    if (error != null || code == null || code.isBlank() || !clock.instant().isBefore(flow.expires)) {
      ws.flash("access_denied".equals(error) ? "Sign-in cancelled." : RETRY);
      return go(fallback);
    }
    try {
      var identity = providers.verify(provider, flow.authorization, code, state);
      if (flow.linkAccount == null) {
        var login = people.socialLogin(identity);
        if (login.isPresent()) {
          var user = login.get();
          ws.signIn(user.account(), user.version());
          return go(flow.next != null ? flow.next : user.account().deskPath()
              + (flow.team == null ? "" : "?team=" + flow.team));
        }
      } else if (ws.require(Participant.class).id() != flow.linkAccount) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
      }
      // Only the server-side profile can supply the signup email and provider ID.
      String key = UUID.randomUUID().toString();
      var profile = new Profile(key, identity, clock.instant().plusSeconds(900),
          flow.next == null && !flow.hackathon ? "/events" : flow.next, flow.team, flow.linkAccount);
      session.setAttribute(PROFILE, profile);
      return go(flow.linkAccount == null ? "/register?signup=" + key : SETTINGS + "?link=" + key);
    } catch (EventRuleException problem) {
      ws.flash(problem.getMessage());
    } catch (AuthenticationException | OAuth2AuthorizationException | RestClientException problem) {
      ws.flash(RETRY);
    }
    return go(fallback);
  }

  @PostMapping("/account/link")
  ResponseEntity<Void> link(@RequestParam String key, HttpSession session) {
    var actor = ws.require(Participant.class);
    try {
      var profile = Profile.require(session, key, actor.id(), clock);
      session.removeAttribute(PROFILE);
      people.linkProvider(actor, profile.identity);
      ws.flash("Sign-in method linked.");
    } catch (EventRuleException problem) {
      ws.flash(problem.getMessage());
    }
    return go(SETTINGS);
  }

  private String loginPath(String next) {
    return next == null ? "/login" : UriComponentsBuilder.fromPath("/login").queryParam("next", next)
        .build().encode().toUriString();
  }
}
