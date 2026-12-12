package college.invictus.web;

import static college.invictus.web.Workspace.go;

import college.invictus.data.CertificateStore;
import college.invictus.domain.CampusEvent.ActivityDetails;
import college.invictus.domain.CampusEvent.ApprovalMode;
import college.invictus.domain.CampusEvent.Details;
import college.invictus.domain.CampusEvent.ParticipationMode;
import college.invictus.domain.CampusEvent.RosterEntry;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.Field;
import college.invictus.domain.Organiser;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent.ActivityRules;
import org.springframework.web.multipart.MultipartFile;
import college.invictus.export.CampusRosterCsv;
import college.invictus.export.CertificatePdf;
import college.invictus.service.CampusEventService;
import college.invictus.service.FileService;
import college.invictus.service.FormService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.DateTimeException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/organiser/events")
class CampusOrganiserController {
  private static final String BASE = "/organiser/events";
  private static final String SECTION = "Manage campus events";
  private final Workspace ws;
  private final CampusEventService events;
  private final CertificateStore certs;
  private final CertificatePdf pdf;
  private final FormService forms;
  private final FileService files;
  private final Clock clock;

  CampusOrganiserController(
      Workspace ws,
      CampusEventService events,
      CertificateStore certs,
      CertificatePdf pdf,
      FormService forms,
      FileService files,
      Clock clock) {
    this.ws = ws;
    this.events = events;
    this.certs = certs;
    this.pdf = pdf;
    this.forms = forms;
    this.files = files;
    this.clock = clock;
  }

  @GetMapping
  ModelAndView dashboard() {
    var actor = ws.require(Organiser.class);
    return ws.page("campus-organiser", SECTION, "Manage campus events",
            "Publish one event link for your activities, registrations and schedule.")
        .addObject("events", events.ownedBy(actor));
  }

  @GetMapping("/new")
  ModelAndView newEvent(@RequestParam(defaultValue = "") String type) {
    ws.require(Organiser.class);
    return ws.page("campus-event-form", SECTION, "Create an event", null)
        .addObject("initialType", type);
  }

