package college.invictus.service;

import static college.invictus.domain.CampusEvent.EVENT_ZONE;

import college.invictus.data.CampusEventStore;
import college.invictus.data.FileStore.Scope;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema.Answer;
import org.springframework.web.multipart.MultipartFile;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.domain.Rules;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampusEventService {
  private static final Set<String> STATUSES = Set.of("APPROVED", "PENDING_REVIEW", "WAITLISTED", "REJECTED");

  public static class NotFound extends RuntimeException {
    public NotFound(String message) {
      super(message);
    }
  }

  public record EventPage(CampusEvent event, List<Activity> activities) {}
  public record ManagedActivity(CampusEvent event, Activity activity) {}
  public record ActivityRoster(CampusEvent event, Activity activity, List<RosterEntry> entries) {
    public long checkedIn() {
      return entries.stream().filter(r -> r.checkedAt() != null).count();
    }
  }

  private final CampusEventStore store;
  private final FormService forms;
  private final Clock clock;
  private final FileService files;

  public CampusEventService(CampusEventStore store, FormService forms, Clock clock, FileService files) {
    this.files = files;
    this.store = store;
    this.forms = forms;
    this.clock = clock;
  }

  public Homepage homepage() {
    return store.homepage(false);
  }

  @Transactional
  public void configure(Admin admin, Homepage settings) {
    if (!Set.of("OFF", "DEFAULT", "JUDGED").contains(settings.banner())) published(settings.banner(), true);
    store.homepage(settings);
  }

  @Transactional
  public void media(Admin admin, String slug, MultipartFile banner, MultipartFile brochure,
                    boolean removeBanner, boolean removeBrochure) {
    var event = owned(admin, slug, true);
    var media = files.updateMedia(admin, banner, brochure, event.banner(), event.brochure(), removeBanner, removeBrochure);
    store.media(event.id(), media.banner(), media.brochure());
  }

  @Transactional
  public void unpublish(Admin admin, String slug) {
    store.unpublish(owned(admin, slug, true));
  }

  @Transactional
  public void delete(Admin admin, String slug, Long activityId, String confirmation) {
    var event = owned(admin, slug, true);
    var activity = activityId == null ? null : activity(event, activityId, null);
    String title = activity == null ? event.details().title() : activity.details().title();
    if (!title.equals(confirmation)) throw new EventRuleException("Type the exact name to confirm deletion.");
    if (activity == null) {
      store.deleteEvent(event);
    } else {
      store.deleteActivity(activity.id());
      if (store.activities(event.id(), null).isEmpty()) store.unpublish(event);
    }
  }

  @Transactional
  public void submit(Participant actor, String slug, long activityId, MultipartFile file) {
    submit(actor, slug, activityId, file, null);
  }

  @Transactional
  public void submit(Participant actor, String slug, long activityId, MultipartFile file, String version) {
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    var rules = activity.details().rules();
    long now = clock.millis();
    if (!rules.accepting(now)) throw new EventRuleException("Submissions are closed.");
    var entry = store.registration(activity.id(), actor.id())
        .orElseThrow(() -> new EventRuleException("Register for this activity first."));
    forms.checkVersion(version, activity.id(), activity.details(), entry);
    if (!"APPROVED".equals(entry.status())) throw new EventRuleException("Only approved participants can submit.");
    if (!rules.replaceable() && entry.submittedAt() != null)
      throw new EventRuleException("Submission already received. Replacements are disabled.");
    var upload = files.saveUpload(file, "Submission", rules.formats(), Scope.CAMPUS_SUBMISSION,
        actor.id(), null, activityId, entry.submissionToken());
    if (upload.fileToken().equals(entry.submissionToken())) return;
    store.submit(activityId, actor.id(), upload.fileToken(), now);
    store.removeFile(entry.submissionToken());
  }

  public List<CampusEvent> directory() {
    return store.publishedEvents();
  }

  public EventPage publicPage(String slug, Participant viewer) {
    var event = published(slug, false);
    return new EventPage(event, store.activities(event.id(), viewer == null ? null : viewer.id()));
  }

  public List<CampusBulletin> bulletins(String slug) {
    var event = published(slug, false);
    return store.bulletins(event.id());
  }

  public List<CampusBulletin> managedBulletins(Organiser actor, String slug) {
    var event = owned(actor, slug, false);
    return store.bulletins(event.id());
  }

  public List<CampusEvent> ownedBy(Organiser actor) {
    return actor instanceof Admin ? store.allEvents() : store.ownedEvents(actor.id());
  }

  public EventPage manage(Organiser actor, String slug) {
    var event = owned(actor, slug, false);
    return new EventPage(event, store.activities(event.id(), null));
  }

  public ManagedActivity manageActivity(Organiser actor, String slug, long activityId) {
    var event = owned(actor, slug, false);
    return new ManagedActivity(event, activity(event, activityId, null));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public ActivityRoster roster(Organiser actor, String slug, long activityId) {
    var data = manageActivity(actor, slug, activityId);
    return new ActivityRoster(data.event(), data.activity(), store.roster(activityId));
  }

  public List<Signup> signups(Participant actor) {
    return store.signups(actor.id());
  }

  @Transactional
  public String create(Organiser actor, Details details) {
    long today = todayAtMidnight();
    validateDate(details.startsAt(), null, today, "Event start");
    validateDate(details.endsAt(), null, today, "Event end");
    // Serialize name allocation so simultaneous drafts cannot claim the same URL.
    var settings = store.homepage(true);
    if (!(actor instanceof Admin) && !settings.allowOrganisers())
      throw new EventRuleException("Only admins can create events.");
    String slug = store.availableSlug(details.title());
    store.insertEvent(actor.id(), slug, details, clock.millis());
    return slug;
  }

  @Transactional
  public void edit(Organiser actor, String slug, Details details) {
    var event = owned(actor, slug, true);
    long today = todayAtMidnight();
    validateDate(details.startsAt(), event.details().startsAt(), today, "Event start");
    validateDate(details.endsAt(), event.details().endsAt(), today, "Event end");
    for (var activity : store.activities(event.id(), null)) {
      withinEvent(details, activity.details());
      checkSize(details, activity.details());
    }
    store.updateEvent(event.id(), details);
  }

  @Transactional
  public void publish(Organiser actor, String slug) {
    var event = owned(actor, slug, true);
    if (event.published()) return;
    if (store.activities(event.id(), null).isEmpty()) {
      throw new EventRuleException("Add at least one activity before publishing.");
    }
    store.publish(event.id());
  }

  @Transactional
  public void addActivity(Organiser actor, String slug, ActivityDetails details) {
    var event = owned(actor, slug, true);
    validateActivityDates(details, null);
    withinEvent(event.details(), details);
    checkSize(event.details(), details);
    store.insertActivity(event.id(), details);
  }

  @Transactional
  public void editActivity(Organiser actor, String slug, long activityId, ActivityDetails details) {
    editActivity(actor, slug, activityId, details, null);
  }

  @Transactional
  public void editActivity(Organiser actor, String slug, long activityId, ActivityDetails details, String version) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    forms.checkVersion(version, activity.id(), activity.details());
    validateActivityDates(details, activity.details());
    withinEvent(event.details(), details);
    checkSize(event.details(), details);
    if (details.capacity() != null && details.capacity() < activity.registered()) {
      throw new EventRuleException("Capacity cannot be less than the number already registered.");
    }
    var previous = activity.details();
    var entries = store.roster(activity.id());
    if (!entries.isEmpty() && previous.rules().memberDetails() != details.rules().memberDetails())
      throw new EventRuleException("Keep the team details format while registrations exist.");
    if (entries.stream().anyMatch(r -> !r.answer().isBlank())
        && (!previous.question().equals(details.question()) || !details.formFields().isEmpty()))
      throw new EventRuleException("The registration question already has answers. Keep the original question.");
    forms.protectAnswers(previous.formFields(), details.formFields(),
        entries.stream().map(RosterEntry::answersJson).toList());
    if (previous.participationMode() != details.participationMode()
        || details.minTeamSize() > previous.minTeamSize() || details.maxTeamSize() < previous.maxTeamSize()
        || (!previous.rules().requireWoman() && details.rules().requireWoman())) {
      for (var entry : entries) {
        int count = entry.teamMembers().size() + 1;
        if (previous.participationMode() != details.participationMode()
            || count < details.minTeamSize() || count > details.maxTeamSize()
            || (details.rules().requireWoman() && entry.members().stream().noneMatch(m -> m.gender().equals("Woman"))))
          throw new EventRuleException("These team rules conflict with existing registrations.");
      }
    }
    store.updateActivity(activity.id(), details);
  }

  @Transactional
  public void setRegistrationOpen(Organiser actor, String slug, long activityId, boolean open) {
    var event = owned(actor, slug, true);
    store.registrationOpen(activity(event, activityId, null).id(), open);
  }

  @Transactional
  public void join(Participant actor, String slug, long activityId, String question, String answer) {
    join(actor, slug, activityId, question, answer, "", "", null);
  }

  @Transactional
  public String join(
      Participant actor,
      String slug,
      long activityId,
      String question,
      String answer,
      String teamName,
      String teamMembersText,
      HttpServletRequest request) {
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    var prior = activity.joinedAt() == null ? null : store.registration(activity.id(), actor.id()).orElseThrow();
    forms.checkRequest(request, activity.id(), activity.details());
    if (prior != null && question.isBlank() && answer.isBlank() && teamName.isBlank() && teamMembersText.isBlank()
        && (request == null || request.getParameterMap().keySet().stream().noneMatch(k -> k.startsWith("cf_"))
            && !(request instanceof org.springframework.web.multipart.MultipartHttpServletRequest m && !m.getFileMap().isEmpty()))) {
      return prior.status();
    }
    long now = clock.millis();
    var status = activity.registrationStatus(now);
    if (prior == null && status != RegistrationStatus.OPEN && status != RegistrationStatus.WAITLIST) {
      throw new EventRuleException(status.label() + " for this activity.");
    }

    var details = activity.details();
    checkSize(event.details(), details);
    String legacyResponse = "";
    Map<String, Answer> answers = Map.of();
    var existingAnswers = prior == null ? Map.<String, Answer>of() : forms.parseAnswers(prior.answersJson());

    if (!details.formFields().isEmpty()) {
      answers = forms.collectFromRequest(details.formFields(), request, existingAnswers,
          Scope.CAMPUS_REGISTRATION, actor.id(), null, activity.id());
    } else if (!details.question().isEmpty()) {
      if (!details.question().equals(question)) {
        throw new EventRuleException("The registration question changed. Reload the event page and try again.");
      }
      legacyResponse = CampusEvent.line(answer, "Registration answer", 240);
    }

    String cleanTeam = "";
    List<String> members = List.of();
    if (details.isTeamActivity()) {
      cleanTeam = CampusEvent.line(teamName, "Team name", 80);
      if (!details.rules().memberDetails())
        members = parseTeamMembers(teamMembersText, details.minTeamSize(), details.maxTeamSize());
    }

    var profiles = profiles(actor, activity, request);
    if (!profiles.isEmpty()) members = profiles.stream().skip(1).map(Member::name).toList();

    if (prior != null) {
      if (!prior.answer().equals(legacyResponse) || !prior.teamName().equals(cleanTeam)
          || !prior.teamMembers().equals(members) || !prior.members().equals(profiles)
          || !existingAnswers.equals(answers))
        throw new EventRuleException("You already registered with different details. Review your saved response before editing.");
      return prior.status();
    }

    String entryStatus;
    if (status == RegistrationStatus.WAITLIST) {
      entryStatus = "WAITLISTED";
    } else if (details.approvalMode() == ApprovalMode.ORGANISER_REVIEW) {
      entryStatus = "PENDING_REVIEW";
    } else {
      entryStatus = "APPROVED";
    }

    String passCode = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
    store.register(activity.id(), actor.id(), now, legacyResponse, cleanTeam, members, entryStatus, passCode, forms.writeAnswers(answers));
    store.members(activity.id(), actor.id(), profiles);
    return entryStatus;
  }

  @Transactional
  public void editResponse(
      Participant actor,
      String slug,
      long activityId,
      String question,
      String answer,
      String teamName,
      String teamMembersText,
      HttpServletRequest request) {
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    if (activity.joinedAt() == null) {
      throw new EventRuleException("Register for this activity first.");
    }
    if (!activity.canEditResponse(clock.millis())) {
      throw new EventRuleException("Editing registration responses is closed for this activity.");
    }
    var existing = store.registration(activity.id(), actor.id())
        .orElseThrow(() -> new EventRuleException("Registration not found."));
    forms.checkRequest(request, activity.id(), activity.details(), existing);
    var details = activity.details();
    checkSize(event.details(), details);
    String legacyResponse = existing.answer();
    String answersJson = existing.answersJson();

    if (!details.formFields().isEmpty()) {
      Map<String, Answer> prev = forms.parseAnswers(existing.answersJson());
      Map<String, Answer> updated = forms.collectFromRequest(
          details.formFields(), request, prev,
          Scope.CAMPUS_REGISTRATION, actor.id(), null, activity.id());
      answersJson = forms.writeAnswers(updated);
      files.removeReplaced(prev, updated, Scope.CAMPUS_REGISTRATION, actor.id(), null, activity.id());
    } else if (!details.question().isEmpty()) {
      if (!details.question().equals(question)) {
        throw new EventRuleException("The registration question changed. Reload the event page and try again.");
      }
      legacyResponse = CampusEvent.line(answer, "Registration answer", 240);
    }

    String cleanTeam = existing.teamName();
    List<String> members = existing.teamMembers();
    if (details.isTeamActivity()) {
      cleanTeam = CampusEvent.line(teamName, "Team name", 80);
      if (!details.rules().memberDetails())
        members = parseTeamMembers(teamMembersText, details.minTeamSize(), details.maxTeamSize());
    }
    var profiles = profiles(actor, activity, request);
    if (!profiles.isEmpty()) members = profiles.stream().skip(1).map(Member::name).toList();
    store.members(activity.id(), actor.id(), profiles);
    store.updateRegistration(activity.id(), actor.id(), legacyResponse, cleanTeam, members, answersJson, clock.millis());
  }

  @Transactional
  public void updateStatus(
      Organiser actor, String slug, long activityId, long participantId, String status, String note) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    updateStatusInternal(activity, participantId, status, note);
  }

  @Transactional
  public void withdraw(Participant actor, String slug, long activityId) {
    withdraw(actor, slug, activityId, null);
  }

  @Transactional
  public void withdraw(Participant actor, String slug, long activityId, String version) {
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    if (activity.joinedAt() == null) return;
    forms.checkVersion(version, activity.id(), activity.details(), store.registration(activityId, actor.id()).orElseThrow());
    if (!activity.canWithdraw(clock.millis())) {
      throw new EventRuleException("Withdrawal is available before the activity starts and before check-in.");
    }
    store.withdraw(activity.id(), actor.id());
  }

  @Transactional
  public void attendance(Organiser actor, String slug, long activityId, long participant, boolean checked) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    if (checked) {
      checkIn(activity.id(), participant);
    } else if (store.attendance(activity.id(), participant, null) == 0) {
      throw new NotFound("This participant is not registered for this activity.");
    }
  }

  @Transactional
  public boolean checkInByPassCode(Organiser actor, String slug, long activityId, String passCode) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    String clean = CampusEvent.line(passCode, "Pass code", 20).toUpperCase(Locale.ROOT);
    long participantId = store.findParticipantByPassCode(activity.id(), clean)
        .orElseThrow(() -> new EventRuleException("No registration in this activity has pass code " + clean + "."));
    return checkIn(activity.id(), participantId);
  }

  private boolean checkIn(long activityId, long participantId) {
    var entry = store.registration(activityId, participantId)
        .orElseThrow(() -> new NotFound("This participant is not registered for this activity."));
    if (!"APPROVED".equals(entry.status())) {
      throw new EventRuleException("This registration is " + entry.status() + " and must be approved before check-in.");
    }
    if (entry.checkedAt() != null) return false;
    if (store.attendance(activityId, participantId, clock.millis()) != 1)
      throw new NotFound("This participant is not registered for this activity.");
    return true;
  }

  @Transactional
  public int bulkUpdateStatus(
      Organiser actor, String slug, long activityId, List<Long> participantIds, String status, String note) {
    var event = owned(actor, slug, true);
    var selected = PeopleService.selection(participantIds, "registration");
    for (long pid : selected) {
      updateStatusInternal(activity(event, activityId, null), pid, status, note);
    }
    return selected.size();
  }

  private void updateStatusInternal(Activity activity, long participantId, String status, String note) {
    String norm = status == null ? "" : status.strip().toUpperCase(Locale.ROOT);
    if (!STATUSES.contains(norm)) {
      throw new EventRuleException("Choose a valid registration status.");
    }
    String cleanNote = note == null || note.isBlank() ? "" : Rules.text(note, "Review note", 400);
    var entry = store.registration(activity.id(), participantId)
        .orElseThrow(() -> new NotFound("This participant is not registered for this activity."));
    if (entry.checkedAt() != null && !"APPROVED".equals(norm))
      throw new EventRuleException("Undo check-in before changing an approved registration.");
    if (("APPROVED".equals(norm) || "PENDING_REVIEW".equals(norm)) && activity.details().capacity() != null) {
      boolean occupiesSeat = "APPROVED".equals(entry.status()) || "PENDING_REVIEW".equals(entry.status());
      if (!occupiesSeat && activity.registered() >= activity.details().capacity()) {
        throw new EventRuleException("Activity is at capacity. Increase capacity or waitlist another seat first.");
      }
    }
    if (store.updateStatus(activity.id(), participantId, norm, cleanNote) == 0) {
      throw new NotFound("This participant is not registered for this activity.");
    }
  }

  @Transactional
  public void setAward(Organiser actor, String slug, long activityId, long participantId, String awardLabel) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    String clean = awardLabel == null || awardLabel.isBlank() ? "" : CampusEvent.line(awardLabel, "Award", 80);
    if (store.updateAward(activity.id(), participantId, clean) == 0) {
      throw new NotFound("This participant is not registered for this activity.");
    }
  }

  @Transactional
  public int issueCertificates(Organiser actor, String slug, long activityId) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    return store.issueCertificatesForActivity(
        event.id(), event.details().title(), activity.id(), activity.details().title(), clock.millis());
  }

  @Transactional
  public void postBulletin(Organiser actor, String slug, String title, String body) {
    var event = owned(actor, slug, true);
    store.insertBulletin(
        event.id(),
        CampusEvent.line(title, "Announcement title", 100),
        Rules.text(body, "Announcement message", 600),
        clock.millis(),
        actor.name());
  }

  @Transactional
  public String duplicateEvent(Organiser actor, String slug) {
    var source = owned(actor, slug, true);
    var d = source.details();
    long today = todayAtMidnight();
    long duration = d.endsAt() == null ? 0 : (d.endsAt() - d.startsAt());
    long newStart = Math.max(d.startsAt(), today + 86_400_000L);
    Long newEnd = d.endsAt() == null ? null : newStart + duration;
    String copyTitle = (d.title().length() > 90 ? d.title().substring(0, 90) : d.title()) + " (Copy)";
    String newSlug = create(actor, new Details(copyTitle, d.category(), d.description(), d.venue(), newStart, newEnd));
    var created = owned(actor, newSlug, true);
    for (var act : store.activities(source.id(), null)) {
      var ad = act.details();
      long actOffset = ad.startsAt() - d.startsAt();
      long newActStart = newStart + Math.max(0, actOffset);
      Long newActEnd = ad.endsAt() == null ? null : newActStart + (ad.endsAt() - ad.startsAt());
      Long newOpen = ad.opensAt() == null ? null : Math.max(today, newActStart - (ad.startsAt() - ad.opensAt()));
      Long newClose = ad.closesAt() == null ? null : Math.min(newActStart, Math.max(today, newActStart - (ad.startsAt() - ad.closesAt())));
      if (newOpen != null && newOpen >= (newClose == null ? newActStart : newClose)) newOpen = null;
      store.insertActivity(created.id(), new ActivityDetails(
          ad.title(), ad.description(), ad.venue(), newActStart, newActEnd, newOpen, newClose,
          ad.capacity(), ad.question(), ad.participationMode(), ad.minTeamSize(), ad.maxTeamSize(),
          ad.allowWaitlist(), ad.approvalMode(), ad.allowEdit(), ad.formFields(), ad.rules().shifted(newStart - d.startsAt())));
    }
    return newSlug;
  }

  @Transactional
  public void duplicateActivity(Organiser actor, String slug, long activityId) {
    var event = owned(actor, slug, true);
    var src = activity(event, activityId, null).details();
    String copyTitle = (src.title().length() > 90 ? src.title().substring(0, 90) : src.title()) + " (Copy)";
    var copy = new ActivityDetails(
        copyTitle, src.description(), src.venue(), src.startsAt(), src.endsAt(),
        src.opensAt(), src.closesAt(), src.capacity(), src.question(),
        src.participationMode(), src.minTeamSize(), src.maxTeamSize(),
        src.allowWaitlist(), src.approvalMode(), src.allowEdit(), src.formFields(), src.rules());
    store.insertActivity(event.id(), copy);
  }

  private void checkSize(Details event, ActivityDetails activity) {
    if (activity.isTeamActivity() && event.category().toLowerCase(Locale.ROOT).contains("hackathon")
        && activity.maxTeamSize() > 6)
      throw new EventRuleException("Hackathon teams can have at most six members including the leader.");
  }

  private List<Member> profiles(Participant actor, Activity activity, HttpServletRequest request) {
    var details = activity.details();
    if (!details.isTeamActivity() || !details.rules().memberDetails()) return List.of();
    if (request == null) throw new EventRuleException("Enter the team details.");
    var members = new ArrayList<Member>();
    members.add(new Member(actor.name(), actor.email(), request.getParameter("leaderCollege"),
        details.rules().requireWoman() ? request.getParameter("leaderGender") : ""));
    String[] names = request.getParameterValues("memberName");
    String[] emails = request.getParameterValues("memberEmail");
    String[] colleges = request.getParameterValues("memberCollege");
    String[] genders = request.getParameterValues("memberGender");
    int count = names == null ? 0 : names.length;
    if (count + 1 < details.minTeamSize() || count + 1 > details.maxTeamSize())
      throw new EventRuleException("Team size including you must be between " + details.minTeamSize()
          + " and " + details.maxTeamSize() + ".");
    if ((emails == null ? 0 : emails.length) != count || (colleges == null ? 0 : colleges.length) != count
        || (details.rules().requireWoman() && (genders == null ? 0 : genders.length) != count))
      throw new EventRuleException("Complete each member's details.");
    for (int i = 0; i < count; i++)
      members.add(new Member(names[i], emails[i], colleges[i], details.rules().requireWoman() ? genders[i] : ""));
    if (details.rules().requireWoman() && (members.stream().anyMatch(m -> m.gender().isBlank())
        || members.stream().noneMatch(m -> m.gender().equals("Woman"))))
      throw new EventRuleException("Include at least one female member, counting the leader, and complete gender selections.");
    var emailsUsed = new HashSet<String>();
    for (var member : members)
      if (!emailsUsed.add(member.email())) throw new EventRuleException("Each member needs a different email address.");
    for (var existing : store.roster(activity.id())) {
      if (existing.participantId() == actor.id()) continue;
      if (emailsUsed.contains(existing.email()) || existing.members().stream().anyMatch(m -> emailsUsed.contains(m.email())))
        throw new EventRuleException("A member is already registered for this activity.");
    }
    return List.copyOf(members);
  }

  private List<String> parseTeamMembers(String raw, int minSize, int maxSize) {
    List<String> members = new ArrayList<>();
    if (raw != null && !raw.isBlank()) {
      for (String part : raw.split("[,\\r\\n]+")) {
        String clean = part.strip();
        if (!clean.isEmpty()) {
          if (clean.length() > 80) throw new EventRuleException("Each teammate name must fit within 80 characters.");
          members.add(clean);
        }
      }
    }
    int total = 1 + members.size();
    if (total < minSize || total > maxSize) {
      throw new EventRuleException("Team size including you must be between "
          + minSize + " and " + maxSize + " members (currently " + total + ").");
    }
    return List.copyOf(members);
  }

  // The parent row serialises edits, registration and attendance for this event only.
  private CampusEvent owned(Organiser actor, String slug, boolean lock) {
    return (actor instanceof Admin ? store.event(slug, lock) : store.ownedEvent(slug, actor.id(), lock))
        .orElseThrow(() -> new NotFound("Campus event unavailable."));
  }

  private CampusEvent published(String slug, boolean lock) {
    return store.publishedEvent(slug, lock)
        .orElseThrow(() -> new NotFound("Campus event unavailable."));
  }

  private Activity activity(CampusEvent event, long id, Long participant) {
    return store.activity(event.id(), id, participant)
        .orElseThrow(() -> new NotFound("Activity unavailable for this event."));
  }

  private void withinEvent(Details event, ActivityDetails activity) {
    long activityEnd = activity.endsAt() == null ? activity.startsAt() : activity.endsAt();
    if (activity.startsAt() < event.startsAt()
        || (event.endsAt() != null && activityEnd > event.endsAt())) {
      throw new EventRuleException("Activity times must fall within the event dates.");
    }
  }

  private void validateActivityDates(ActivityDetails details, ActivityDetails saved) {
    long today = todayAtMidnight();
    validateDate(details.startsAt(), saved == null ? null : saved.startsAt(), today, "Activity start");
    validateDate(details.endsAt(), saved == null ? null : saved.endsAt(), today, "Activity end");
    if (details.rules().submissions()) {
      validateDate(details.rules().submitFrom(), saved == null ? null : saved.rules().submitFrom(), today, "Submission opening");
      validateDate(details.rules().submitBy(), saved == null ? null : saved.rules().submitBy(), today, "Submission deadline");
    }
    validateDate(details.opensAt(), saved == null ? null : saved.opensAt(), today, "Registration opening");
    validateDate(details.closesAt(), saved == null ? null : saved.closesAt(), today, "Registration cutoff");
  }

  private long todayAtMidnight() {
    return LocalDate.now(clock.withZone(EVENT_ZONE)).atStartOfDay(EVENT_ZONE).toInstant().toEpochMilli();
  }

  private void validateDate(Long entered, Long saved, long today, String label) {
    if (entered != null && entered < today && !entered.equals(saved)) {
      throw new EventRuleException(label + " must be today or later (IST).");
    }
  }
}
