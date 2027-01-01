package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.domain.Account;
import college.invictus.domain.Judge;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.service.FormService;
import college.invictus.service.PeopleService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class TeamController {
  private final Workspace ws;
  private final Directory directory;
  private final EventStore events;
  private final PeopleService people;
  private final FormService forms;
  private final Clock clock;

  public TeamController(
      Workspace ws,
      Directory directory,
      EventStore events,
      PeopleService people,
      FormService forms,
      Clock clock) {
    this.ws = ws;
    this.directory = directory;
    this.events = events;
    this.people = people;
    this.forms = forms;
    this.clock = clock;
  }

  @GetMapping("/teams")
  public ModelAndView teams(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String track,
      @RequestParam(defaultValue = "false") boolean openOnly) {
    var actor = ws.viewer();
    var own = hackathonProfile(actor);
    var config = events.config();
    boolean open = events.event().acceptingAt(clock.instant());
    String query = q.strip();
    String selectedTrack = track.strip();
    var page = ws.page("teams", "Teams", "Hackathon teams",
            "Open a folder to meet the team, or search by team, participant or college.")
        .addObject("teams", directory.searchFolders(query, selectedTrack, openOnly))
        .addObject("ownTeamId", own == null ? null : own.teamId())
        .addObject("canCreate", own != null && own.teamId() == null && open)
        .addObject("config", config)
        .addObject("teamSchemaJson", forms.writeSchema(config.teamForm()))
        .addObject("query", query)
        .addObject("selectedTrack", selectedTrack)
        .addObject("openOnly", openOnly)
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

  @GetMapping("/teams/{id}/intake")
  public ModelAndView intake(@PathVariable long id) {
    var actor = ws.require(Account.class);
    var team = directory.teamIntake(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team unavailable."));
    var own = hackathonProfile(actor);
    boolean isMember = own != null && own.teamId() != null && own.teamId() == id;
    if (!isMember && !staff(actor)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only team members or staff can view team intake.");
    }
    var event = events.event();
    var config = events.config();
    boolean open = event.acceptingAt(clock.instant());
    boolean canEdit = isMember && open && (config.allowResponseEdits() || team.updatedAt() == null);
    return ws.page("team-intake", "Teams", team.name() + " · Team intake",
            "Round 1 idea details, pitch deck, booth & screening status.")
        .addObject("team", team)
        .addObject("config", config)
        .addObject("teamSchemaJson", forms.writeSchema(config.teamForm()))
        .addObject("answers", forms.parseAnswers(team.answersJson()))
        .addObject("isMember", isMember)
        .addObject("canEdit", canEdit)
        .addObject("isStaff", staff(actor))
        .addObject("isOrganiser", actor instanceof Organiser && event.published() == null)
        .addObject("open", open);
  }

  @PostMapping("/teams/{id}/intake")
  public ResponseEntity<Void> saveIntake(
      @PathVariable long id,
      @RequestParam(defaultValue = "") String name,
      @RequestParam(defaultValue = "") String track,
      @RequestParam(defaultValue = "") String wanted,
      HttpServletRequest request) {
    people.updateTeamIntake(ws.require(Participant.class), id, name, track, wanted, request);
    ws.flash("Team intake saved.");
    return Workspace.go("/teams/" + id + "/intake");
  }

  @PostMapping("/teams/{id}/invite")
  public ResponseEntity<Void> configureInvite(
      @PathVariable long id,
      @RequestParam boolean enable) {
    String code = people.configureInviteCode(ws.require(Participant.class), id, enable);
    ws.flash(enable ? "Invite-only mode enabled. Code: " + code : "Team is now open to join without an invite code.");
    return Workspace.go("/teams/" + id + "/intake");
  }

  @PostMapping("/teams/{id}/logistics")
  public ResponseEntity<Void> logistics(
      @PathVariable long id,
      @RequestParam(defaultValue = "") String booth,
      @RequestParam(defaultValue = "") String demoSlot,
      @RequestParam(defaultValue = "") String mentorNotes,
      @RequestParam(defaultValue = "") String awardTitle) {
    people.updateTeamLogistics(ws.require(Organiser.class), id, booth, demoSlot, mentorNotes, awardTitle);
    ws.flash("Team logistics and award updated.");
    return Workspace.go("/teams/" + id + "/intake");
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
      @RequestParam String name,
      @RequestParam String track,
      @RequestParam(defaultValue = "") String wanted,
      @RequestParam(defaultValue = "3") int teammates,
      @RequestParam(defaultValue = "false") boolean inviteOnly,
      HttpServletRequest request) {
    people.formTeam(ws.require(Participant.class), name, track, wanted, teammates, inviteOnly, request);
    ws.flash("Team created.");
    return Workspace.go("/teams");
  }

  @PostMapping("/teams/join")
  public ResponseEntity<Void> join(
      @RequestParam long team,
      @RequestParam(defaultValue = "") String inviteCode) {
    people.join(ws.require(Participant.class), team, inviteCode);
    ws.flash("You joined the team.");
    return Workspace.go("/teams");
  }

  @PostMapping("/teams/leave")
  public ResponseEntity<Void> leave(@RequestParam(required = false) Long expectedTeam) {
    people.leave(ws.require(Participant.class), expectedTeam);
    ws.flash("You left the team.");
    return Workspace.go("/teams");
  }
}
