package college.invictus.domain;

import java.time.ZoneId;

public record CampusEvent(long id, String slug, Details details, boolean published) {
  public static final ZoneId EVENT_ZONE = ZoneId.of("Asia/Kolkata");
  public record Details(
      String title, String category, String description, String venue, long startsAt, Long endsAt) {
    public Details {
      title = line(title, "Event name", 100);
      category = line(category, "Event type", 50);
      description = Rules.text(description, "Event description", 2000);
      venue = line(venue, "Event venue", 120);
      validateTimes(startsAt, endsAt);
    }
  }

  public record ActivityDetails(
      String title, String description, String venue, long startsAt, Long endsAt,
      Long opensAt, Long closesAt, Integer capacity, String question) {
    public ActivityDetails {
      title = line(title, "Activity name", 100);
      description = Rules.text(description, "Activity description", 2000);
      venue = optionalLine(venue, "Activity venue", 120);
      question = optionalLine(question, "Registration question", 160);
      validateTimes(startsAt, endsAt);
      if (closesAt != null && closesAt > startsAt)
        throw new EventRuleException("Registration must close by the activity start.");
      if (opensAt != null && opensAt >= (closesAt == null ? startsAt : closesAt))
        throw new EventRuleException("Registration must open before it closes.");
      if (capacity != null && capacity < 1)
        throw new EventRuleException("Capacity must be at least one.");
    }

    public long deadline() {
      return closesAt == null ? startsAt : closesAt;
    }
  }

  public record Activity(
      long id, ActivityDetails details, boolean registrationOpen, int registered,
      int checkedIn, Long joinedAt, Long checkedAt) {
    public RegistrationStatus registrationStatus(long now) {
      if (!registrationOpen || now >= details.deadline()) return RegistrationStatus.CLOSED;
      if (details.opensAt() != null && now < details.opensAt()) return RegistrationStatus.UPCOMING;
      return details.capacity() != null && registered >= details.capacity()
          ? RegistrationStatus.FULL : RegistrationStatus.OPEN;
    }

    public boolean canJoin(long now) {
      return joinedAt == null && registrationStatus(now) == RegistrationStatus.OPEN;
    }

    public boolean canWithdraw(long now) {
      return joinedAt != null && checkedAt == null && now < details.startsAt();
    }
  }

  public enum RegistrationStatus {
    OPEN("Registration open"), UPCOMING("Registration opens soon"),
    FULL("Full"), CLOSED("Registration closed");

    private final String label;

    RegistrationStatus(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public record RosterEntry(
      long participantId, String name, String email, String answer, long joinedAt, Long checkedAt) {}

  public record Signup(String slug, String event, String activity, long startsAt, Long checkedAt) {}

  public static String line(String value, String label, int max) {
    String clean = Rules.text(value, label, max);
    if (clean.chars().anyMatch(Character::isISOControl))
      throw new EventRuleException(label + " must fit on one line.");
    return clean;
  }

  private static String optionalLine(String value, String label, int max) {
    return value == null || value.isBlank() ? "" : line(value, label, max);
  }

  private static void validateTimes(long start, Long end) {
    if (end != null && end <= start)
      throw new EventRuleException("The end time must be after the start time.");
  }
}
