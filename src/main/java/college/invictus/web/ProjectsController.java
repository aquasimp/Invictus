package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import java.time.Clock;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class ProjectsController {
  private final Workspace ws;
  private final ProjectStore projects;
  private final Directory people;
  private final EventStore events;
  private final CompetitionService service;
  private final RankingPolicy ranking;
  private final Clock clock;

  public ProjectsController(
      Workspace ws,
      ProjectStore projects,
      Directory people,
      EventStore events,
      CompetitionService service,
      RankingPolicy ranking,
      Clock clock) {
    this.ws = ws;
    this.projects = projects;
    this.people = people;
    this.events = events;
    this.service = service;
    this.ranking = ranking;
    this.clock = clock;
  }

  @GetMapping("/projects")
  public ModelAndView gallery() {
    return ws.page(
            "projects",
            "Projects",
            "Project gallery",
            "The latest submitted revision from each team.")
        .addObject("projects", projects.current());
  }

  @GetMapping("/submission")
  public ModelAndView submission() {
    var actor = ws.require(Participant.class);
    var member = people.member(actor.id());
    if (member.teamId() == null)
      throw new EventRuleException("Join a team to open a team submission.");
    var history = projects.history(member.teamId());
    var latest = history.isEmpty() ? null : history.getFirst();
    var event = events.event();
    var page =
        ws.page("submission", "Team submission", "Team submission", member.team())
            .addObject("event", event)
            .addObject("open", event.acceptingAt(clock.instant()))
            .addObject("history", history)
            .addObject("latest", latest);
    if (event.published() != null && latest != null)
      page.addObject("reviews", projects.reviews(latest.id()));
    return page;
  }

  @PostMapping("/submission")
  public ResponseEntity<Void> submit(
      @RequestParam int expected,
      @RequestParam String title,
      @RequestParam String pitch,
      @RequestParam String link) {
    var project = service.submit(ws.require(Participant.class), expected, title, pitch, link);
    ws.flash("Submission received. Receipt " + project.receipt() + ".");
    return Workspace.go("/submission");
  }

  @GetMapping("/leaderboard")
  public ModelAndView board() {
    boolean published = events.event().published() != null;
    return ws.page(
            "leaderboard",
            "Leaderboard",
            published ? "Final results" : "Live leaderboard",
            published
                ? "Judging is complete. These results are final."
                : "Current revisions only. Standings refresh every 30 seconds.")
        .addObject("published", published)
        .addObject("standings", ranking.rank(projects.entries()))
        .addObject("panel", people.judgeCount());
  }
}
