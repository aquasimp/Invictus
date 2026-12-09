package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.Participant;
import college.invictus.service.PeopleService;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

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
    var own = actor instanceof Participant ? directory.member(actor.id()) : null;
    String query = q.strip().toLowerCase(Locale.ROOT);
    var roster = actor == null ? List.<Directory.Member>of() : directory.roster();
    var solo =
        roster.stream()
            .filter(m -> m.teamId() == null && matches(query, m.name(), m.skills()))
            .toList();
    var teamMembers =
        roster.stream()
            .filter(m -> m.teamId() != null)
            .collect(
                Collectors.groupingBy(
                    Directory.Member::teamId,
                    Collectors.mapping(Directory.Member::name, Collectors.toList())));
    var teammates =
        teamMembers.entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, e -> String.join(" · ", e.getValue())));
    var teams =
        directory.teams().stream()
            .filter(
                t ->
                    matches(
                        query,
                        t.name(),
                        t.track(),
                        t.wanted(),
                        teammates.getOrDefault(t.id(), "")))
            .toList();
    var ownTeam =
        own == null || own.teamId() == null
            ? null
            : directory.teams().stream()
                .filter(t -> t.id() == own.teamId())
                .findFirst()
                .orElse(null);
    return ws.page(
            "teams",
            "Teams",
            "Team directory",
            "Find teammates by track or skill. Each team has up to four places.")
        .addObject("teams", teams)
        .addObject("own", own)
        .addObject("ownTeam", ownTeam)
        .addObject("solo", solo)
        .addObject("teammates", teammates)
        .addObject("teamMembers", teamMembers)
        .addObject("query", q)
        .addObject("open", events.event().acceptingAt(clock.instant()));
  }

  private boolean matches(String query, String... fields) {
    return Arrays.stream(fields).anyMatch(f -> f.toLowerCase(Locale.ROOT).contains(query));
  }

  @PostMapping("/teams/create")
  public ResponseEntity<Void> create(
      @RequestParam String name, @RequestParam String track, @RequestParam String wanted) {
    people.formTeam(ws.require(Participant.class), name, track, wanted);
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
