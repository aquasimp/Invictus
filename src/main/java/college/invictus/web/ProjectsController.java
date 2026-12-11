package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.service.CompetitionService;
import college.invictus.service.FormService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class ProjectsController {
  private final Workspace ws;
  private final ProjectStore projects;
  private final Directory people;
  private final EventStore events;
  private final CompetitionService service;
  private final FormService forms;
  private final RankingPolicy ranking;
  private final Clock clock;

  public ProjectsController(
      Workspace ws,
      ProjectStore projects,
      Directory people,
      EventStore events,
      CompetitionService service,
      FormService forms,
      RankingPolicy ranking,
      Clock clock) {
    this.ws = ws;
    this.projects = projects;
    this.people = people;
    this.events = events;
    this.service = service;
    this.forms = forms;
    this.ranking = ranking;
    this.clock = clock;
  }

  @GetMapping("/projects")
  public ModelAndView gallery(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String track) {
    var all = projects.current();
    var config = events.config();
    String query = q.strip().toLowerCase(Locale.ROOT);
    String trackFilter = track.strip();

    Set<String> tracks = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    for (var p : all) {
      if (p.track() != null && !p.track().isBlank()) tracks.add(p.track());
    }

    var filtered = all.stream()
        .filter(p -> trackFilter.isEmpty() || p.track().equalsIgnoreCase(trackFilter))
        .filter(p -> query.isEmpty()
            || p.title().toLowerCase(Locale.ROOT).contains(query)
            || p.team().toLowerCase(Locale.ROOT).contains(query)
            || p.pitch().toLowerCase(Locale.ROOT).contains(query)
            || p.techStack().toLowerCase(Locale.ROOT).contains(query))
        .toList();

    Map<Long, String> awards = awardByTeam();
    return ws.page(
            "projects",
            "Projects",
            "Project gallery",
            "The latest submitted revision from each team.")
        .addObject("projects", filtered)
        .addObject("totalCount", all.size())
        .addObject("tracks", tracks)
        .addObject("query", q.strip())
        .addObject("selectedTrack", trackFilter)
        .addObject("awardByTeam", awards)
        .addObject("config", config);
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
    var config = events.config();
    var teamIntake = people.teamIntake(member.teamId()).orElse(null);
    Map<Long, Map<String, Answer>> historyAnswers = new LinkedHashMap<>();
    for (var rev : history) {
      historyAnswers.put(rev.id(), forms.parseAnswers(rev.answersJson()));
    }
    var page =
        ws.page("submission", "Team submission", "Team submission", member.team())
            .addObject("event", event)
            .addObject("config", config)
            .addObject("teamIntake", teamIntake)
            .addObject("open", event.acceptingAt(clock.instant()))
            .addObject("history", history)
            .addObject("latest", latest)
            .addObject("latestAnswers", latest == null ? Map.of() : historyAnswers.getOrDefault(latest.id(), Map.of()))
            .addObject("historyAnswers", historyAnswers)
            .addObject("submissionSchemaJson", forms.writeSchema(config.submissionForm()));
    if (event.published() != null && latest != null)
      page.addObject("reviews", projects.reviews(latest.id()));
    return page;
  }

  @PostMapping("/submission")
  public ResponseEntity<Void> submit(
      @RequestParam int expected,
      @RequestParam String title,
      @RequestParam String pitch,
      @RequestParam String link,
      @RequestParam(defaultValue = "") String repoLink,
      @RequestParam(defaultValue = "") String videoLink,
      @RequestParam(defaultValue = "") String techStack,
      @RequestParam(value = "deckFile", required = false) MultipartFile deckFile,
      @RequestParam(defaultValue = "") String keepDeckToken,
      HttpServletRequest request) {
    var project = service.submit(
        ws.require(Participant.class), expected, title, pitch, link,
        repoLink, videoLink, techStack, deckFile, keepDeckToken, request);
    ws.flash("Submission received. Receipt " + project.receipt() + ".");
    return Workspace.go("/submission");
  }

  @GetMapping("/leaderboard")
  public ModelAndView board() {
    var cfg = events.config();
    int iw = cfg.criterion("impact").weight();
    int ew = cfg.criterion("execution").weight();
    int ow = cfg.criterion("originality").weight();
    boolean published = events.event().published() != null;
    return ws.page(
            "leaderboard",
            "Leaderboard",
            published ? "Final results" : "Live leaderboard",
            published
                ? "Judging is complete. These results are final."
                : "Current revisions only. Standings refresh every 30 seconds.")
        .addObject("published", published)
        .addObject("config", cfg)
        .addObject("iw", iw)
        .addObject("ew", ew)
        .addObject("ow", ow)
        .addObject("awardByTeam", awardByTeam())
        .addObject("standings", ranking.rank(projects.entries(), iw, ew, ow))
        .addObject("panel", people.judgeCount());
  }

  private Map<Long, String> awardByTeam() {
    Map<Long, String> awards = new LinkedHashMap<>();
    for (var t : people.teams()) {
      if (!t.awardTitle().isBlank()) awards.put(t.id(), t.awardTitle());
    }
    return awards;
  }
}
