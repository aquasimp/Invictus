package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.Directory;
import college.invictus.data.Directory.ParticipantIntake;
import college.invictus.data.Directory.TeamIntake;
import college.invictus.data.EventStore;
import college.invictus.data.ProjectStore;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.Field;
import college.invictus.domain.Organiser;
import college.invictus.export.DynamicRosterCsv;
import college.invictus.service.CompetitionService;
import college.invictus.service.FileService;
import college.invictus.service.FormService;
import college.invictus.service.PeopleService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/organiser")
public class HackathonFormsController {
  private final Workspace ws;
  private final EventStore events;
  private final Directory directory;
  private final ProjectStore projects;
  private final CompetitionService competition;
  private final PeopleService people;
  private final FormService forms;
  private final FileService files;

  public HackathonFormsController(
      Workspace ws,
      EventStore events,
      Directory directory,
      ProjectStore projects,
      CompetitionService competition,
      PeopleService people,
      FormService forms,
      FileService files) {
    this.ws = ws;
    this.events = events;
    this.directory = directory;
    this.projects = projects;
    this.competition = competition;
    this.people = people;
    this.forms = forms;
    this.files = files;
  }

  @GetMapping("/forms")
  public ModelAndView formStudio(@RequestParam(defaultValue = "registration") String tab) {
    ws.require(Organiser.class);
    var event = events.event();
    var config = events.config();
    var presets = FormSchema.presets();
    return ws.page("hackathon-forms", "Form studio", "Hackathon form builder",
            "Design custom registration, Round 1 team intake, and final submission forms with PPT/PDF uploads and conditional logic.")
        .addObject("event", event)
        .addObject("config", config)
        .addObject("activeTab", tab)
        .addObject("published", event.published() != null)
        .addObject("regSchemaJson", forms.writeSchema(config.registrationForm()))
        .addObject("teamSchemaJson", forms.writeSchema(config.teamForm()))
        .addObject("subSchemaJson", forms.writeSchema(config.submissionForm()))
        .addObject("presetsJson", forms.writeJson(presets));
  }

  @PostMapping("/forms/{target}")
  public ResponseEntity<Void> saveForm(
      @PathVariable String target,
      @RequestParam(defaultValue = "[]") String schemaJson) {
    competition.updateHackathonForm(ws.require(Organiser.class), target, schemaJson);
    ws.flash("Hackathon form saved.");
    return go("/organiser/forms?tab=" + target);
  }

  @GetMapping("/responses")
  public ModelAndView responses(
      @RequestParam(defaultValue = "participants") String tab,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String status,
      @RequestParam(defaultValue = "") String track) {
    ws.require(Organiser.class);
    var event = events.event();
    var config = events.config();
    String query = q.strip().toLowerCase(Locale.ROOT);
    String statusFilter = status.strip().toUpperCase(Locale.ROOT);
    String trackFilter = track.strip();

    List<ParticipantIntake> allParticipants = directory.allParticipantIntakes();
    Map<Long, Map<String, Answer>> participantAnswers = new LinkedHashMap<>();
    List<Map<String, Answer>> participantAnswerList = new ArrayList<>();
    for (var p : allParticipants) {
      var parsed = forms.parseAnswers(p.answersJson());
      participantAnswers.put(p.id(), parsed);
      participantAnswerList.add(parsed);
    }
    List<ParticipantIntake> participants = allParticipants.stream()
        .filter(p -> statusFilter.isEmpty() || p.status().equalsIgnoreCase(statusFilter))
        .filter(p -> query.isEmpty()
            || p.name().toLowerCase(Locale.ROOT).contains(query)
            || p.email().toLowerCase(Locale.ROOT).contains(query)
            || (p.teamName() != null && p.teamName().toLowerCase(Locale.ROOT).contains(query))
            || p.college().toLowerCase(Locale.ROOT).contains(query))
        .toList();

    List<TeamIntake> allTeams = directory.allTeamIntakes();
    Map<Long, Map<String, Answer>> teamAnswers = new LinkedHashMap<>();
    List<Map<String, Answer>> teamAnswerList = new ArrayList<>();
    Set<String> availableTracks = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    availableTracks.addAll(config.tracks());
    for (var t : allTeams) {
      if (!t.track().isBlank()) availableTracks.add(t.track());
      var parsed = forms.parseAnswers(t.answersJson());
      teamAnswers.put(t.id(), parsed);
      teamAnswerList.add(parsed);
    }
    List<TeamIntake> teams = allTeams.stream()
        .filter(t -> statusFilter.isEmpty() || t.status().equalsIgnoreCase(statusFilter))
        .filter(t -> trackFilter.isEmpty() || t.track().equalsIgnoreCase(trackFilter))
        .filter(t -> query.isEmpty()
            || t.name().toLowerCase(Locale.ROOT).contains(query)
            || t.track().toLowerCase(Locale.ROOT).contains(query)
            || t.booth().toLowerCase(Locale.ROOT).contains(query))
        .toList();

    var allProjects = projects.current();
    Map<Long, Map<String, Answer>> projectAnswers = new LinkedHashMap<>();
    List<Map<String, Answer>> projectAnswerList = new ArrayList<>();
    for (var pr : allProjects) {
      var parsed = forms.parseAnswers(pr.answersJson());
      projectAnswers.put(pr.id(), parsed);
      projectAnswerList.add(parsed);
    }
    var currentProjects = allProjects.stream()
        .filter(pr -> trackFilter.isEmpty() || pr.track().equalsIgnoreCase(trackFilter))
        .filter(pr -> query.isEmpty()
            || pr.team().toLowerCase(Locale.ROOT).contains(query)
            || pr.title().toLowerCase(Locale.ROOT).contains(query)
            || pr.techStack().toLowerCase(Locale.ROOT).contains(query))
        .toList();

    return ws.page("hackathon-responses", "Form responses", "Hackathon responses & screening",
            "Inspect participant registrations, Round 1 team decks, submission files and summary analytics.")
        .addObject("event", event)
        .addObject("config", config)
        .addObject("activeTab", tab)
        .addObject("q", q.strip())
        .addObject("statusFilter", statusFilter)
        .addObject("trackFilter", trackFilter)
        .addObject("availableTracks", availableTracks)
        .addObject("published", event.published() != null)
        .addObject("totalParticipants", allParticipants.size())
        .addObject("totalTeams", allTeams.size())
        .addObject("totalProjects", allProjects.size())
        .addObject("participants", participants)
        .addObject("participantAnswers", participantAnswers)
        .addObject("participantSummary", FormSchema.summarize(config.registrationForm(), participantAnswerList))
        .addObject("teams", teams)
        .addObject("teamAnswers", teamAnswers)
        .addObject("teamSummary", FormSchema.summarize(config.teamForm(), teamAnswerList))
        .addObject("projects", currentProjects)
        .addObject("projectAnswers", projectAnswers)
        .addObject("projectSummary", FormSchema.summarize(config.submissionForm(), projectAnswerList));
  }

