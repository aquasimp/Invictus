package college.invictus.domain;

import college.invictus.domain.FormSchema.Field;
import java.time.ZoneId;
import java.util.List;

public record CampusEvent(long id, String slug, Details details, boolean published) {
  public static final ZoneId EVENT_ZONE = ZoneId.of("Asia/Kolkata");

  public enum ParticipationMode {
    INDIVIDUAL("Individual"),
    TEAM("Team");

    private final String label;

    ParticipationMode(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public enum ApprovalMode {
    INSTANT("Instant confirmation"),
    ORGANISER_REVIEW("Organiser approval / screening");

    private final String label;

    ApprovalMode(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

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
      Long opensAt, Long closesAt, Integer capacity, String question,
      ParticipationMode participationMode, int minTeamSize, int maxTeamSize,
      boolean allowWaitlist, ApprovalMode approvalMode, boolean allowEdit,
      List<Field> formFields) {

    public ActivityDetails(
        String title, String description, String venue, long startsAt, Long endsAt,
        Long opensAt, Long closesAt, Integer capacity, String question) {
      this(title, description, venue, startsAt, endsAt, opensAt, closesAt, capacity, question,
          ParticipationMode.INDIVIDUAL, 1, 4, false, ApprovalMode.INSTANT, true, List.of());
    }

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
      participationMode = participationMode == null ? ParticipationMode.INDIVIDUAL : participationMode;
      if (participationMode == ParticipationMode.TEAM) {
        if (minTeamSize < 1 || minTeamSize > 10)
          throw new EventRuleException("Minimum team size must be between 1 and 10.");
        if (maxTeamSize < minTeamSize || maxTeamSize > 10)
          throw new EventRuleException("Maximum team size must be between minimum size and 10.");
      } else {
        minTeamSize = 1;
        maxTeamSize = Math.max(1, maxTeamSize);
      }
      approvalMode = approvalMode == null ? ApprovalMode.INSTANT : approvalMode;
      formFields = formFields == null ? List.of() : FormSchema.validateSchema(formFields);
    }

    public long deadline() {
      return closesAt == null ? startsAt : closesAt;
    }

    public boolean isTeamActivity() {
      return participationMode == ParticipationMode.TEAM;
    }

    public List<Field> effectiveFormFields() {
      if (!formFields.isEmpty()) return formFields;
      return List.of();
    }
  }

  public record Activity(
      long id, ActivityDetails details, boolean registrationOpen, int registered,
      int checkedIn, Long joinedAt, Long checkedAt,
      String registrationStatusValue, String teamName, String passCode, String answersJson) {

    public Activity(
        long id, ActivityDetails details, boolean registrationOpen, int registered,
        int checkedIn, Long joinedAt, Long checkedAt) {
      this(id, details, registrationOpen, registered, checkedIn, joinedAt, checkedAt,
          "APPROVED", "", "", "{}");
    }

    public RegistrationStatus registrationStatus(long now) {
      if (!registrationOpen || now >= details.deadline()) return RegistrationStatus.CLOSED;
      if (details.opensAt() != null && now < details.opensAt()) return RegistrationStatus.UPCOMING;
      if (details.capacity() != null && registered >= details.capacity()) {
        return details.allowWaitlist() ? RegistrationStatus.WAITLIST : RegistrationStatus.FULL;
      }
      return RegistrationStatus.OPEN;
    }

    public boolean canJoin(long now) {
      if (joinedAt != null) return false;
      var status = registrationStatus(now);
      return status == RegistrationStatus.OPEN || status == RegistrationStatus.WAITLIST;
    }

    public boolean canWithdraw(long now) {
      return joinedAt != null && checkedAt == null && now < details.startsAt();
    }

    public boolean canEditResponse(long now) {
      return joinedAt != null && details.allowEdit() && registrationOpen && now < details.deadline();
    }
  }

  public enum RegistrationStatus {
    OPEN("Registration open"), UPCOMING("Registration opens soon"),
    FULL("Full"), WAITLIST("Waitlist open"), CLOSED("Registration closed");

    private final String label;

    RegistrationStatus(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public record CampusBulletin(long id, String title, String body, long postedAt, String authorName) {}

  public record RosterEntry(
      long participantId, String name, String email, String answer, long joinedAt, Long checkedAt,
      String teamName, List<String> teamMembers, String status, String reviewNote,
      String passCode, String answersJson, Long updatedAt,
      String awardLabel, String certificateCode) {}

  public record Signup(
      String slug, String event, String activity, long activityId, long startsAt, Long checkedAt,
      String status, String teamName, String passCode, String awardLabel, String certificateCode) {}

  public static String line(String value, String label, int max) {
    String clean = Rules.text(value, label, max);
    if (clean.chars().anyMatch(Character::isISOControl))
      throw new EventRuleException(label + " must fit on one line.");
    return clean;
  }

  public static String optionalLine(String value, String label, int max) {
    return value == null || value.isBlank() ? "" : line(value, label, max);
  }

  private static void validateTimes(long start, Long end) {
    if (end != null && end <= start)
      throw new EventRuleException("The end time must be after the start time.");
  }
}
