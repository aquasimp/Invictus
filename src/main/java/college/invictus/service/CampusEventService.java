package college.invictus.service;

import static college.invictus.domain.CampusEvent.EVENT_ZONE;

import college.invictus.data.CampusEventStore;
import college.invictus.data.FileStore.Scope;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema.Answer;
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

  public CampusEventService(CampusEventStore store, FormService forms, Clock clock) {
    this.store = store;
    this.forms = forms;
    this.clock = clock;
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
    String prefix = details.title().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
        .replaceAll("^-|-$", "");
    if (prefix.length() > 40) prefix = prefix.substring(0, 40).replaceAll("-$", "");
    String slug = (prefix.isEmpty() ? "event" : prefix)
        + "-" + UUID.randomUUID().toString().replace("-", "");
    store.insertEvent(actor.id(), slug, details);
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
    store.insertActivity(event.id(), details);
  }

  @Transactional
  public void editActivity(Organiser actor, String slug, long activityId, ActivityDetails details) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    validateActivityDates(details, activity.details());
    withinEvent(event.details(), details);
    if (details.capacity() != null && details.capacity() < activity.registered()) {
      throw new EventRuleException("Capacity cannot be less than the number already registered.");
    }
    if (activity.registered() > 0 && details.formFields().isEmpty()
        && !activity.details().question().equals(details.question())) {
      throw new EventRuleException("The registration question is fixed while participants are registered.");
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
    if (activity.joinedAt() != null) return activity.registrationStatusValue();
    long now = clock.millis();
    var status = activity.registrationStatus(now);
    if (status != RegistrationStatus.OPEN && status != RegistrationStatus.WAITLIST) {
      throw new EventRuleException(status.label() + " for this activity.");
    }

    var details = activity.details();
    String legacyResponse = "";
    String answersJson = "{}";

    if (!details.formFields().isEmpty()) {
      Map<String, Answer> answers = request != null
          ? forms.collectFromRequest(details.formFields(), request, Map.of(),
              Scope.CAMPUS_REGISTRATION, actor.id(), null, activity.id())
          : Map.of();
      answersJson = forms.writeAnswers(answers);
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
      members = parseTeamMembers(teamMembersText, details.minTeamSize(), details.maxTeamSize());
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
    store.register(activity.id(), actor.id(), now, legacyResponse, cleanTeam, members, entryStatus, passCode, answersJson);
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
    var details = activity.details();
    String legacyResponse = existing.answer();
    String answersJson = existing.answersJson();

    if (!details.formFields().isEmpty()) {
      Map<String, Answer> prev = forms.parseAnswers(existing.answersJson());
      Map<String, Answer> updated = forms.collectFromRequest(
          details.formFields(), request, prev,
          Scope.CAMPUS_REGISTRATION, actor.id(), null, activity.id());
      answersJson = forms.writeAnswers(updated);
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
      members = parseTeamMembers(teamMembersText, details.minTeamSize(), details.maxTeamSize());
    }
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
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    if (activity.joinedAt() == null) return;
    if (!activity.canWithdraw(clock.millis())) {
      throw new EventRuleException("Withdrawal is available before the activity starts and before check-in.");
    }
    store.withdraw(activity.id(), actor.id());
  }

  @Transactional
  public void attendance(Organiser actor, String slug, long activityId, long participant, boolean checked) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    if (store.attendance(activity.id(), participant, checked ? clock.millis() : null) == 0) {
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
    var entry = store.registration(activity.id(), participantId)
        .orElseThrow(() -> new EventRuleException("Registration unavailable."));
    if (!"APPROVED".equals(entry.status())) {
      throw new EventRuleException("This registration is " + entry.status() + " and must be approved before check-in.");
    }
    if (entry.checkedAt() != null) return false;
    store.attendance(activity.id(), participantId, clock.millis());
    return true;
  }

  @Transactional
  public int bulkUpdateStatus(
      Organiser actor, String slug, long activityId, List<Long> participantIds, String status, String note) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    if (participantIds == null || participantIds.isEmpty()) {
      throw new EventRuleException("Select at least one registration.");
    }
    int updated = 0;
    for (Long pid : participantIds) {
      if (pid != null) {
        updateStatusInternal(activity, pid, status, note);
        updated++;
      }
    }
    return updated;
  }

  private void updateStatusInternal(Activity activity, long participantId, String status, String note) {
    String norm = status == null ? "" : status.strip().toUpperCase(Locale.ROOT);
    if (!STATUSES.contains(norm)) {
      throw new EventRuleException("Choose a valid registration status.");
    }
    String cleanNote = note == null || note.isBlank() ? "" : Rules.text(note, "Review note", 400);
    if ("APPROVED".equals(norm) && activity.details().capacity() != null) {
      var entry = store.registration(activity.id(), participantId)
          .orElseThrow(() -> new NotFound("This participant is not registered for this activity."));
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
    var source = owned(actor, slug, false);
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
          ad.allowWaitlist(), ad.approvalMode(), ad.allowEdit(), ad.formFields()));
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
        src.allowWaitlist(), src.approvalMode(), src.allowEdit(), src.formFields());
    store.insertActivity(event.id(), copy);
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
