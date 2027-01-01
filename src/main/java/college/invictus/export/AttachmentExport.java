package college.invictus.export;

import college.invictus.data.Directory;
import college.invictus.data.FileStore.Scope;
import college.invictus.data.ProjectStore;
import college.invictus.data.StoredDataException;
import college.invictus.domain.Organiser;
import college.invictus.service.CampusEventService;
import college.invictus.service.FileService;
import college.invictus.service.FormService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read the roster and all its files from one snapshot. Hold at most one upload in memory. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AttachmentExport {
  private final FileService files;
  private final FormService forms;
  private final CampusEventService campus;
  private final Directory directory;
  private final ProjectStore projects;

  public AttachmentExport(FileService files, FormService forms, CampusEventService campus,
      Directory directory, ProjectStore projects) {
    this.files = files;
    this.forms = forms;
    this.campus = campus;
    this.directory = directory;
    this.projects = projects;
  }

  public void campus(ZipOutputStream zip, Organiser actor, String slug, long activity) throws IOException {
    var archive = new Archive(zip);
    for (var entry : campus.roster(actor, slug, activity).entries()) {
      String name = entry.teamName().isBlank() ? entry.name() : entry.teamName();
      var ref = new Destination(entry.participantId(), null, activity, name);
      archive.answers(Scope.CAMPUS_REGISTRATION, ref, entry.answersJson());
      if (entry.submittedAt() != null || entry.submissionToken() != null)
        archive.add(Scope.CAMPUS_SUBMISSION, ref, "submission", entry.submissionToken());
    }
    archive.finish();
  }

  public void hackathon(ZipOutputStream zip) throws IOException {
    var archive = new Archive(zip);
    for (var p : directory.allParticipantIntakes())
      archive.answers(Scope.HACKATHON_PARTICIPANT, new Destination(p.id(), null, null, p.name()), p.answersJson());
    for (var t : directory.allTeamIntakes())
      archive.answers(Scope.HACKATHON_TEAM, new Destination(0, t.id(), null, t.name()), t.answersJson());
    for (var p : projects.current()) {
      var ref = new Destination(0, p.teamId(), null, p.team());
      if (p.hasDeck()) archive.add(Scope.HACKATHON_SUBMISSION, ref, "deck", p.deckFileToken());
      archive.answers(Scope.HACKATHON_SUBMISSION, ref, p.answersJson());
    }
    archive.finish();
  }

  private record Destination(long participant, Long team, Long activity, String name) {}

  private final class Archive {
    private final ZipOutputStream zip;
    private final Set<String> paths = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final List<List<String>> manifest = new ArrayList<>();

    Archive(ZipOutputStream zip) {
      this.zip = zip;
    }

    void answers(Scope scope, Destination ref, String raw) throws IOException {
      for (var entry : forms.parseAnswers(raw).entrySet()) {
        if (entry.getValue().isFile()) add(scope, ref, entry.getKey(), entry.getValue().fileToken());
      }
    }

    void add(Scope scope, Destination ref, String field, String token) throws IOException {
      var file = files.verified(token);
      var meta = file.meta();
      if (!meta.belongsTo(scope, ref.participant(), ref.team(), ref.activity()))
        throw new StoredDataException("attachment destination");
      String group = switch (scope) {
        case HACKATHON_PARTICIPANT -> "participants";
        case HACKATHON_TEAM -> "teams";
        case HACKATHON_SUBMISSION, CAMPUS_SUBMISSION -> "submissions";
        case CAMPUS_REGISTRATION -> "registrations";
        case EVENT_MEDIA -> throw new StoredDataException("attachment scope");
      };
      String id = Long.toString(ref.team() == null ? ref.participant() : ref.team());
      String folder = group + "/" + id + "-" + ref.name().replaceAll("[^a-zA-Z0-9_-]+", "_") + "/";
      String base = field + "-" + FileService.sanitizeFilename(meta.originalName());
      String path = folder + base;
      for (int i = 2; !paths.add(path); i++) path = folder + i + "-" + base;
      zip.putNextEntry(new ZipEntry(path));
      zip.write(file.data());
      zip.closeEntry();
      manifest.add(List.of(path, scope.name(), Objects.toString(ref.activity(), ""), id, ref.name(),
          field, meta.originalName(), Long.toString(meta.sizeBytes()), meta.sha256()));
    }

    void finish() throws IOException {
      String csv = DynamicRosterCsv.export(List.of("Path", "Scope", "Activity ID", "Participant or team ID",
          "Name", "Field", "File", "Bytes", "SHA-256"), manifest);
      zip.putNextEntry(new ZipEntry("manifest.csv"));
      zip.write(csv.getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }
  }
}
