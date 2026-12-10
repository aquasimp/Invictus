package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.Participant;
import college.invictus.export.PassQr;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.TeamSelection;
import java.time.Clock;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class ParticipantController {
  private final Workspace ws;
  private final Directory directory;
  private final EventStore events;
  private final PeopleService people;
  private final Clock clock;

  public ParticipantController(
      Workspace ws, Directory directory, EventStore events, PeopleService people, Clock clock) {
    this.ws = ws;
    this.directory = directory;
    this.events = events;
    this.people = people;
    this.clock = clock;
  }

  @GetMapping("/participant")
  public ModelAndView participant(@RequestParam(required = false) Long team) {
    var person = ws.require(Participant.class);
    var event = events.event();
    var member = directory.member(person.id());
    boolean open = event.acceptingAt(clock.instant());
    return ws.page(
            "participant",
            person.deskLabel(),
            "My workspace",
            member.hackathonMember() ? "Your team, project and check-in pass." : null)
        .addObject("member", member)
        .addObject("event", event)
        .addObject("open", open)
        .addObject("teamValue", team)
        .addObject("openTeams", open && !member.hackathonMember() ? directory.openTeams() : null);
  }

  @GetMapping(value = "/participant/pass.png", produces = "image/png")
  @ResponseBody
  public byte[] pass() {
    var member = directory.member(ws.require(Participant.class).id());
    if (!member.hackathonMember())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Join the hackathon first.");
    return PassQr.png(member.pass());
  }

  @PostMapping("/participant/hackathon")
  public ResponseEntity<Void> joinHackathon(@RequestParam(required = false) Long team,
      @RequestParam(defaultValue = "0") int teammates, @RequestParam(defaultValue = "") String teamName,
      @RequestParam(defaultValue = "") String track) {
    people.joinHackathon(ws.require(Participant.class), new TeamSelection(team, teammates, teamName, track));
    ws.flash("Hackathon registration complete. Your check-in pass is ready.");
    return Workspace.go("/participant");
  }

  @PostMapping("/participant/profile")
  public ResponseEntity<Void> profile(@RequestParam String skills) {
    people.profile(ws.require(Participant.class), skills);
    ws.flash("Skill profile updated.");
    return Workspace.go("/participant");
  }

  @PostMapping("/participant/college")
  public ResponseEntity<Void> college(@RequestParam String college) {
    people.updateCollege(ws.require(Participant.class), college);
    ws.flash("College updated.");
    return Workspace.go("/participant");
  }
}
