package college.invictus.web;

import static college.invictus.web.Workspace.go;
import static college.invictus.web.Workspace.invalidAuth;

import college.invictus.data.Directory;
import college.invictus.domain.EventRuleException;
import college.invictus.service.PeopleService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class AccountController {
  private static final Set<String> DEMO_ROLES = Set.of("organiser", "participant", "judge", "judge2");

  private final Workspace ws;
  private final PeopleService service;
  private final Directory people;
  private final boolean demo;
  private final GoogleOAuthConfiguration google;

  public AccountController(
      Workspace ws,
      PeopleService service,
      Directory people,
      GoogleOAuthConfiguration google,
      @Value("${invictus.demo}") boolean demo) {
    this.ws = ws;
    this.service = service;
    this.people = people;
    this.google = google;
    this.demo = demo;
  }

  @GetMapping("/login")
  public ModelAndView login(HttpServletRequest request) {
    String error = GoogleAccountController.resetForLogin(request.getSession(false));
    return loginPage().addObject("authError", error);
  }

  private ModelAndView loginPage() {
    return ws.authPage("login", "Sign in", "Open your Invictus workspace.")
        .addObject("googleEnabled", google.enabled())
        .addObject("demo", demo);
  }

  @GetMapping("/register")
  public ModelAndView registerPage() {
    return ws.authPage("register", "Join Invictus", "Create a participant account to get your check-in pass.")
        .addObject("googleEnabled", google.enabled());
  }

  @PostMapping("/register")
  public Object register(
      @RequestParam String name,
      @RequestParam String email,
      @RequestParam String password,
      @RequestParam String skills) {
    try {
      var account = service.register(name, email, password, skills);
      ws.signIn(account);
      ws.flash("Registration complete. Your check-in pass is ready.");
      return go(account.deskPath());
    } catch (EventRuleException problem) {
      return invalidAuth(registerPage(), problem.getMessage())
          .addObject("nameValue", name)
          .addObject("emailValue", email)
          .addObject("skillsValue", skills);
    }
  }

  @PostMapping("/login")
  public Object login(@RequestParam String email, @RequestParam String password) {
    try {
      var actor = service.signIn(email, password);
      ws.signIn(actor);
      return go(actor.deskPath());
    } catch (EventRuleException problem) {
      return invalidAuth(loginPage(), problem.getMessage())
          .addObject("emailValue", email);
    }
  }

  @PostMapping("/demo")
  public ResponseEntity<Void> demo(@RequestParam String alias) {
    if (!demo || !DEMO_ROLES.contains(alias))
      throw new EventRuleException("Demo access is unavailable.");
    var actor =
        people
            .byEmail(alias + "@invictus.test")
            .orElseThrow(() -> new EventRuleException("This demo identity is unavailable."));
    ws.signIn(actor);
    return go(actor.deskPath());
  }

  @PostMapping("/logout")
  public ResponseEntity<Void> logout() {
    ws.signOut();
    return go("/");
  }
}