  @PostMapping("/responses/participants/{id}/screen")
  public ResponseEntity<Void> screenParticipant(
      @PathVariable long id,
      @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    people.screenParticipant(ws.require(Organiser.class), id, status, note);
    ws.flash("Participant screening status updated.");
    return go("/organiser/responses?tab=participants");
  }

  @PostMapping("/responses/participants/bulk-screen")
  public ResponseEntity<Void> bulkScreenParticipants(
      @RequestParam(value = "ids", required = false) List<Long> ids,
      @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    int count = people.bulkScreenParticipants(ws.require(Organiser.class), ids, status, note);
    ws.flash("Updated screening status for " + count + " participant(s).");
    return go("/organiser/responses?tab=participants");
  }

  @PostMapping("/responses/teams/{id}/screen")
  public ResponseEntity<Void> screenTeam(
      @PathVariable long id,
      @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    people.screenTeam(ws.require(Organiser.class), id, status, note);
    ws.flash("Team screening status updated.");
    return go("/organiser/responses?tab=teams");
  }

  @PostMapping("/responses/teams/bulk-screen")
  public ResponseEntity<Void> bulkScreenTeams(
      @RequestParam(value = "ids", required = false) List<Long> ids,
      @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    int count = people.bulkScreenTeams(ws.require(Organiser.class), ids, status, note);
    ws.flash("Updated screening status for " + count + " team(s).");
    return go("/organiser/responses?tab=teams");
  }

  @GetMapping("/responses/participants.csv")
  public ResponseEntity<String> participantsCsv() {
    ws.require(Organiser.class);
    var config = events.config();
    var rows = directory.allParticipantIntakes();
    List<List<String>> data = new ArrayList<>();
    for (var p : rows) {
      var ans = forms.parseAnswers(p.answersJson());
      List<String> row = new ArrayList<>();
      row.add(p.name());
      row.add(p.email());
      row.add(p.college());
      row.add(p.skills());
      row.add(p.teamName() == null ? "Solo" : p.teamName());
      row.add(p.status());
      row.add(p.checkedAt() == null ? "Expected" : "Checked in");
      for (Field f : config.registrationForm()) {
        if (!f.type().isInput()) continue;
        Answer a = ans.get(f.id());
        row.add(a == null ? "" : a.displayValue());
      }
      data.add(row);
    }
    List<String> headers = new ArrayList<>(
        List.of("Participant", "Email", "College", "Skills", "Team", "Screening Status", "Attendance"));
    for (Field f : config.registrationForm()) {
      if (f.type().isInput()) headers.add(f.label());
    }
    return csvResponse("Invictus-hackathon-participants.csv", DynamicRosterCsv.export(headers, data));
  }

