package college.invictus.data;

import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.Field;
import college.invictus.domain.FormSchema.FileConfig;
import college.invictus.domain.Rules;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class EventStore {
  public enum ScreeningMode {
    AUTO_ACCEPT("Instant confirmation"),
    ORGANISER_REVIEW("Organiser screening & shortlisting");

    private final String label;

    ScreeningMode(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public enum DeckPolicy {
    OPTIONAL("Optional (PPT / PDF)"),
    REQUIRED("Required (PPT / PDF)"),
    DISABLED("Hidden (links & text only)");

    private final String label;

    DeckPolicy(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public record RubricCriterion(String key, String label, int weight, String guidance) {
    public RubricCriterion {
      key = key == null ? "" : key.strip();
      label = Rules.text(label, "Criterion name", 40);
      if (weight < 0 || weight > 100) {
        throw new EventRuleException("Criterion weight must be between 0 and 100.");
      }
      guidance = guidance == null ? "" : guidance.strip();
      if (guidance.length() > 200) guidance = guidance.substring(0, 200);
    }
  }

  public record Event(Instant opens, Instant deadline, Instant published, String title, String venue, String slug,
                      String banner, String brochure) {
    public boolean active() { return slug != null; }

    public boolean acceptingAt(Instant instant) {
      return active() && published == null && instant.isBefore(deadline);
    }
  }

  public record HackathonConfig(
      String description,
      List<String> tracks,
      boolean allowCustomTrack,
      int minTeamSize,
      int maxTeamSize,
      Integer teamLimit,
      boolean requireWoman,
      ScreeningMode screeningMode,
      DeckPolicy deckPolicy,
      List<String> allowedDeckTypes,
      int maxDeckMb,
      boolean requireRepoLink,
      boolean requireVideoLink,
      boolean publicProjectDecks,
      boolean allowResponseEdits,
      List<Field> registrationForm,
      List<Field> teamForm,
      List<Field> submissionForm,
      List<RubricCriterion> rubric) {

    public FileConfig deckFileConfig() {
      return new FileConfig(allowedDeckTypes, maxDeckMb);
    }

    public boolean screeningEnabled() {
      return screeningMode == ScreeningMode.ORGANISER_REVIEW;
    }

    public int minimumPlaces(int members) {
      return Math.max(2, Math.max(members, minTeamSize));
    }

    public int minTeammates() {
      return Math.max(0, minTeamSize - 1);
    }

    public int maxTeammates() {
      return Math.max(1, maxTeamSize - 1);
    }

    public RubricCriterion criterion(String key) {
      return rubric.stream()
          .filter(c -> c.key().equals(key))
          .findFirst()
          .orElseGet(() -> defaultRubric().stream()
              .filter(c -> c.key().equals(key))
              .findFirst()
              .orElseThrow());
    }
  }

  public record Bulletin(String title, String body, Instant posted, String category) {}

  public record ScheduleItem(
      long id,
      Instant startsAt,
      Instant endsAt,
      String title,
      String kind,
      String location,
      String description) {}

  public record Counts(int participants, int teams, int checked, int projects) {}

  private static final TypeReference<List<Field>> FIELD_LIST = new TypeReference<>() {};
  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
  private static final TypeReference<List<RubricCriterion>> RUBRIC_LIST = new TypeReference<>() {};

  private final JdbcTemplate db;
  private final JsonMapper json;

  public EventStore(JdbcTemplate db, JsonMapper json) {
    this.db = db;
    this.json = json;
  }

  public static List<RubricCriterion> defaultRubric() {
    return List.of(
        new RubricCriterion("impact", "Impact", 40, "Value and clarity of benefit to the intended users."),
        new RubricCriterion("execution", "Execution", 40, "Technical quality and how reliably the prototype works."),
        new RubricCriterion("originality", "Originality", 20, "Distinctiveness and creativity of the approach.")
    );
  }

  public Event event() {
    return db.queryForObject(
        "select * from event_state where id=1",
        (rs, n) ->
            new Event(
                Instant.ofEpochMilli(rs.getLong("opens_at")),
                Instant.ofEpochMilli(rs.getLong("deadline")),
                rs.getObject("published_at") == null
                    ? null
                    : Instant.ofEpochMilli(rs.getLong("published_at")),
                rs.getString("title"), rs.getString("venue"), rs.getString("judged_slug"),
                rs.getString("banner_token"), rs.getString("brochure_token")));
  }

  public HackathonConfig config() {
    return db.queryForObject("select * from event_state where id=1", this::mapConfig);
  }

  private HackathonConfig mapConfig(ResultSet rs, int row) throws SQLException {
    List<String> tracks = parseList(rs.getString("tracks_json"), STRING_LIST, List.of());
    List<Field> regForm = parseList(rs.getString("registration_form_json"), FIELD_LIST, List.of());
    List<Field> teamForm = parseList(rs.getString("team_form_json"), FIELD_LIST, List.of());
    List<Field> subForm = parseList(rs.getString("submission_form_json"), FIELD_LIST, List.of());
    List<RubricCriterion> rubric = parseList(rs.getString("rubric_json"), RUBRIC_LIST, defaultRubric());
    if (rubric.size() != 3) rubric = defaultRubric();

    String rawTypes = rs.getString("allowed_deck_types");
    List<String> deckTypes = rawTypes == null || rawTypes.isBlank()
        ? List.of("pdf", "ppt", "pptx")
        : Arrays.stream(rawTypes.split(","))
            .map(String::strip)
            .filter(s -> !s.isEmpty())
            .toList();

    return new HackathonConfig(
        rs.getString("description"),
        tracks,
        rs.getBoolean("allow_custom_track"),
        Math.clamp(rs.getInt("min_team_size"), 1, 6),
        Math.clamp(rs.getInt("max_team_size"), 2, 6),
        rs.getObject("team_limit", Integer.class), rs.getBoolean("require_woman"),
        parseScreening(rs.getString("screening_mode")),
        parseDeckPolicy(rs.getString("deck_policy")),
        deckTypes,
        Math.max(1, Math.min(25, rs.getInt("max_deck_mb"))),
        rs.getBoolean("require_repo_link"),
        rs.getBoolean("require_video_link"),
        rs.getBoolean("public_project_decks"),
        rs.getBoolean("allow_response_edits"),
        regForm,
        teamForm,
        subForm,
        rubric);
  }

  private static ScreeningMode parseScreening(String raw) {
    try {
      return raw == null ? ScreeningMode.AUTO_ACCEPT : ScreeningMode.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      return ScreeningMode.AUTO_ACCEPT;
    }
  }

  private static DeckPolicy parseDeckPolicy(String raw) {
    try {
      return raw == null ? DeckPolicy.OPTIONAL : DeckPolicy.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      return DeckPolicy.OPTIONAL;
    }
  }

  private <T> List<T> parseList(String raw, TypeReference<List<T>> type, List<T> fallback) {
    if (raw == null || raw.isBlank()) return fallback;
    try {
      List<T> value = json.readValue(raw, type);
      return value == null ? fallback : List.copyOf(value);
    } catch (JacksonException ex) {
      return fallback;
    }
  }

  public List<Bulletin> bulletins() {
    return db.query(
        "select * from bulletin order by posted_at desc, id desc",
        (rs, n) ->
            new Bulletin(
                rs.getString("title"),
                rs.getString("body"),
                Instant.ofEpochMilli(rs.getLong("posted_at")),
                rs.getString("category")));
  }

  public List<ScheduleItem> schedule() {
    return db.query(
        "select * from hackathon_schedule order by starts_at, id",
        (rs, n) ->
            new ScheduleItem(
                rs.getLong("id"),
                Instant.ofEpochMilli(rs.getLong("starts_at")),
                rs.getObject("ends_at", Long.class) == null
                    ? null
                    : Instant.ofEpochMilli(rs.getLong("ends_at")),
                rs.getString("title"),
                rs.getString("kind"),
                rs.getString("location"),
                rs.getString("description")));
  }

  public Counts counts() {
    return new Counts(
        count("select count(*) from account where role='PARTICIPANT' and hackathon_member"),
        count("select count(*) from team"),
        count("select count(*) from account where checked_at is not null"),
        count("select count(distinct team_id) from project"));
  }

  private int count(String sql) {
    return db.queryForObject(sql, Integer.class);
  }
}
