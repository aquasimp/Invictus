package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.Organiser;
import college.invictus.export.RosterCsv;
import college.invictus.service.PeopleService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/organiser")
public class OrganiserController {
  private final Workspace ws;
  private final Directory directory;
  private final EventStore events;
  private final PeopleService people;
  private final RosterCsv csv;

  public OrganiserController(
      Workspace ws, Directory directory, EventStore events, PeopleService people, RosterCsv csv) {
    this.ws = ws;
    this.directory = directory;
    this.events = events;
    this.people = people;
    this.csv = csv;
  }

  @GetMapping
  public ModelAndView desk() {
    var organiser = ws.require(Organiser.class);
    var counts = events.counts();
    return ws.page(
            "organiser",
            organiser.deskLabel(),
            "Organiser desk",
            counts.checked() + " of " + counts.participants() + " participants checked in.")
        .addObject("published", events.event().published() != null)
        .addObject("counts", counts)
        .addObject("roster", directory.roster());
  }

  @PostMapping("/check-in")
  public ResponseEntity<Void> checkIn(@RequestParam String code) {
    boolean first = people.checkIn(ws.require(Organiser.class), code);
    ws.flash(
        first ? "Participant checked in." : "Already checked in. The original time was retained.");
    return Workspace.go("/organiser");
  }

  @PostMapping("/judges")
  public ResponseEntity<Void> judge(
      @RequestParam String name, @RequestParam String email, @RequestParam String password) {
    people.addJudge(ws.require(Organiser.class), name, email, password);
    ws.flash("Judge added to the common panel.");
    return Workspace.go("/organiser");
  }

  @GetMapping("/roster.csv")
  public ResponseEntity<String> csv() {
    ws.require(Organiser.class);
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=Invictus-attendance.csv")
        .header("Content-Type", "text/csv; charset=utf-8")
        .body(csv.export());
  }
}
