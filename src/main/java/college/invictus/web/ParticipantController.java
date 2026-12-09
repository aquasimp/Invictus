package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.Participant;
import college.invictus.export.PassQr;
import college.invictus.service.PeopleService;
import java.time.Clock;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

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
  public ModelAndView participant() {
    var person = ws.require(Participant.class);
    var event = events.event();
    return ws.page(
            "participant",
            person.deskLabel(),
            "My workspace",
            "Your team, project and check-in pass.")
        .addObject("member", directory.member(person.id()))
        .addObject("event", event)
        .addObject("open", event.acceptingAt(clock.instant()));
  }

  @GetMapping(value = "/participant/pass.png", produces = "image/png")
  @ResponseBody
  public byte[] pass() {
    return PassQr.png(directory.member(ws.require(Participant.class).id()).pass());
  }

  @PostMapping("/participant/profile")
  public ResponseEntity<Void> profile(
      @RequestParam String skills, @RequestParam(defaultValue = "false") boolean contact) {
    people.profile(ws.require(Participant.class), skills, contact);
    ws.flash("Skill profile updated.");
    return Workspace.go("/participant");
  }
}
