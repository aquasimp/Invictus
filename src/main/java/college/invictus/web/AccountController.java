package college.invictus.web;

import static college.invictus.web.Workspace.go;
import static college.invictus.web.Workspace.invalidAuth;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Account;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Participant;
import college.invictus.service.FormService;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.TeamSelection;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class AccountController {
  private final Workspace ws;
  private final PeopleService service;
  private final Directory directory;
  private final EventStore events;
  private final FormService forms;
  private final SocialProviders providers;
  private final Clock clock;

  public AccountController(
      Workspace ws,
      PeopleService service,
      Directory directory,
      EventStore events,
      FormService forms,
      SocialProviders providers,
      Clock clock) {
    this.ws = ws;
    this.service = service;
    this.directory = directory;
    this.events = events;
    this.forms = forms;
    this.providers = providers;
    this.clock = clock;
  }

  @GetMapping("/login")
  public ModelAndView login(@RequestParam(required = false) String next) {
    return loginPage(Workspace.campusDestination(next));
  }

  private ModelAndView loginPage(String next) {
    var options = providers.options();
    return ws.authPage("login", "Sign in", options.isEmpty()
            ? "Enter your user ID and password to access Invictus."
            : "Choose how to sign in to Invictus.")
        .addObject("providers", options)
        .addObject("next", next);
  }

  @GetMapping("/register")
  public Object register(@RequestParam(required = false) String next,
      @RequestParam(required = false) Long team, @RequestParam(required = false) String signup,
      HttpSession session) {
    if (signup == null) return registerPage(Workspace.campusDestination(next), team, null);
    try {
      var profile = SocialController.Profile.require(session, signup, null, clock);
      return registerPage(profile.next(), profile.team(), profile);
    } catch (EventRuleException problem) {
      ws.flash(problem.getMessage());
      return go("/login");
    }
  }

  private ModelAndView registerPage(String next, Long team, SocialController.Profile profile) {
    if (next == null && !events.event().active()) next = "/events";
    var page = ws.authPage("register", "Join Invictus", next == null
            ? "Create a participant account to get your check-in pass."
            : next.startsWith("/explore") ? "Save opportunities, build your profile and apply."
            : "Create one account to register for campus activities.")
        .addObject("next", next)
        .addObject("providers", providers.options());
    if (profile != null) {
      page.addObject("signup", profile.key());
      page.addObject("emailValue", profile.identity().email());
      page.addObject("nameValue", profile.identity().name());
    }
    if (next == null) {
      var config = events.config();
      page.addObject("teamValue", team);
      page.addObject("openTeams", directory.openTeams(team));
      page.addObject("config", config);
      page.addObject("regSchemaJson", forms.writeSchema(config.registrationForm()));
      page.addObject("teamSchemaJson", forms.writeSchema(config.teamForm()));
    }
    return page;
  }

  @PostMapping("/register")
  public Object register(
      @RequestParam String name,
      @RequestParam(defaultValue = "") String email,
      @RequestParam(defaultValue = "") String password,
      @RequestParam(required = false) String signup,
      @RequestParam(defaultValue = "") String skills,
      @RequestParam(defaultValue = "") String college,
      @RequestParam(required = false) Long team,
      @RequestParam(defaultValue = "0") int teammates,
      @RequestParam(defaultValue = "") String teamName,
      @RequestParam(defaultValue = "") String track,
      @RequestParam(defaultValue = "false") boolean inviteOnly,
      @RequestParam(defaultValue = "") String inviteCode,
      @RequestParam(required = false) String next,
      HttpServletRequest request) {
    String destination = Workspace.campusDestination(next);
    SocialController.Profile profile = null;
    if (signup != null) {
      try {
        profile = SocialController.Profile.require(request.getSession(), signup, null, clock);
        destination = profile.next();
        email = profile.identity().email();
      } catch (EventRuleException problem) {
        ws.flash(problem.getMessage());
        return go("/login");
      }
    }
    try {
      if (destination == null && !events.event().active()) {
        if (request.getParameter("_version") != null)
          throw new EventRuleException("This hackathon is no longer active. Review the current events.");
        destination = "/events";
      }
      var selection = destination == null
          ? new TeamSelection(team, teammates, teamName, track, inviteOnly, inviteCode) : null;
      var account = profile == null
          ? service.register(name, email, password, skills, college, selection, request)
          : service.registerSocial(profile.identity(), name, skills, college, selection, request);
      ws.signIn(account, 0);
      ws.flash(destination == null ? "Registration complete. Your check-in pass is ready."
          : destination.startsWith("/explore") ? "Account created. Welcome to Invictus."
          : "Account created. Choose an activity to register.");
      return go(destination == null ? account.deskPath() : destination);
    } catch (EventRuleException problem) {
      return invalidAuth(registerPage(destination, team, profile), problem.getMessage())
          .addObject("nameValue", name)
          .addObject("emailValue", email)
          .addObject("collegeValue", college)
          .addObject("inviteOnlyValue", inviteOnly)
          .addObject("teammatesValue", teammates)
          .addObject("teamNameValue", teamName)
          .addObject("trackValue", track)
          .addObject("skillsValue", skills);
    }
  }

  @PostMapping("/login")
  public Object login(
      @RequestParam String email, @RequestParam String password,
      @RequestParam(required = false) String next) {
    String destination = Workspace.campusDestination(next);
    try {
      var login = service.signIn(email, password);
      ws.signIn(login.account(), login.version());
      return go(destination == null ? login.account().deskPath() : destination);
    } catch (EventRuleException problem) {
      return invalidAuth(loginPage(destination), problem.getMessage())
          .addObject("emailValue", email);
    }
  }

  @GetMapping("/account/password")
  public ModelAndView password(@RequestParam(required = false) String link, HttpSession session) {
    var actor = ws.require(Account.class);
    var page = ws.page("password", "Sign-in methods", "Sign-in methods", null)
        .addObject("hasPassword", directory.credentials(actor.email()).orElseThrow().hash() != null);
    if (actor instanceof Participant) {
      page.addObject("providers", providers.options());
      page.addObject("linked", directory.linkedProviders(actor.id()));
      if (link != null) {
        try {
          page.addObject("pending", SocialController.Profile.require(session, link, actor.id(), clock));
        } catch (EventRuleException problem) {
          page.addObject("flash", problem.getMessage());
        }
      }
    }
    return page;
  }

  @PostMapping("/account/password")
  public ResponseEntity<Void> password(@RequestParam String current, @RequestParam String password) {
    service.changePassword(ws.require(Account.class), current, password);
    ws.signOut();
    ws.flash("Password changed. Sign in with your new password.");
    return go("/login");
  }

  @PostMapping("/logout")
  public ResponseEntity<Void> logout() {
    ws.signOut();
    return go("/");
  }
}
