package college.invictus.service;

import college.invictus.data.CampusEventStore;
import college.invictus.domain.CampusEvent;
import college.invictus.domain.CampusEvent.*;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Admin;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampusEventService {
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
  private final Clock clock;

  public CampusEventService(CampusEventStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  public List<CampusEvent> directory() {
    return store.publishedEvents();
  }

  public EventPage publicPage(String slug, Participant viewer) {
    var event = published(slug, false);
    return new EventPage(event, store.activities(event.id(), viewer == null ? null : viewer.id()));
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
    withinEvent(event.details(), details);
    store.insertActivity(event.id(), details);
  }

  @Transactional
  public void editActivity(Organiser actor, String slug, long activityId, ActivityDetails details) {
    var event = owned(actor, slug, true);
    var activity = activity(event, activityId, null);
    withinEvent(event.details(), details);
    if (details.capacity() != null && details.capacity() < activity.registered()) {
      throw new EventRuleException("Capacity cannot be less than the number already registered.");
    }
    if (activity.registered() > 0 && !activity.details().question().equals(details.question())) {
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
    var event = published(slug, true);
    var activity = activity(event, activityId, actor.id());
    if (activity.joinedAt() != null) return;
    long now = clock.millis();
    var status = activity.registrationStatus(now);
    if (status != RegistrationStatus.OPEN) {
      throw new EventRuleException(status.label() + " for this activity.");
    }
    if (!activity.details().question().equals(question)) {
      throw new EventRuleException("The registration question changed. Reload the event page and try again.");
    }
    String response = question.isEmpty() ? "" : CampusEvent.line(answer, "Registration answer", 240);
    store.register(activity.id(), actor.id(), now, response);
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
}
