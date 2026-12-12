package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.Participant;
import college.invictus.export.PassQr;
import college.invictus.service.FormService;
import college.invictus.service.PeopleService;
import college.invictus.service.PeopleService.TeamSelection;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class ParticipantController {
  private final Workspace ws;
  private final Directory directory;
  private final EventStore events;
  private final PeopleService people;
  private final FormService forms;
  private final Clock clock;

  public ParticipantController(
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

  @GetMapping("/participant")
  public ModelAndView participant(@RequestParam(required = false) Long team) {
    var person = ws.require(Participant.class);
    var event = events.event();
    var config = events.config();
    var member = directory.member(person.id());
    var intake = directory.participantIntake(person.id()).orElse(null);
    boolean open = event.acceptingAt(clock.instant());
    return ws.page(
            "participant",
            person.deskLabel(),
            "My workspace",
            member.hackathonMember() ? "Your team, project and check-in pass." : null)
        .addObject("femaleMember", config.requireWoman() && people.femaleMember(person))
        .addObject("canDeclare", config.requireWoman() && open && (member.teamId() == null || !directory.team(member.teamId()).submitted()))
        .addObject("member", member)
        .addObject("intake", intake)
        .addObject("regAnswers", intake == null ? Map.of() : forms.parseAnswers(intake.answersJson()))
        .addObject("regSchemaJson", forms.writeSchema(config.registrationForm()))
        .addObject("teamSchemaJson", forms.writeSchema(config.teamForm()))
        .addObject("config", config)
        .addObject("event", event)
        .addObject("open", open)
        .addObject("teamValue", team)
        .addObject("openTeams", open && !member.hackathonMember() ? directory.openTeams(team) : null);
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
  public ResponseEntity<Void> joinHackathon(
      @RequestParam(required = false) Long team,
      @RequestParam(defaultValue = "0") int teammates,
      @RequestParam(defaultValue = "") String teamName,
      @RequestParam(defaultValue = "") String track,
      @RequestParam(defaultValue = "false") boolean inviteOnly,
      @RequestParam(defaultValue = "") String inviteCode,
      HttpServletRequest request) {
    people.joinHackathon(ws.require(Participant.class),
        new TeamSelection(team, teammates, teamName, track, inviteOnly, inviteCode), request);
    ws.flash("Hackathon registration complete. Your check-in pass is ready.");
    return Workspace.go("/participant");
  }

  @PostMapping("/participant/hackathon/edit")
  public ResponseEntity<Void> updateRegistration(HttpServletRequest request) {
    people.updateHackathonRegistration(ws.require(Participant.class), request);
    ws.flash("Registration details updated.");
    return Workspace.go("/participant");
  }

  @PostMapping("/participant/declaration")
  public ResponseEntity<Void> declaration(@RequestParam(defaultValue = "false") boolean femaleMember) {
    people.confirmMember(ws.require(Participant.class), femaleMember);
    ws.flash("Declaration updated.");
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
