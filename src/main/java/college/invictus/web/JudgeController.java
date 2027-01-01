package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import college.invictus.service.FormService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/judge")
public class JudgeController {
  private final Workspace ws;
  private final ProjectStore projects;
  private final Directory directory;
  private final EventStore events;
  private final CompetitionService service;
  private final FormService forms;

  public JudgeController(
      Workspace ws,
      ProjectStore projects,
      Directory directory,
      EventStore events,
      CompetitionService service,
      FormService forms) {
    this.ws = ws;
    this.projects = projects;
    this.directory = directory;
    this.events = events;
    this.service = service;
    this.forms = forms;
  }

  @GetMapping
  public ModelAndView queue() {
    var judge = ws.require(Judge.class);
    var current = projects.current();
    var scored = projects.reviewedBy(judge.id());
    long complete = current.stream().filter(p -> scored.contains(p.id())).count();
    return ws.page(
            "queue",
            judge.deskLabel(),
            "Judge queue",
            complete + " of " + current.size() + " current projects scored by you.")
        .addObject("projects", current)
        .addObject("scored", scored)
        .addObject("completedCount", complete);
  }

  @GetMapping("/project/{id}")
  public ModelAndView review(@PathVariable long id) {
    var judge = ws.require(Judge.class);
    var p = projects.project(id);
    var config = events.config();
    var teamIntake = directory.teamIntake(p.teamId()).orElse(null);
    var previous =
        projects.reviews(id).stream()
            .filter(r -> r.judgeId() == judge.id())
            .map(ProjectStore.Review::score)
            .findFirst()
            .orElse(null);
    boolean editable =
        events.event().published() == null && projects.history(p.teamId()).getFirst().id() == id;
    return ws.page(
            "review", judge.deskLabel(), "Review project", p.team() + " · Revision " + p.revision())
        .addObject("project", p)
        .addObject("config", config)
        .addObject("teamIntake", teamIntake)
        .addObject("teamAnswers", teamIntake == null ? Map.of() : forms.parseAnswers(teamIntake.answersJson()))
        .addObject("projectAnswers", forms.parseAnswers(p.answersJson()))
        .addObject("score", previous)
        .addObject("editable", editable);
  }

  @PostMapping("/project/{id}")
  public ResponseEntity<Void> score(
      @PathVariable long id,
      @RequestParam int impact,
      @RequestParam int execution,
      @RequestParam int originality,
      @RequestParam(value = "_version", required = false) String version,
      @RequestParam String feedback) {
    service.review(
        ws.require(Judge.class), id, new Scorecard(impact, execution, originality, feedback), version);
    ws.flash("Scorecard saved for this revision.");
    return Workspace.go("/judge");
  }
}
