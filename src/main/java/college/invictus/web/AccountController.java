package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.Directory;
import college.invictus.domain.*;
import college.invictus.service.PeopleService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@org.springframework.stereotype.Controller
public class AccountController {
  private final Workspace ws;
  private final PeopleService service;
  private final Directory people;
  private final boolean demo;

  public AccountController(
      Workspace ws,
      PeopleService service,
      Directory people,
      @Value("${invictus.demo}") boolean demo) {
    this.ws = ws;
    this.service = service;
    this.people = people;
    this.demo = demo;
  }

  @GetMapping("/login")
  public ModelAndView login() {
    return ws.page("login", "Sign in", "Sign in to Invictus", "Open your event workspace.")
        .addObject("demo", demo);
  }

  @GetMapping("/register")
  public ModelAndView registerPage() {
    return ws.page(
        "register",
        "Registration",
        "Participant registration",
        "Create your account and collect your check-in pass.");
  }

  @PostMapping("/register")
  public ResponseEntity<Void> register(
      @RequestParam String name,
      @RequestParam String email,
      @RequestParam String password,
      @RequestParam String skills) {
    var account = service.register(name, email, password, skills);
    ws.signIn(account);
    ws.flash("Registration complete. Your check-in pass is ready.");
    return go(account.deskPath());
  }

  @PostMapping("/login")
  public ResponseEntity<Void> login(@RequestParam String email, @RequestParam String password) {
    var actor = service.signIn(email, password);
    ws.signIn(actor);
    return go(actor.deskPath());
  }

  @PostMapping("/demo")
  public ResponseEntity<Void> demo(@RequestParam String alias) {
    if (!demo || !java.util.Set.of("organiser", "participant", "judge", "judge2").contains(alias))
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
