package college.invictus.web;

import college.invictus.data.CampusEventStore;
import college.invictus.data.Directory;
import college.invictus.data.EventStore;
import college.invictus.data.FileStore.FileMeta;
import college.invictus.data.FileStore.Scope;
import college.invictus.data.ProjectStore;
import college.invictus.domain.Account;
import college.invictus.domain.Admin;
import college.invictus.domain.Judge;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.service.FileService;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class FileController {
  private static final Set<String> INLINE_SAFE = Set.of("pdf", "png", "jpg", "jpeg", "webp");

  private final Workspace ws;
  private final FileService files;
  private final Directory directory;
  private final EventStore events;
  private final ProjectStore projects;
  private final CampusEventStore campusEvents;

  public FileController(
      Workspace ws,
      FileService files,
      Directory directory,
      EventStore events,
      ProjectStore projects,
      CampusEventStore campusEvents) {
    this.ws = ws;
    this.files = files;
    this.directory = directory;
    this.events = events;
    this.projects = projects;
    this.campusEvents = campusEvents;
  }

  @GetMapping("/files/{token}")
  public ResponseEntity<byte[]> download(
      @PathVariable String token,
      @RequestParam(defaultValue = "0") String inline) {
    var stored = files.load(token)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found."));
    FileMeta meta = stored.meta();
    Account viewer = ws.viewer();
    if (!canAccess(viewer, meta)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have access to this file.");
    }

    boolean wantInline = "1".equals(inline) && INLINE_SAFE.contains(meta.ext());
    String disposition = wantInline ? "inline" : "attachment";
    String safeName = meta.originalName().replace("\"", "");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(meta.contentType()))
        .header(HttpHeaders.CONTENT_DISPOSITION, disposition + "; filename=\"" + safeName + "\"")
        .header("X-Content-Type-Options", "nosniff")
        .body(stored.data());
  }

  private boolean canAccess(Account viewer, FileMeta meta) {
    if (meta.scope() == Scope.HACKATHON_SUBMISSION && events.config().publicProjectDecks()) {
      boolean attachedToCurrent = projects.current().stream()
          .anyMatch(p -> meta.token().equals(p.deckFileToken())
              || p.answersJson().contains(meta.token()));
      if (attachedToCurrent) return true;
    }

    if (meta.scope() == Scope.EVENT_MEDIA)
      return viewer instanceof Admin || campusEvents.publicMedia(meta.token());

    if (viewer == null) return false;
    if (viewer instanceof Admin) return true;

    if (meta.scope() == Scope.CAMPUS_REGISTRATION || meta.scope() == Scope.CAMPUS_SUBMISSION) {
      if (viewer.id() == meta.ownerId()) return true;
      if (viewer instanceof Organiser org && meta.activityId() != null) {
        return campusEvents.isActivityOwnedBy(meta.activityId(), org.id());
      }
      return false;
    }

    if (viewer instanceof Organiser) return true;
    if (viewer instanceof Judge) {
      return meta.scope() == Scope.HACKATHON_TEAM || meta.scope() == Scope.HACKATHON_SUBMISSION;
    }
    if (viewer instanceof Participant participant) {
      if (participant.id() == meta.ownerId()) return true;
      if (meta.teamId() != null
          && (meta.scope() == Scope.HACKATHON_TEAM || meta.scope() == Scope.HACKATHON_SUBMISSION)) {
        var member = directory.member(participant.id());
        return member.teamId() != null && member.teamId().equals(meta.teamId());
      }
    }
    return false;
  }
}
