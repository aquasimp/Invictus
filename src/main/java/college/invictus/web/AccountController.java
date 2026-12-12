package college.invictus.web;

import static college.invictus.web.Workspace.go;
import static college.invictus.web.Workspace.invalidAuth;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Account;
import college.invictus.domain.EventRuleException;
import college.invictus.service.FormService;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.TeamSelection;
import jakarta.servlet.http.HttpServletRequest;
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

  public AccountController(
      Workspace ws,
      PeopleService service,
      Directory directory,
      EventStore events,
      FormService forms) {
    this.ws = ws;
    this.service = service;
    this.directory = directory;
    this.events = events;
    this.forms = forms;
  }

  @GetMapping("/login")
  public ModelAndView login(@RequestParam(required = false) String next) {
    return loginPage(Workspace.campusDestination(next));
  }

  private ModelAndView loginPage(String next) {
    return ws.authPage("login", "Sign in", "Enter your user ID and password to access Invictus.")
        .addObject("next", next);
  }

  @GetMapping("/register")
  public ModelAndView register(@RequestParam(required = false) String next,
      @RequestParam(required = false) Long team) {
    return registerPage(Workspace.campusDestination(next), team);
  }

  private ModelAndView registerPage(String next, Long team) {
    if (next == null && !events.event().active()) next = "/events";
    var page = ws.authPage("register", "Join Invictus", next == null
            ? "Create a participant account to get your check-in pass."
            : "Create one account to register for campus activities.")
        .addObject("next", next);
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
      @RequestParam String email,
      @RequestParam String password,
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
    try {
      if (destination == null && !events.event().active()) destination = "/events";
      var account = destination == null
          ? service.register(name, email, password, skills, college,
              new TeamSelection(team, teammates, teamName, track, inviteOnly, inviteCode), request)
          : service.registerCampus(name, email, password);
      ws.signIn(account, 0);
      ws.flash(destination == null ? "Registration complete. Your check-in pass is ready."
          : "Account created. Choose an activity to register.");
      return go(destination == null ? account.deskPath() : destination);
    } catch (EventRuleException problem) {
      return invalidAuth(registerPage(destination, team), problem.getMessage())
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
  public ModelAndView password() {
    ws.require(Account.class);
    return ws.page("password", "Account", "Change password", null);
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
