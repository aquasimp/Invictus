package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.domain.Admin;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.StaffRole;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/admin")
class AdminController {
  private final Workspace ws;
  private final PeopleService people;
  private final Directory directory;

  AdminController(Workspace ws, PeopleService people, Directory directory) {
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
        .addObject("accounts", directory.managedAccounts(query))
        .addObject("query", query);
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