  @GetMapping("/responses/teams.csv")
  public ResponseEntity<String> teamsCsv() {
    ws.require(Organiser.class);
    var config = events.config();
    var rows = directory.allTeamIntakes();
    List<List<String>> data = new ArrayList<>();
    for (var t : rows) {
      var ans = forms.parseAnswers(t.answersJson());
      List<String> row = new ArrayList<>();
      row.add(t.name());
      row.add(t.track());
      row.add(t.members() + "/" + t.capacity());
      row.add(t.status());
      row.add(t.note());
      row.add(t.booth());
      row.add(t.demoSlot());
      row.add(t.awardTitle());
      row.add(t.submitted() ? "Yes" : "No");
      for (Field f : config.teamForm()) {
        if (!f.type().isInput()) continue;
        Answer a = ans.get(f.id());
        row.add(a == null ? "" : a.displayValue());
      }
      data.add(row);
    }
    List<String> headers = new ArrayList<>(
        List.of("Team", "Track", "Capacity", "Screening Status", "Screening Note",
            "Booth", "Demo Slot", "Special Award", "Submitted Project"));
    for (Field f : config.teamForm()) {
      if (f.type().isInput()) headers.add(f.label());
    }
    return csvResponse("Invictus-hackathon-teams.csv", DynamicRosterCsv.export(headers, data));
  }

  @GetMapping("/responses/demo-schedule.csv")
  public ResponseEntity<String> demoScheduleCsv() {
    ws.require(Organiser.class);
    var rows = directory.allTeamIntakes();
    List<List<String>> data = new ArrayList<>();
    for (var t : rows) {
      data.add(List.of(
          t.name(), t.track(), t.status(),
          t.booth(), t.demoSlot(), t.mentorNotes(), t.awardTitle()));
    }
    return csvResponse("Invictus-demo-schedule.csv", DynamicRosterCsv.export(
        List.of("Team", "Track", "Status", "Booth / Table", "Demo Slot", "Mentor Notes", "Special Award"),
        data));
  }

  @GetMapping("/responses/files.zip")
  public ResponseEntity<byte[]> filesZip() throws IOException {
    ws.require(Organiser.class);
    List<String> tokens = new ArrayList<>();
    Map<String, String> prefixByToken = new LinkedHashMap<>();

    for (var p : directory.allParticipantIntakes()) {
      var ans = forms.parseAnswers(p.answersJson());
      for (var a : ans.values()) {
        if (a != null && a.isFile() && !tokens.contains(a.fileToken())) {
          tokens.add(a.fileToken());
          prefixByToken.put(a.fileToken(), "participants/" + sanitizeFolder(p.name()) + "-");
        }
      }
    }
    for (var t : directory.allTeamIntakes()) {
      var ans = forms.parseAnswers(t.answersJson());
      for (var a : ans.values()) {
        if (a != null && a.isFile() && !tokens.contains(a.fileToken())) {
          tokens.add(a.fileToken());
          prefixByToken.put(a.fileToken(), "teams/" + sanitizeFolder(t.name()) + "-");
        }
      }
    }
    for (var pr : projects.current()) {
      if (pr.hasDeck() && !tokens.contains(pr.deckFileToken())) {
        tokens.add(pr.deckFileToken());
        prefixByToken.put(pr.deckFileToken(), "submissions/" + sanitizeFolder(pr.team()) + "-deck-");
      }
      var ans = forms.parseAnswers(pr.answersJson());
      for (var a : ans.values()) {
        if (a != null && a.isFile() && !tokens.contains(a.fileToken())) {
          tokens.add(a.fileToken());
          prefixByToken.put(a.fileToken(), "submissions/" + sanitizeFolder(pr.team()) + "-");
        }
      }
    }

    var stored = files.loadAll(tokens);
    var out = new ByteArrayOutputStream();
    Set<String> usedNames = new HashSet<>();
    try (var zip = new ZipOutputStream(out)) {
      for (var f : stored) {
        String base = prefixByToken.getOrDefault(f.meta().token(), "") + f.meta().originalName();
        String name = uniqueName(base, usedNames);
        zip.putNextEntry(new ZipEntry(name));
        zip.write(f.data());
        zip.closeEntry();
      }
    }
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Invictus-hackathon-files.zip\"")
        .body(out.toByteArray());
  }

  private static String sanitizeFolder(String raw) {
    return raw == null ? "entry" : raw.strip().replaceAll("[^a-zA-Z0-9._-]+", "_");
  }

  private static String uniqueName(String candidate, Set<String> used) {
    if (used.add(candidate)) return candidate;
    int i = 2;
    while (!used.add(i + "-" + candidate)) i++;
    return i + "-" + candidate;
  }

  private static ResponseEntity<String> csvResponse(String filename, String body) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
        .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
        .body(body);
  }
}
