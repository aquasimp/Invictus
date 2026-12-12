package college.invictus.data;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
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
      long createdAt) {}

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

  public List<StoredFile> findByTokens(List<String> tokens) {
    if (tokens == null || tokens.isEmpty()) return List.of();
    String placeholders = String.join(",", java.util.Collections.nCopies(tokens.size(), "?"));
    return db.query("""
        select id, token, scope, owner_id, team_id, activity_id, original_name,
               content_type, ext, size_bytes, sha256, created_at, data
        from uploaded_file where token in (%s) order by created_at, id
        """.formatted(placeholders),
        (r, row) -> new StoredFile(mapMeta(r, row), r.getBytes("data")),
        tokens.toArray());
  }

  public void removeMedia(String token) {
    if (token != null && !token.isBlank())
      db.update("delete from uploaded_file where token=? and scope='EVENT_MEDIA'", token);
  }

  public void attachTeam(String token, long teamId) {
    db.update("update uploaded_file set team_id=? where token=?", teamId, token);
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
