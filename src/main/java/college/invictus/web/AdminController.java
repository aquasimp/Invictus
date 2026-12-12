package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent.Homepage;
import college.invictus.service.CampusEventService;
import college.invictus.service.JudgedEventService;
import college.invictus.domain.EventRuleException;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.StaffRole;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/admin")
class AdminController {
  private final Workspace ws;
  private final PeopleService people;
  private final Directory directory;

  private final CampusEventService events;
  private final JudgedEventService competition;

  AdminController(Workspace ws, PeopleService people, Directory directory, CampusEventService events,
                  JudgedEventService competition) {
    this.competition = competition;
    this.events = events;
    this.ws = ws;
    this.people = people;
    this.directory = directory;
  }

  @GetMapping
  ModelAndView dashboard(@RequestParam(defaultValue = "") String q) {
    ws.require(Admin.class);
    String query = q.strip();
    return ws.page("admin", "Administration", "Administration",
            "Assign event staff and manage access to Invictus.")
        .addObject("homepage", events.homepage())
        .addObject("publishedEvents", events.directory())
        .addObject("accounts", directory.managedAccounts(query))
        .addObject("query", query);
  }

  @PostMapping("/judged")
  ResponseEntity<Void> createJudged(@RequestParam String title, @RequestParam String deadline) {
    try {
      competition.create(ws.require(Admin.class), title, EventTime.fromLocal(deadline));
    } catch (java.time.DateTimeException | ArithmeticException ex) {
      throw new EventRuleException("Enter a valid deadline in IST.");
    }
    ws.flash("Judged hackathon created. Configure teams, forms and the judging rubric.");
    return Workspace.go("/organiser/event");
  }

  @PostMapping("/judged/{slug}/media")
  ResponseEntity<Void> media(@PathVariable String slug,
      @RequestParam(required = false) MultipartFile banner, @RequestParam(required = false) MultipartFile brochure,
      @RequestParam(defaultValue = "false") boolean removeBanner,
      @RequestParam(defaultValue = "false") boolean removeBrochure) {
    competition.media(ws.require(Admin.class), slug, banner, brochure, removeBanner, removeBrochure);
    ws.flash("Hackathon banner and brochure saved.");
    return Workspace.go("/admin");
  }

  @PostMapping("/judged/{slug}/delete")
  ResponseEntity<Void> deleteJudged(@PathVariable String slug, @RequestParam String confirmation) {
    competition.delete(ws.require(Admin.class), slug, confirmation);
    ws.flash("Judged hackathon deleted. Accounts and other events are preserved.");
    return Workspace.go("/admin");
  }

  @PostMapping("/homepage")
  ResponseEntity<Void> homepage(@RequestParam String banner,
      @RequestParam(defaultValue = "false") boolean showFeature,
      @RequestParam(defaultValue = "false") boolean showCounts,
      @RequestParam(defaultValue = "false") boolean allowOrganisers) {
    events.configure(ws.require(Admin.class), new Homepage(banner, showFeature, showCounts, allowOrganisers));
    ws.flash("Homepage and organiser access saved.");
    return Workspace.go("/admin");
  }

  @PostMapping("/staff")
  ResponseEntity<Void> create(@RequestParam StaffRole role, @RequestParam String name,
      @RequestParam String email, @RequestParam String password) {
    people.addStaff(ws.require(Admin.class), role, name, email, password);
    ws.flash("Staff account created.");
    return Workspace.go("/admin");
  }

  @PostMapping("/accounts/{id}/password")
  ResponseEntity<Void> reset(@PathVariable long id, @RequestParam String password) {
    people.resetPassword(ws.require(Admin.class), id, password);
    ws.flash("Password reset and existing sessions ended.");
    return Workspace.go("/admin");
  }

  @PostMapping("/staff/{id}/access")
  ResponseEntity<Void> access(@PathVariable long id, @RequestParam boolean enabled) {
    people.setStaffAccess(ws.require(Admin.class), id, enabled);
    ws.flash(enabled ? "Staff access enabled." : "Staff access disabled.");
    return Workspace.go("/admin");
  }
}
