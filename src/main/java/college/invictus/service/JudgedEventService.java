package college.invictus.service;

import college.invictus.data.CampusEventStore;
import college.invictus.domain.Admin;
import college.invictus.domain.CampusEvent;
import college.invictus.domain.EventRuleException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;

/** Lifecycle of the single competition that uses the judge panel and project history. */
@Service
public class JudgedEventService {
  private final JdbcTemplate db;
  private final EventGate gate;
  private final CampusEventStore campus;
  private final Clock clock;
  private final FileService files;

  public JudgedEventService(JdbcTemplate db, EventGate gate, CampusEventStore campus, Clock clock, FileService files) {
    this.files = files;
    this.db = db;
    this.gate = gate;
    this.campus = campus;
    this.clock = clock;
  }

  @Transactional
  public void media(Admin admin, String slug, MultipartFile banner, MultipartFile brochure,
                    boolean removeBanner, boolean removeBrochure) {
    var event = gate.locked();
    if (!slug.equals(event.slug())) throw new EventRuleException("Check the current hackathon.");
    var media = files.updateMedia(admin, banner, brochure, event.banner(), event.brochure(), removeBanner, removeBrochure);
    db.update("update event_state set banner_token=?, brochure_token=? where id=1", media.banner(), media.brochure());
  }

  @Transactional
  public void create(Admin actor, String title, Instant deadline) {
    if (gate.locked().active()) throw new EventRuleException("A judged hackathon already exists.");
    title = CampusEvent.line(title, "Hackathon name", 100);
    if (!deadline.isAfter(clock.instant())) throw new EventRuleException("Choose a future submission deadline.");
    db.update("""
        update event_state set judged_slug=?, title=?, opens_at=?, deadline=?, max_team_size=6 where id=1
        """, campus.availableSlug(title), title, clock.millis(), deadline.toEpochMilli());
    db.update("update account set on_jury=enabled where role='JUDGE'");
  }

  @Transactional
  public void delete(Admin actor, String slug, String confirmation) {
    var event = gate.locked();
    if (!event.active() || !event.slug().equals(slug) || !event.title().equals(confirmation))
      throw new EventRuleException("Check the current hackathon and type its exact name.");
    db.update("insert into retired_event_link(slug) values(?)", slug);
    campus.removeFile(event.banner());
    campus.removeFile(event.brochure());
    db.update("delete from review");
    db.update("delete from certificate");
    db.update("delete from project");
    db.update("delete from hackathon_schedule");
    db.update("delete from bulletin");
    db.update("delete from uploaded_file where scope in ('HACKATHON_PARTICIPANT','HACKATHON_TEAM','HACKATHON_SUBMISSION')");
    db.update("""
        update account set team_id=null, checked_at=null, hackathon_member=false,
          hackathon_answers_json=default, hackathon_status=default, hackathon_note=default,
          hackathon_registered_at=null, female_member=false,
          pass_code=upper(substring(replace(cast(random_uuid() as varchar), '-', ''), 1, 20))
        where role='PARTICIPANT' and hackathon_member
        """);
    db.update("delete from team");
    // Keep the row that serialises event operations and holds independent homepage settings.
    db.update("""
        update event_state set judged_slug=null, title=default, venue=default, description=default,
          banner_token='', brochure_token='', home_banner=case when home_banner='JUDGED' then 'OFF' else home_banner end,
          opens_at=0, deadline=0, published_at=null, tracks_json=default, allow_custom_track=default,
          min_team_size=default, max_team_size=6, screening_mode=default, deck_policy=default,
          allowed_deck_types=default, max_deck_mb=default, require_repo_link=default, require_video_link=default,
          public_project_decks=default, allow_response_edits=default, registration_form_json=default,
          team_form_json=default, submission_form_json=default, rubric_json=default, team_limit=null,
          require_woman=false where id=1
        """);
  }
}
