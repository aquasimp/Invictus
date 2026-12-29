package college.invictus.data;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FileStore {
  public enum Scope {
    HACKATHON_PARTICIPANT,
    HACKATHON_TEAM,
    HACKATHON_SUBMISSION,
    EVENT_MEDIA,
    CAMPUS_SUBMISSION,
    CAMPUS_REGISTRATION
  }

  public record FileMeta(
      long id,
      String token,
      Scope scope,
      long ownerId,
      Long teamId,
      Long activityId,
      String originalName,
      String contentType,
      String ext,
      long sizeBytes,
      String sha256,
      long createdAt) {
    /** Team attachments belong to the folder. Personal attachments follow the account. */
    public boolean belongsTo(Scope expected, long owner, Long team, Long activity) {
      return scope == expected && Objects.equals(activityId, activity) && switch (scope) {
        case HACKATHON_TEAM, HACKATHON_SUBMISSION -> team != null && team.equals(teamId);
        case HACKATHON_PARTICIPANT -> ownerId == owner;
        default -> ownerId == owner && teamId == null;
      };
    }
  }

  public record StoredFile(FileMeta meta, byte[] data) {}

  private final JdbcTemplate db;

  public FileStore(JdbcTemplate db) {
    this.db = db;
  }

  public void insert(
      String token,
      Scope scope,
      long ownerId,
      Long teamId,
      Long activityId,
      String originalName,
      String contentType,
      String ext,
      long sizeBytes,
      String sha256,
      long createdAt,
      byte[] data) {
    db.update("""
        insert into uploaded_file(
          token, scope, owner_id, team_id, activity_id, original_name,
          content_type, ext, size_bytes, sha256, created_at, data)
        values(?,?,?,?,?,?,?,?,?,?,?,?)
        """, token, scope.name(), ownerId, teamId, activityId, originalName,
        contentType, ext, sizeBytes, sha256, createdAt, data);
  }

  public Optional<FileMeta> findMeta(String token) {
    if (token == null || token.isBlank()) return Optional.empty();
    return db.query("""
        select id, token, scope, owner_id, team_id, activity_id, original_name,
               content_type, ext, size_bytes, sha256, created_at
        from uploaded_file where token=?
        """, this::mapMeta, token.strip()).stream().findFirst();
  }

  public Optional<StoredFile> findFile(String token) {
    if (token == null || token.isBlank()) return Optional.empty();
    return db.query("""
        select id, token, scope, owner_id, team_id, activity_id, original_name,
               content_type, ext, size_bytes, sha256, created_at, data
        from uploaded_file where token=?
        """, (r, row) -> new StoredFile(mapMeta(r, row), r.getBytes("data")),
        token.strip()).stream().findFirst();
  }

  public void removeMedia(String token) {
    if (token != null && !token.isBlank())
      db.update("delete from uploaded_file where token=? and scope='EVENT_MEDIA'", token);
  }

  public void attachTeam(String token, long teamId) {
    if (db.update("update uploaded_file set team_id=? where token=? and scope='HACKATHON_TEAM' and team_id is null",
        teamId, token) != 1) throw new StoredDataException("team upload");
  }

  public void removeAnswer(FileMeta meta) {
    if (db.update("""
        delete from uploaded_file where id=? and token=?
        and scope in ('HACKATHON_TEAM','HACKATHON_PARTICIPANT','CAMPUS_REGISTRATION')
        """, meta.id(), meta.token()) != 1) throw new StoredDataException("form attachment");
  }

  private FileMeta mapMeta(ResultSet r, int row) throws SQLException {
    return new FileMeta(
        r.getLong("id"),
        r.getString("token"),
        Scope.valueOf(r.getString("scope")),
        r.getLong("owner_id"),
        r.getObject("team_id", Long.class),
        r.getObject("activity_id", Long.class),
        r.getString("original_name"),
        r.getString("content_type"),
        r.getString("ext"),
        r.getLong("size_bytes"),
        r.getString("sha256"),
        r.getLong("created_at"));
  }
}
