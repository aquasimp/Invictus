package college.invictus.service;

import college.invictus.data.*;
import college.invictus.data.EventStore.DeckPolicy;
import college.invictus.data.EventStore.RubricCriterion;
import college.invictus.data.EventStore.ScreeningMode;
import college.invictus.data.FileStore.Scope;
import college.invictus.domain.*;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.Field;
import jakarta.servlet.http.HttpServletRequest;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class CompetitionService {
  public record ConfigUpdate(
      String title,
      String venue,
      String description,
      String tracksText,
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
      List<RubricCriterion> rubric) {}

  private final JdbcTemplate db;
  private final Directory people;
  private final ProjectStore projects;
  private final EventStore events;
  private final FormService forms;
  private final FileService files;
  private final Clock clock;
  private final EventGate gate;

  public CompetitionService(
      JdbcTemplate db,
      Directory people,
      ProjectStore projects,
      EventStore events,
      FormService forms,
      FileService files,
      Clock clock,
      EventGate gate) {
    this.db = db;
    this.people = people;
    this.projects = projects;
    this.events = events;
    this.forms = forms;
    this.files = files;
    this.clock = clock;
    this.gate = gate;
  }

  @Transactional
  public ProjectStore.Project submit(
      Participant actor, int expected, String title, String pitch, String link) {
    return submit(actor, expected, title, pitch, link, "", "", "", null, "", null);
  }

  @Transactional
  public ProjectStore.Project submit(
      Participant actor,
      int expected,
      String title,
      String pitch,
      String link,
      String repoLink,
      String videoLink,
      String techStack,
      MultipartFile deckFile,
      String keepDeckToken,
      HttpServletRequest request) {
    var received = gate.accepting();
    Long team = people.member(actor.id()).teamId();
    if (team == null) throw new EventRuleException("Join a team before submitting a project.");

    var config = events.config();
    forms.checkRequest(request, events.event().slug(), config, team);
    int size = people.team(team).members();
    if (size < config.minTeamSize() || size > config.maxTeamSize())
      throw new EventRuleException("Your team must have " + config.minTeamSize() + "–" + config.maxTeamSize() + " members.");
    if (config.requireWoman() && !Boolean.TRUE.equals(db.queryForObject(
        "select exists(select 1 from account where team_id=? and hackathon_member and female_member)", Boolean.class, team)))
      throw new EventRuleException("At least one female team member must confirm participation in My workspace.");
    var teamIntake = people.teamIntake(team)
        .orElseThrow(() -> new EventRuleException("This team no longer exists."));
    if (config.screeningEnabled() && "REJECTED".equals(teamIntake.status())) {
      throw new EventRuleException("This team was marked as not shortlisted for submission.");
    }

    title = Rules.text(title, "Project title", 100);
    pitch = Rules.text(pitch, "Pitch", 1000);
    link = Rules.projectLink(link);
    String cleanRepo = optionalUrl(repoLink, "Repository URL", config.requireRepoLink());
    String cleanVideo = optionalUrl(videoLink, "Demo video URL", config.requireVideoLink());
    String cleanTech = optionalLine(techStack, "Tech stack", 240);

    var history = projects.history(team);
    int current = history.isEmpty() ? 0 : history.getFirst().revision();
    var latest = history.isEmpty() ? null : history.getFirst();

    String deckToken = null;
    FileService.rejectEmptySelection(deckFile, "Pitch deck");
    if (config.deckPolicy() == DeckPolicy.DISABLED && deckFile != null && !deckFile.isEmpty())
      throw new EventRuleException("Deck uploads are disabled. Reload the submission form.");
    if (config.deckPolicy() != DeckPolicy.DISABLED) {
      if (deckFile != null && !deckFile.isEmpty()) {
        deckToken = files.saveUpload(
            deckFile, "Pitch deck", config.deckFileConfig(),
            Scope.HACKATHON_SUBMISSION, actor.id(), team, null, latest == null ? null : latest.deckFileToken()).fileToken();
      } else if (keepDeckToken != null && !keepDeckToken.isBlank()) {
        if (latest == null || !keepDeckToken.strip().equals(latest.deckFileToken()))
          throw new EventRuleException("The deck changed. Reload the submission form.");
        files.validateExisting(latest.deckFileToken(), "Pitch deck", config.deckFileConfig(),
            Scope.HACKATHON_SUBMISSION, actor.id(), team, null);
        deckToken = latest.deckFileToken();
      } else if (config.deckPolicy() == DeckPolicy.REQUIRED) {
        throw new EventRuleException(
            "Upload a presentation deck (" + config.deckFileConfig().summaryLabel() + ").");
      }
    }

    Map<String, Answer> existingAnswers = latest == null ? Map.of() : forms.parseAnswers(latest.answersJson());
    Map<String, Answer> customAnswers = forms.collectFromRequest(
        config.submissionForm(), request, existingAnswers,
        Scope.HACKATHON_SUBMISSION, actor.id(), team, null);
    String answersJson = forms.writeAnswers(customAnswers);

    if (current != expected) {
      if (current == expected + 1 && current > 0 && latest != null) {
        if (latest.title().equals(title)
            && latest.pitch().equals(pitch)
            && latest.link().equals(link)
            && Objects.equals(latest.deckFileToken(), deckToken)
            && latest.repoLink().equals(cleanRepo)
            && latest.videoLink().equals(cleanVideo)
            && latest.techStack().equals(cleanTech)
            && existingAnswers.equals(customAnswers)) {
          return latest;
        }
      }
      throw new EventRuleException(
          "A teammate submitted a new revision. Reopen your submission and review it first.");
    }

    db.update("""
        insert into project(
          team_id, revision, title, pitch, link, received_at, author_id,
          deck_file_token, repo_link, video_link, tech_stack, answers_json)
        values(?,?,?,?,?,?,?,?,?,?,?,?)
        """, team, current + 1, title, pitch, link, received.toEpochMilli(), actor.id(),
        deckToken, cleanRepo, cleanVideo, cleanTech, answersJson);
    return projects.history(team).getFirst();
  }

  private static String optionalUrl(String raw, String label, boolean required) {
    if (raw == null || raw.isBlank()) {
      if (required) throw new EventRuleException("Enter a full HTTPS " + label + ".");
      return "";
    }
    try {
      var uri = java.net.URI.create(Rules.text(raw, label, 600));
      if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) {
        String encoded = uri.toASCIIString();
        if (encoded.length() > 600) {
          throw new EventRuleException("The encoded " + label + " must fit within 600 characters.");
        }
        return encoded;
      }
    } catch (IllegalArgumentException ignored) {}
    throw new EventRuleException("Enter a full HTTPS " + label + ".");
  }

  private static String optionalLine(String raw, String label, int max) {
    if (raw == null || raw.isBlank()) return "";
    String clean = Rules.text(raw, label, max);
    if (clean.chars().anyMatch(Character::isISOControl)) {
      throw new EventRuleException(label + " must fit on one line.");
    }
    return clean;
  }

  @Transactional
  public void review(Judge actor, long receipt, Scorecard score) {
    review(actor, receipt, score, null);
  }

  @Transactional
  public void review(Judge actor, long receipt, Scorecard score, String version) {
    gate.mutable();
    if (!Boolean.TRUE.equals(db.queryForObject("select enabled from account where id=?",
        Boolean.class, actor.id()))) throw new EventRuleException("This judging account is disabled.");
    var project = projects.project(receipt);
    if (version != null) {
      var previous = projects.reviews(receipt).stream().filter(r -> r.judgeId() == actor.id())
          .map(ProjectStore.Review::score).findFirst().orElse(null);
      forms.checkVersion(version, receipt, events.config().rubric(), previous);
    }
    if (projects.history(project.teamId()).getFirst().id() != receipt)
      throw new EventRuleException(
          "This revision was superseded. Reopen the latest project from your queue.");
    db.update(
        "merge into review(project_id,judge_id,impact,execution,originality,feedback)"
            + " key(project_id,judge_id) values(?,?,?,?,?,?)",
        receipt,
        actor.id(),
        score.impact(),
        score.execution(),
        score.originality(),
        score.feedback());
  }

  @Transactional
  public void eventDetails(Organiser actor, String title, String venue) {
    gate.mutable();
    String name = Rules.text(title, "Event name", 100);
    String location = venue == null || venue.isBlank() ? "" : Rules.text(venue, "Venue", 120);
    db.update("update event_state set title=?, venue=? where id=1", name, location);
  }

  @Transactional
  public void updateHackathonConfig(Organiser actor, ConfigUpdate cmd) {
    updateHackathonConfig(actor, cmd, null);
  }

  @Transactional
  public void updateHackathonConfig(Organiser actor, ConfigUpdate cmd, String version) {
    var event = gate.mutable();
    forms.checkVersion(version, event, events.config());
    String name = Rules.text(cmd.title(), "Event name", 100);
    String location = cmd.venue() == null || cmd.venue().isBlank() ? "" : Rules.text(cmd.venue(), "Venue", 120);
    String desc = cmd.description() == null || cmd.description().isBlank()
        ? "" : Rules.text(cmd.description(), "Hackathon description", 2000);

    List<String> tracks = new ArrayList<>();
    if (cmd.tracksText() != null) {
      for (String line : cmd.tracksText().split("[,\\r\\n]+")) {
        String clean = line.strip();
        if (!clean.isEmpty()) {
          if (clean.length() > 60) throw new EventRuleException("Each track name must fit within 60 characters.");
          if (!tracks.contains(clean)) tracks.add(clean);
        }
      }
    }
    if (tracks.size() > 20) throw new EventRuleException("Define at most 20 hackathon tracks.");

    int minSize = cmd.minTeamSize();
    int maxSize = cmd.maxTeamSize();
    if (minSize < 1 || maxSize < 2 || minSize > maxSize || maxSize > 6)
      throw new EventRuleException("Choose a valid team size up to six members.");
    if (cmd.teamLimit() != null && (cmd.teamLimit() < 1 || cmd.teamLimit() < db.queryForObject(
        "select count(*) from team", Integer.class)))
      throw new EventRuleException("Team limit must cover all existing teams and be at least one.");
    if (Boolean.TRUE.equals(db.queryForObject("""
        select exists(select team_id from account where team_id is not null and hackathon_member
                      group by team_id having count(*)>?)
        """, Boolean.class, maxSize)))
      throw new EventRuleException("An existing team exceeds the selected maximum.");
    if (cmd.requireWoman() && !events.config().requireWoman() && Boolean.TRUE.equals(db.queryForObject("""
        select exists(select 1 from project p where not exists(
          select 1 from account a where a.team_id=p.team_id and a.hackathon_member and a.female_member))
        """, Boolean.class)))
      throw new EventRuleException("A submitted team has a locked roster without a female member declaration.");
    if (Boolean.TRUE.equals(db.queryForObject("""
        select exists(select 1 from project p where
          (select count(*) from account a where a.team_id=p.team_id and a.hackathon_member)<?)
        """, Boolean.class, minSize)))
      throw new EventRuleException("An existing submission has fewer members than this minimum.");
    db.update("update team set capacity=? where capacity>?", maxSize, maxSize);
    db.update("update team set capacity=? where capacity<?", minSize, minSize);

    var fileConfig = new FormSchema.FileConfig(cmd.allowedDeckTypes(), cmd.maxDeckMb());
    String allowedTypes = String.join(",", fileConfig.allowedExtensions());

    List<RubricCriterion> rubric = cmd.rubric();
    if (rubric == null) {
      rubric = EventStore.defaultRubric();
    } else if (!EventStore.validRubric(rubric)) {
      throw new EventRuleException("Use all three judging criteria with weights that total 100%.");
    }

    db.update("""
        update event_state
        set title=?, venue=?, description=?, tracks_json=?, allow_custom_track=?,
            min_team_size=?, max_team_size=?, team_limit=?, require_woman=?, screening_mode=?, deck_policy=?,
            allowed_deck_types=?, max_deck_mb=?, require_repo_link=?,
            require_video_link=?, public_project_decks=?, allow_response_edits=?, rubric_json=?
        where id=1
        """,
        name, location, desc, forms.writeJson(tracks), cmd.allowCustomTrack(),
        minSize, maxSize, cmd.teamLimit(), cmd.requireWoman(), cmd.screeningMode().name(), cmd.deckPolicy().name(),
        allowedTypes, fileConfig.maxSizeMb(), cmd.requireRepoLink(),
        cmd.requireVideoLink(), cmd.publicProjectDecks(), cmd.allowResponseEdits(),
        forms.writeJson(rubric));
  }

  @Transactional
  public void updateHackathonForm(Organiser actor, String target, String schemaJson) {
    updateHackathonForm(actor, target, schemaJson, null);
  }

  @Transactional
  public void updateHackathonForm(Organiser actor, String target, String schemaJson, String version) {
    var event = gate.mutable();
    List<Field> parsed = forms.parseSchema(schemaJson);
    String serialized = forms.writeSchema(parsed);
    var config = events.config();
    record Stage(String column, List<Field> current, String responses) {}
    var stage = switch (target == null ? "" : target.strip().toLowerCase(Locale.ROOT)) {
      case "registration" -> new Stage("registration_form_json", config.registrationForm(),
          "select hackathon_answers_json from account where hackathon_member");
      case "team" -> new Stage("team_form_json", config.teamForm(), "select intake_answers_json from team");
      case "submission" -> new Stage("submission_form_json", config.submissionForm(), "select answers_json from project");
      default -> throw new EventRuleException("Choose a valid hackathon form target.");
    };
    forms.checkVersion(version, event.slug(), stage.column(), stage.current());
    forms.protectAnswers(stage.current(), parsed, db.queryForList(stage.responses(), String.class));
    db.update("update event_state set " + stage.column() + "=? where id=1", serialized);
  }

  @Transactional
  public void announce(Organiser actor, String title, String body) {
    gate.mutable();
    post(Rules.text(title, "Title", 100), Rules.text(body, "Announcement", 600), "Update");
  }

  @Transactional
  public void addScheduleItem(
      Organiser actor, Instant startsAt, Instant endsAt, String title, String kind, String location, String description) {
    gate.mutable();
    if (startsAt == null) throw new EventRuleException("Enter a start time for the session.");
    if (endsAt != null && !endsAt.isAfter(startsAt)) {
      throw new EventRuleException("Session end time must be after start time.");
    }
    String cleanTitle = optionalLine(title, "Session title", 120);
    if (cleanTitle.isEmpty()) throw new EventRuleException("Enter a session title.");
    String cleanKind = optionalLine(kind, "Session type", 40);
    if (cleanKind.isEmpty()) cleanKind = "Session";
    String cleanLocation = optionalLine(location, "Location / room", 120);
    String cleanDesc = description == null || description.isBlank()
        ? "" : Rules.text(description, "Session description", 400);
    db.update("""
        insert into hackathon_schedule(starts_at, ends_at, title, kind, location, description)
        values(?,?,?,?,?,?)
        """, startsAt.toEpochMilli(), endsAt == null ? null : endsAt.toEpochMilli(),
        cleanTitle, cleanKind, cleanLocation, cleanDesc);
  }

  @Transactional
  public void deleteScheduleItem(Organiser actor, long id) {
    gate.mutable();
    db.update("delete from hackathon_schedule where id=?", id);
  }

  @Transactional
  public void seedStarterSchedule(Organiser actor) {
    var event = gate.mutable();
    if (!events.schedule().isEmpty()) return;
    Instant start = event.opens();
    Instant end = event.deadline();
    long span = Math.max(Duration.ofHours(4).toMillis(), end.toEpochMilli() - start.toEpochMilli());
    addScheduleItem(actor, start, start.plus(Duration.ofMinutes(45)),
        "Opening Ceremony & Track Briefing", "Ceremony", event.venue().isBlank() ? "Main Auditorium" : event.venue(),
        "Check-in opens, tracks and judging criteria announced.");
    addScheduleItem(actor, start.plusMillis(span / 4), start.plusMillis(span / 4).plus(Duration.ofHours(1)),
        "Mentor Office Hours & Idea Review", "Mentoring", "Mentoring Lounge",
        "Get architecture feedback and refine your Round 1 pitch deck.");
    addScheduleItem(actor, start.plusMillis(span / 2), start.plusMillis(span / 2).plus(Duration.ofHours(1)),
        "Mid-Sprint Check-In & Workshop", "Workshop", "Lab Hall",
        "Prototype debugging, API integration clinic, and snacks.");
    addScheduleItem(actor, end.minus(Duration.ofHours(1)), end,
        "Final Submission Freeze & Deck Upload", "Submission", "Invictus Portal",
        "Lock your repository link, demo video, and PPT/PDF presentation before the cutoff.");
    addScheduleItem(actor, end.plus(Duration.ofMinutes(30)), end.plus(Duration.ofHours(2)),
        "Live Jury Demos & Awards", "Judging", event.venue().isBlank() ? "Main Auditorium" : event.venue(),
        "Team pitches in assigned demo slots followed by results & certificate distribution.");
  }

  @Transactional
  public void deadline(Organiser actor, long expected, Instant newTime, String reason) {
    var event = gate.mutable();
    if (!newTime.isAfter(clock.instant()))
      throw new EventRuleException("Choose a future cutoff, or use Close submissions now.");
    changeDeadline(actor, event, expected, newTime, reason);
  }

  @Transactional
  public void closeSubmissions(Organiser actor, long expected, String reason) {
    var event = gate.mutable();
    if (!clock.instant().isBefore(event.deadline()))
      throw new EventRuleException("Submissions are already closed.");
    changeDeadline(actor, event, expected, clock.instant(), reason);
  }

  private void changeDeadline(
      Organiser actor, EventStore.Event event, long expected, Instant newTime, String reason) {
    if (event.deadline().toEpochMilli() != expected)
      throw new EventRuleException(
          "The deadline has changed. Review the current time and try again.");
    reason = Rules.text(reason, "Reason", 280);
    db.update("update event_state set deadline=? where id=1", newTime.toEpochMilli());
    var format =
        java.time.format.DateTimeFormatter.ofPattern(
                "dd MMM yyyy, HH:mm:ss 'IST'", java.util.Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"));
    post(
        "Submission deadline changed",
        "Previous: "
            + format.format(event.deadline())
            + ". New: "
            + format.format(newTime)
            + ". "
            + reason
            + " — "
            + actor.name(),
        "Deadline");
  }

  private void post(String title, String body, String category) {
    db.update(
        "insert into bulletin(title,body,posted_at,category) values(?,?,?,?)",
        title,
        body,
        clock.millis(),
        category);
  }
}
