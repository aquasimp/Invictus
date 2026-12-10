package college.invictus.service;

import college.invictus.data.*;
import college.invictus.domain.*;
import java.time.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CompetitionService {
  private final JdbcTemplate db;
  private final Directory people;
  private final ProjectStore projects;
  private final Clock clock;
  private final EventGate gate;

  public CompetitionService(
      JdbcTemplate db, Directory people, ProjectStore projects, Clock clock, EventGate gate) {
    this.db = db;
    this.people = people;
    this.projects = projects;
    this.clock = clock;
    this.gate = gate;
  }

  @Transactional
  public ProjectStore.Project submit(
      Participant actor, int expected, String title, String pitch, String link) {
    var received = gate.accepting();
    Long team = people.member(actor.id()).teamId();
    if (team == null) throw new EventRuleException("Join a team before submitting a project.");
    title = Rules.text(title, "Project title", 100);
    pitch = Rules.text(pitch, "Pitch", 1000);
    link = Rules.projectLink(link);
    var history = projects.history(team);
    int current = history.isEmpty() ? 0 : history.getFirst().revision();
    if (current != expected) {
      if (current == expected + 1 && current > 0) {
        var last = history.getFirst();
        if (last.title().equals(title) && last.pitch().equals(pitch) && last.link().equals(link))
          return last;
      }
      throw new EventRuleException(
          "A teammate submitted a new revision. Reopen your submission and review it first.");
    }
    db.update(
        "insert into project(team_id,revision,title,pitch,link,received_at,author_id)"
            + " values(?,?,?,?,?,?,?)",
        team,
        current + 1,
        title,
        pitch,
        link,
        received.toEpochMilli(),
        actor.id());
    return projects.history(team).getFirst();
  }

  @Transactional
  public void review(Judge actor, long receipt, Scorecard score) {
    gate.mutable();
    if (!Boolean.TRUE.equals(db.queryForObject("select enabled from account where id=?",
        Boolean.class, actor.id()))) throw new EventRuleException("This judging account is disabled.");
    var project = projects.project(receipt);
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
    String location = venue.isBlank() ? "" : Rules.text(venue, "Venue", 120);
    db.update("update event_state set title=?, venue=? where id=1", name, location);
  }

  @Transactional
  public void announce(Organiser actor, String title, String body) {
    gate.mutable();
    post(Rules.text(title, "Title", 100), Rules.text(body, "Announcement", 600), "Update");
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