  @PostMapping
  ResponseEntity<Void> create(@ModelAttribute EventForm form) {
    var slug = events.create(ws.require(Organiser.class), form.details());
    if (Boolean.TRUE.equals(form.setup())) {
      ws.flash("Draft created. Review the registration rules before publishing.");
      return go(BASE + "/" + slug + "/activities/new?prefill=true");
    }
    ws.flash("Draft created. Add the activities students can register for.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}")
  ModelAndView manage(@PathVariable String slug) {
    var actor = ws.require(Organiser.class);
    var page = events.manage(actor, slug);
    return ws.page("campus-manage", SECTION, page.event().details().title(), null)
        .addObject("event", page.event())
        .addObject("activities", page.activities())
        .addObject("bulletins", events.managedBulletins(actor, slug))
        .addObject("now", clock.millis());
  }

  @PostMapping("/{slug}/media")
  ResponseEntity<Void> media(@PathVariable String slug,
      @RequestParam(required = false) MultipartFile banner, @RequestParam(required = false) MultipartFile brochure,
      @RequestParam(defaultValue = "false") boolean removeBanner,
      @RequestParam(defaultValue = "false") boolean removeBrochure) {
    events.media(ws.require(Admin.class), slug, banner, brochure, removeBanner, removeBrochure);
    ws.flash("Event banner and brochure saved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/unpublish")
  ResponseEntity<Void> unpublish(@PathVariable String slug) {
    events.unpublish(ws.require(Admin.class), slug);
    ws.flash("Event returned to drafts. Registrations are preserved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/delete")
  ResponseEntity<Void> delete(@PathVariable String slug, @RequestParam String confirmation) {
    events.delete(ws.require(Admin.class), slug, null, confirmation);
    ws.flash("Event deleted.");
    return go(BASE);
  }

  @PostMapping("/{slug}/activities/{activity}/delete")
  ResponseEntity<Void> deleteActivity(@PathVariable String slug, @PathVariable long activity,
                                      @RequestParam String confirmation) {
    events.delete(ws.require(Admin.class), slug, activity, confirmation);
    ws.flash("Activity deleted.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/announce")
  public ResponseEntity<Void> announce(
      @PathVariable String slug,
      @RequestParam String title,
      @RequestParam String body) {
    events.postBulletin(ws.require(Organiser.class), slug, title, body);
    ws.flash("Event update published.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/duplicate")
  public ResponseEntity<Void> duplicateEvent(@PathVariable String slug) {
    String copySlug = events.duplicateEvent(ws.require(Organiser.class), slug);
    ws.flash("Event duplicated as a draft. Review dates and publish when ready.");
    return go(BASE + "/" + copySlug);
  }

  @GetMapping("/{slug}/edit")
  ModelAndView editEvent(@PathVariable String slug) {
    var event = events.manage(ws.require(Organiser.class), slug).event();
    return ws.page("campus-event-form", SECTION, "Edit event details", event.details().title())
        .addObject("event", event);
  }

  @PostMapping("/{slug}/edit")
  ResponseEntity<Void> edit(@PathVariable String slug, @ModelAttribute EventForm form) {
    events.edit(ws.require(Organiser.class), slug, form.details());
    ws.flash("Event details saved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/publish")
  ResponseEntity<Void> publish(@PathVariable String slug) {
    events.publish(ws.require(Organiser.class), slug);
    ws.flash("Your event is live. Share its public link with students.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/new")
  ModelAndView newActivity(@PathVariable String slug, @RequestParam(defaultValue = "false") boolean prefill) {
    var event = events.manage(ws.require(Organiser.class), slug).event();
    return ws.page("campus-activity-form", SECTION, "Add an activity", event.details().title())
        .addObject("event", event)
        .addObject("prefill", prefill)
        .addObject("rules", ActivityRules.DEFAULT)
        .addObject("schemaJson", "[]")
        .addObject("extensions", FormSchema.ALL_FILE_EXTENSIONS)
        .addObject("presetsJson", forms.writeJson(FormSchema.presets()));
  }

  @PostMapping("/{slug}/activities")
  ResponseEntity<Void> addActivity(@PathVariable String slug, @ModelAttribute ActivityForm form) {
    events.addActivity(ws.require(Organiser.class), slug, form.details(forms));
    ws.flash("Activity added.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/activities/{activity}/duplicate")
  public ResponseEntity<Void> duplicateActivity(@PathVariable String slug, @PathVariable long activity) {
    events.duplicateActivity(ws.require(Organiser.class), slug, activity);
    ws.flash("Activity duplicated with its form fields.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/{activity}/edit")
  ModelAndView editActivity(@PathVariable String slug, @PathVariable long activity) {
    var data = events.manageActivity(ws.require(Organiser.class), slug, activity);
    return ws.page("campus-activity-form", SECTION, "Edit activity", data.event().details().title())
        .addObject("event", data.event())
        .addObject("activity", data.activity())
        .addObject("rules", data.activity().details().rules())
        .addObject("schemaJson", forms.writeSchema(data.activity().details().formFields()))
        .addObject("extensions", FormSchema.ALL_FILE_EXTENSIONS)
        .addObject("presetsJson", forms.writeJson(FormSchema.presets()));
  }

  @PostMapping("/{slug}/activities/{activity}/edit")
  ResponseEntity<Void> saveActivity(
      @PathVariable String slug, @PathVariable long activity, @ModelAttribute ActivityForm form) {
    events.editActivity(ws.require(Organiser.class), slug, activity, form.details(forms));
    ws.flash("Activity details saved.");
    return go(BASE + "/" + slug);
  }

  @PostMapping("/{slug}/activities/{activity}/registration")
  ResponseEntity<Void> registration(
      @PathVariable String slug, @PathVariable long activity, @RequestParam boolean open) {
    events.setRegistrationOpen(ws.require(Organiser.class), slug, activity, open);
    ws.flash(open ? "Registration follows the activity window." : "Registration paused.");
    return go(BASE + "/" + slug);
  }

  @GetMapping("/{slug}/activities/{activity}/roster")
  ModelAndView roster(
      @PathVariable String slug,
      @PathVariable long activity,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String status) {
    var data = events.roster(ws.require(Organiser.class), slug, activity);
    Map<Long, Map<String, Answer>> parsed = new LinkedHashMap<>();
    List<Map<String, Answer>> responseList = new ArrayList<>();
    for (var entry : data.entries()) {
      var ans = forms.parseAnswers(entry.answersJson());
      parsed.put(entry.participantId(), ans);
      responseList.add(ans);
    }
    String query = q.strip().toLowerCase(Locale.ROOT);
    String statusFilter = status.strip().toUpperCase(Locale.ROOT);
    List<RosterEntry> filtered = data.entries().stream()
        .filter(r -> statusFilter.isEmpty() || r.status().equalsIgnoreCase(statusFilter))
        .filter(r -> query.isEmpty()
            || r.name().toLowerCase(Locale.ROOT).contains(query)
            || r.email().toLowerCase(Locale.ROOT).contains(query)
            || r.teamName().toLowerCase(Locale.ROOT).contains(query)
            || r.passCode().toLowerCase(Locale.ROOT).contains(query))
        .toList();

    var summary = FormSchema.summarize(data.activity().details().formFields(), responseList);
    boolean hasFiles = !FormService.collectFileTokens(responseList).isEmpty()
        || data.entries().stream().anyMatch(r -> r.submittedAt() != null);
    var issuedCerts = certs.campusForActivity(activity);
    return ws.page("campus-roster", SECTION, "Activity roster", data.activity().details().title())
        .addObject("event", data.event())
        .addObject("activity", data.activity())
        .addObject("checkedIn", data.checkedIn())
        .addObject("totalCount", data.entries().size())
        .addObject("entries", filtered)
        .addObject("q", q.strip())
        .addObject("statusFilter", statusFilter)
        .addObject("parsedAnswers", parsed)
        .addObject("summary", summary)
        .addObject("hasFiles", hasFiles)
        .addObject("issuedCerts", issuedCerts);
  }

  @GetMapping("/{slug}/activities/{activity}/roster.csv")
  ResponseEntity<String> csv(@PathVariable String slug, @PathVariable long activity) {
    var data = events.roster(ws.require(Organiser.class), slug, activity);
    return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"activity-" + data.activity().id() + "-roster.csv\"")
        .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
        .body(CampusRosterCsv.export(data.activity().details(), data.entries(), forms));
  }

  @GetMapping("/{slug}/activities/{activity}/files.zip")
  ResponseEntity<byte[]> filesZip(@PathVariable String slug, @PathVariable long activity) throws IOException {
    var data = events.roster(ws.require(Organiser.class), slug, activity);
    List<String> tokens = new ArrayList<>();
    Map<String, String> prefixByToken = new LinkedHashMap<>();
    for (var entry : data.entries()) {
      var ans = forms.parseAnswers(entry.answersJson());
      if (entry.submissionToken() != null) {
        tokens.add(entry.submissionToken());
        prefixByToken.put(entry.submissionToken(), "submission-" + entry.participantId() + "-");
      }
      for (var a : ans.values()) {
        if (a != null && a.isFile() && !tokens.contains(a.fileToken())) {
          tokens.add(a.fileToken());
          String who = entry.teamName().isBlank() ? entry.name() : entry.teamName();
          prefixByToken.put(a.fileToken(), who.replaceAll("[^a-zA-Z0-9._-]+", "_") + "-");
        }
      }
    }
    var stored = files.loadAll(tokens);
    var out = new ByteArrayOutputStream();
    Set<String> used = new HashSet<>();
    try (var zip = new ZipOutputStream(out)) {
      for (var f : stored) {
        String base = prefixByToken.getOrDefault(f.meta().token(), "") + f.meta().originalName();
        String name = base;
        int n = 2;
        while (!used.add(name)) {
          name = (n++) + "-" + base;
        }
        zip.putNextEntry(new ZipEntry(name));
        zip.write(f.data());
        zip.closeEntry();
      }
    }
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"activity-" + data.activity().id() + "-files.zip\"")
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .body(out.toByteArray());
  }

  @PostMapping("/{slug}/activities/{activity}/attendance")
  ResponseEntity<Void> attendance(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam long participant, @RequestParam boolean checked) {
    events.attendance(ws.require(Organiser.class), slug, activity, participant, checked);
    ws.flash(checked ? "Participant checked in." : "Check-in cleared.");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @PostMapping("/{slug}/activities/{activity}/checkin-code")
  ResponseEntity<Void> checkInByCode(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam String passCode) {
    boolean fresh = events.checkInByPassCode(ws.require(Organiser.class), slug, activity, passCode);
    ws.flash(fresh ? "Participant checked in by pass code." : "Already checked in (original time preserved).");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @PostMapping("/{slug}/activities/{activity}/status")
  ResponseEntity<Void> status(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam long participant, @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    events.updateStatus(ws.require(Organiser.class), slug, activity, participant, status, note);
    ws.flash("Registration status updated.");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @PostMapping("/{slug}/activities/{activity}/bulk-status")
  ResponseEntity<Void> bulkStatus(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam(value = "participants", required = false) List<Long> participants,
      @RequestParam String status,
      @RequestParam(defaultValue = "") String note) {
    int count = events.bulkUpdateStatus(ws.require(Organiser.class), slug, activity, participants, status, note);
    ws.flash("Updated status for " + count + " registration(s).");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @PostMapping("/{slug}/activities/{activity}/award")
  ResponseEntity<Void> award(
      @PathVariable String slug, @PathVariable long activity,
      @RequestParam long participant, @RequestParam(defaultValue = "") String awardLabel) {
    events.setAward(ws.require(Organiser.class), slug, activity, participant, awardLabel);
    ws.flash("Award saved. Click 'Issue certificates' to generate or update PDF credentials.");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @PostMapping("/{slug}/activities/{activity}/certificates/issue")
  ResponseEntity<Void> issueCertificates(@PathVariable String slug, @PathVariable long activity) {
    int count = events.issueCertificates(ws.require(Organiser.class), slug, activity);
    ws.flash("Issued/updated " + count + " verifiable campus certificate(s).");
    return go(BASE + "/" + slug + "/activities/" + activity + "/roster");
  }

  @GetMapping("/{slug}/activities/{activity}/certificates.zip")
  ResponseEntity<byte[]> certificatesZip(@PathVariable String slug, @PathVariable long activity) throws IOException {
    events.manageActivity(ws.require(Organiser.class), slug, activity);
    var out = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(out)) {
      for (var c : certs.campusForActivity(activity)) {
        zip.putNextEntry(new ZipEntry("Invictus-" + c.code() + ".pdf"));
        zip.write(pdf.render(c));
        zip.closeEntry();
      }
    }
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"activity-" + activity + "-certificates.zip\"")
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .body(out.toByteArray());
  }

  record EventForm(String title, String category, String description, String venue,
                   String startsAt, String endsAt, Boolean setup) {
    Details details() {
      return new Details(title, category, description, venue, start(startsAt), time(endsAt));
    }
  }

  record ActivityForm(
      String title, String description, String venue, String startsAt,
      String endsAt, String opensAt, String closesAt, String capacity,
      String question, String participationMode, Integer minTeamSize, Integer maxTeamSize,
      Boolean allowWaitlist, String approvalMode, Boolean allowEdit, Boolean allowEditPresent,
      String schemaJson, Boolean memberDetails, Boolean requireWoman, Boolean submissions, String submitFrom,
      String submitBy, List<String> formats, Integer maxMb, String instructions, Boolean replaceable) {
    ActivityDetails details(FormService forms) {
      ParticipationMode mode = "TEAM".equalsIgnoreCase(participationMode)
          ? ParticipationMode.TEAM : ParticipationMode.INDIVIDUAL;
      ApprovalMode approval = "ORGANISER_REVIEW".equalsIgnoreCase(approvalMode)
          ? ApprovalMode.ORGANISER_REVIEW : ApprovalMode.INSTANT;
      int minTeam = minTeamSize == null ? (mode == ParticipationMode.TEAM ? 2 : 1) : minTeamSize;
      int maxTeam = maxTeamSize == null ? 6 : maxTeamSize;
      boolean waitlist = Boolean.TRUE.equals(allowWaitlist);
      boolean editable = Boolean.TRUE.equals(allowEditPresent)
          ? Boolean.TRUE.equals(allowEdit)
          : (allowEdit == null || allowEdit);
      List<Field> fields = (schemaJson == null || schemaJson.isBlank())
          ? List.of()
          : forms.parseSchema(schemaJson);
      boolean enabled = Boolean.TRUE.equals(submissions);
      if (enabled && (formats == null || formats.isEmpty() || !FormSchema.ALL_FILE_EXTENSIONS.containsAll(formats)))
        throw new EventRuleException("Choose at least one supported submission format.");
      if (maxMb != null && (maxMb < 1 || maxMb > 25))
        throw new EventRuleException("Choose a file size between 1 and 25 MB.");
      boolean teams = mode == ParticipationMode.TEAM;
      var rules = new ActivityRules(teams && Boolean.TRUE.equals(memberDetails), teams && Boolean.TRUE.equals(requireWoman),
          enabled, time(submitFrom), time(submitBy), new FormSchema.FileConfig(formats, maxMb == null ? 15 : maxMb),
          instructions, Boolean.TRUE.equals(replaceable));
      return new ActivityDetails(
          title, description, venue, start(startsAt), time(endsAt),
          time(opensAt), time(closesAt), seats(capacity), question,
          mode, minTeam, maxTeam, waitlist, approval, editable, fields, rules);
    }
  }

  private static long start(String entered) {
    Long value = time(entered);
    if (value == null) throw new EventRuleException("Enter a start date and time.");
    return value;
  }

  private static Long time(String entered) {
    if (entered == null || entered.isBlank()) return null;
    try {
      return EventTime.fromLocal(entered).toEpochMilli();
    } catch (DateTimeException | ArithmeticException invalid) {
      throw new EventRuleException("Enter a valid date and time in IST.");
    }
  }

  private static Integer seats(String entered) {
    if (entered == null || entered.isBlank()) return null;
    try {
      return Integer.valueOf(entered);
    } catch (NumberFormatException ex) {
      throw new EventRuleException("Enter a whole number for capacity.");
    }
  }
}
