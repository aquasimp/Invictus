package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Account;
import college.invictus.domain.Judge;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.service.PeopleService;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class TeamController {
  private final Workspace ws;
  private final Directory directory;
  private final EventStore events;
  private final PeopleService people;
  private final Clock clock;

  public TeamController(
      Workspace ws, Directory directory, EventStore events, PeopleService people, Clock clock) {
    this.ws = ws;
    this.directory = directory;
    this.events = events;
    this.people = people;
    this.clock = clock;
  }

  @GetMapping("/teams")
  public ModelAndView teams(@RequestParam(defaultValue = "") String q) {
    var actor = ws.viewer();
    var own = hackathonProfile(actor);
    boolean open = events.event().acceptingAt(clock.instant());
    String query = q.strip();
    var page = ws.page("teams", "Teams", "Hackathon teams",
            "Open a folder to meet the team, or search by team, participant or college.")
        .addObject("teams", directory.searchFolders(query))
        .addObject("ownTeamId", own == null ? null : own.teamId())
        .addObject("canCreate", own != null && own.teamId() == null && open)
        .addObject("query", query)
        .addObject("open", open);
    if (staff(actor)) {
      page.addObject("staffRoster", directory.staffMembers(null, query));
    } else if (actor instanceof Participant) {
      page.addObject("members", directory.publicMembers(null, query));
    }
    return page;
  }

  @GetMapping("/teams/{id}")
  public ModelAndView folder(@PathVariable long id) {
    var actor = ws.viewer();
    var folder = directory.folder(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team folder unavailable."));
    var own = hackathonProfile(actor);
    var event = events.event();
    boolean open = event.acceptingAt(clock.instant());
    boolean ownTeam = own != null && own.teamId() != null && own.teamId() == id;
    var page = ws.page("team-folder", "Teams", folder.name(), null)
        .addObject("folder", folder)
        .addObject("ownTeam", ownTeam)
        .addObject("canShare", ownTeam && folder.hasRoom() && open)
        .addObject("canRegisterForTeam", own == null && folder.hasRoom() && open
            && (actor == null || actor instanceof Participant))
        .addObject("canJoin", own != null && own.teamId() == null && folder.hasRoom() && open)
        .addObject("canLeave", ownTeam && !folder.submitted() && open);
    // The public page never queries or receives a staff roster.
    if (staff(actor)) {
      page.addObject("staffRoster", directory.staffMembers(id, ""));
      page.addObject("settings", directory.team(id));
      page.addObject("canEdit", actor instanceof Organiser && event.published() == null);
    } else {
      page.addObject("members", directory.publicMembers(id, ""));
    }
    return page;
  }

  private boolean staff(Account actor) {
    return actor instanceof Organiser || actor instanceof Judge;
  }

  private Directory.Member hackathonProfile(Account actor) {
    if (!(actor instanceof Participant participant)) return null;
    var profile = directory.member(participant.id());
    return profile.hackathonMember() ? profile : null;
  }

  @PostMapping("/teams/{id}/settings")
  public ResponseEntity<Void> settings(
      @PathVariable long id, @RequestParam String name,
      @RequestParam String track, @RequestParam String wanted) {
    people.editTeam(ws.require(Organiser.class), id, name, track, wanted);
    ws.flash("Team details saved.");
    return Workspace.go("/teams/" + id);
  }

  @PostMapping("/teams/create")
  public ResponseEntity<Void> create(
      @RequestParam String name, @RequestParam String track, @RequestParam String wanted,
      @RequestParam(defaultValue = "3") int teammates) {
    people.formTeam(ws.require(Participant.class), name, track, wanted, teammates);
    ws.flash("Team created.");
    return Workspace.go("/teams");
  }

  @PostMapping("/teams/join")
  public ResponseEntity<Void> join(@RequestParam long team) {
    people.join(ws.require(Participant.class), team);
    ws.flash("You joined the team.");
    return Workspace.go("/teams");
  }

  @PostMapping("/teams/leave")
  public ResponseEntity<Void> leave() {
    people.leave(ws.require(Participant.class));
    ws.flash("You left the team.");
    return Workspace.go("/teams");
  }
}
