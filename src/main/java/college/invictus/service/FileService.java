package college.invictus.service;

import college.invictus.data.FileStore;
import college.invictus.data.FileStore.FileMeta;
import college.invictus.data.FileStore.Scope;
import college.invictus.data.FileStore.StoredFile;
import college.invictus.data.StoredDataException;
import college.invictus.domain.Admin;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.FileConfig;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileService {
  private static final Map<String, String> MIME_TYPES = Map.ofEntries(
      Map.entry("pdf", "application/pdf"),
      Map.entry("ppt", "application/vnd.ms-powerpoint"),
      Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
      Map.entry("doc", "application/msword"),
      Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
      Map.entry("png", "image/png"),
      Map.entry("jpg", "image/jpeg"),
      Map.entry("jpeg", "image/jpeg"),
      Map.entry("webp", "image/webp"),
      Map.entry("zip", "application/zip"),
      Map.entry("mp3", "audio/mpeg"),
      Map.entry("wav", "audio/wav"),
      Map.entry("mp4", "video/mp4"),
      Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
      Map.entry("csv", "text/csv; charset=UTF-8"),
      Map.entry("txt", "text/plain; charset=UTF-8")
  );

  private final FileStore store;
  private final Clock clock;

  public FileService(FileStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  public record Media(String banner, String brochure) {}

  public Media updateMedia(Admin admin, MultipartFile banner, MultipartFile brochure, String oldBanner,
                           String oldBrochure, boolean removeBanner, boolean removeBrochure) {
    return new Media(asset(admin, banner, oldBanner, removeBanner, "Banner",
        new FileConfig(List.of("jpg", "jpeg", "png", "webp"), 5)),
        asset(admin, brochure, oldBrochure, removeBrochure, "Brochure", new FileConfig(List.of("pdf"), 15)));
  }

  private String asset(Admin admin, MultipartFile file, String old, boolean remove, String label, FileConfig config) {
    rejectEmptySelection(file, label);
    if (file == null || file.isEmpty()) {
      if (!remove) return old;
      store.removeMedia(old);
      return "";
    }
    String token = saveUpload(file, label, config, Scope.EVENT_MEDIA, admin.id(), null, null).fileToken();
    store.removeMedia(old);
    return token;
  }

  public Answer saveUpload(
      MultipartFile upload,
      String label,
      FileConfig config,
      Scope scope,
      long ownerId,
      Long teamId,
      Long activityId) {
    return saveUpload(upload, label, config, scope, ownerId, teamId, activityId, null);
  }

  public static void rejectEmptySelection(MultipartFile file, String label) {
    if (file != null && file.isEmpty() && file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank())
      throw new EventRuleException("The file for '" + label + "' is empty.");
  }

  public Answer saveUpload(MultipartFile upload, String label, FileConfig config, Scope scope,
      long ownerId, Long teamId, Long activityId, String previousToken) {
    if (upload == null || upload.isEmpty()) {
      throw new EventRuleException(label + " cannot be an empty file.");
    }
    long maxBytes = config.maxSizeMb() * 1024L * 1024L;
    if (upload.getSize() > maxBytes) {
      throw new EventRuleException(label + " must be at most " + config.maxSizeMb() + " MB.");
    }

    String cleanName = sanitizeFilename(upload.getOriginalFilename());
    String ext = extensionOf(cleanName);
    if (ext.isEmpty() || !config.allowedExtensions().contains(ext)) {
      throw new EventRuleException(label + " accepts only: "
          + String.join(", ", config.allowedExtensions()).toUpperCase(Locale.ROOT) + ".");
    }

    byte[] bytes;
    try {
      bytes = upload.getBytes();
    } catch (IOException ex) {
      throw new EventRuleException("Could not read uploaded file for " + label + ".");
    }
    if (bytes.length == 0) {
      throw new EventRuleException(label + " cannot be an empty file.");
    }
    if (bytes.length != upload.getSize())
      throw new EventRuleException(label + " was not fully received. Select the file and try again.");
    if (bytes.length > maxBytes) {
      throw new EventRuleException(label + " must be at most " + config.maxSizeMb() + " MB.");
    }
    if (!matchesSignature(ext, bytes)) {
      throw new EventRuleException(label + " contents do not match a valid ." + ext + " file.");
    }

    String token = UUID.randomUUID().toString().replace("-", "");
    String contentType = MIME_TYPES.getOrDefault(ext, "application/octet-stream");
    String sha256 = sha256Hex(bytes);
    // A retransmitted attachment has no keep token. Compare within the same answer, never globally.
    if (previousToken != null) {
      var previous = requireMeta(previousToken, scope, ownerId, teamId, activityId);
      if (previous.ownerId() == ownerId && previous.originalName().equals(cleanName)
          && previous.sizeBytes() == bytes.length && previous.sha256().equals(sha256)) {
        verified(previousToken);
        return Answer.file(previousToken, cleanName, bytes.length, ext);
      }
    }
    store.insert(token, scope, ownerId, teamId, activityId, cleanName, contentType,
        ext, bytes.length, sha256, clock.millis(), bytes);
    return Answer.file(token, cleanName, bytes.length, ext);
  }

  public FileMeta requireMeta(String token, Scope scope, long ownerId, Long teamId, Long activityId) {
    return meta(token).filter(f -> f.belongsTo(scope, ownerId, teamId, activityId))
        .orElseThrow(() -> new StoredDataException("attachment reference"));
  }

  public void validateExisting(String token, String label, FileConfig config, Scope scope,
      long ownerId, Long teamId, Long activityId) {
    var file = requireMeta(token, scope, ownerId, teamId, activityId);
    if (!config.allowedExtensions().contains(file.ext()) || file.sizeBytes() > config.maxSizeMb() * 1024L * 1024L)
      throw new EventRuleException("Replace " + label + " to meet the current rules (" + config.summaryLabel() + ").");
    verified(token);
  }

  public void removeReplaced(Map<String, Answer> before, Map<String, Answer> after,
      Scope scope, long ownerId, Long teamId, Long activityId) {
    // Only mutable responses. Project revisions retain their original evidence.
    var retained = new HashSet<>(FormService.collectFileTokens(List.of(after)));
    for (String token : FormService.collectFileTokens(List.of(before))) {
      if (!retained.contains(token)) store.removeAnswer(requireMeta(token, scope, ownerId, teamId, activityId));
    }
  }

  public StoredFile verified(String token) {
    return load(token).orElseThrow(() -> new StoredDataException("attachment"));
  }

  public Optional<StoredFile> load(String token) {
    return store.findFile(token).map(file -> {
      if (file.data().length != file.meta().sizeBytes()
          || !sha256Hex(file.data()).equals(file.meta().sha256()))
        throw new StoredDataException("attachment contents");
      return file;
    });
  }

  public Optional<FileMeta> meta(String token) {
    return store.findMeta(token);
  }

  public void attachTeam(String token, long teamId) {
    if (token != null && !token.isBlank()) {
      store.attachTeam(token, teamId);
    }
  }

  public static String sanitizeFilename(String raw) {
    String base = raw == null ? "attachment" : raw.replace('\\', '/');
    int slash = base.lastIndexOf('/');
    if (slash >= 0) base = base.substring(slash + 1);
    base = base.strip().replaceAll("[^a-zA-Z0-9._-]", "_");
    if (base.isEmpty() || base.equals(".") || base.equals("..")) base = "attachment";
    if (base.length() > 160) base = base.substring(base.length() - 160);
    return base;
  }

  public static String extensionOf(String filename) {
    int dot = filename.lastIndexOf('.');
    if (dot < 0 || dot == filename.length() - 1) return "";
    return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
  }

  static boolean matchesSignature(String ext, byte[] bytes) {
    return switch (ext) {
      case "pdf" -> startsWithAscii(bytes, "%PDF-");
      case "ppt" -> hasOle2Header(bytes);
      case "doc" -> hasOle2Header(bytes) || startsWithAscii(bytes, "{\\rtf");
      case "pptx" -> isZipArchive(bytes, "ppt/presentation.xml");
      case "docx" -> isZipArchive(bytes, "word/document.xml");
      case "xlsx" -> isZipArchive(bytes, "xl/workbook.xml");
      case "zip" -> isZipArchive(bytes, null);
      case "mp3" -> bytes.length >= 10 && (asciiAt(bytes, 0, "ID3")
          || ((bytes[0] & 0xff) == 0xff && (bytes[1] & 0xe6) == 0xe2 && (bytes[2] & 0xf0) != 0xf0));
      case "wav" -> bytes.length >= 44 && asciiAt(bytes, 0, "RIFF") && asciiAt(bytes, 8, "WAVE");
      case "mp4" -> bytes.length >= 16 && asciiAt(bytes, 4, "ftyp") && (asciiAt(bytes, 8, "iso")
          || asciiAt(bytes, 8, "mp4") || asciiAt(bytes, 8, "avc1") || asciiAt(bytes, 8, "M4V "));
      case "png" -> bytes.length >= 8
          && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
          && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A;
      case "jpg", "jpeg" -> bytes.length >= 3
          && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
      case "webp" -> bytes.length >= 12
          && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
          && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
      case "csv", "txt" -> isUtf8Text(bytes);
      default -> false;
    };
  }

  private static boolean startsWithAscii(byte[] bytes, String magic) {
    byte[] prefix = magic.getBytes(StandardCharsets.US_ASCII);
    if (bytes.length < prefix.length) return false;
    int maxOffset = Math.min(16, bytes.length - prefix.length);
    for (int offset = 0; offset <= maxOffset; offset++) {
      boolean match = true;
      for (int i = 0; i < prefix.length; i++) {
        if (bytes[offset + i] != prefix[i]) {
          match = false;
          break;
        }
      }
      if (match) return true;
    }
    return false;
  }

  private static boolean hasOle2Header(byte[] bytes) {
    return bytes.length >= 8
        && (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
        && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0
        && (bytes[4] & 0xFF) == 0xA1 && (bytes[5] & 0xFF) == 0xB1
        && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0xE1;
  }

  private static boolean asciiAt(byte[] bytes, int offset, String value) {
    return value.equals(new String(bytes, offset, value.length(), StandardCharsets.US_ASCII));
  }

  private static boolean isZipArchive(byte[] bytes, String expectedPart) {
    if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K') return false;
    boolean header = (bytes[2] == 3 && bytes[3] == 4) || (bytes[2] == 5 && bytes[3] == 6);
    if (!header) return false;
    try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      var entry = zip.getNextEntry();
      if (expectedPart == null) return entry != null || bytes.length >= 22 && bytes[2] == 5;
      // Bound inspection of compressed Office files, including skipped entries.
      byte[] buffer = new byte[8192];
      long remaining = 64L * 1024 * 1024;
      for (int i = 0; entry != null && i < 4096; i++, entry = zip.getNextEntry()) {
        if (expectedPart.equals(entry.getName())) return zip.read() >= 0;
        int read;
        while ((read = zip.read(buffer)) >= 0) {
          remaining -= read;
          if (remaining < 0) return false;
        }
      }
      return false;
    } catch (IOException | IllegalArgumentException ex) {
      return false;
    }
  }

  private static boolean isUtf8Text(byte[] bytes) {
    for (byte b : bytes) {
      if (b == 0) return false;
    }
    try {
      StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
      return true;
    } catch (CharacterCodingException ex) {
      return false;
    }
  }

  private static String sha256Hex(byte[] bytes) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
      StringBuilder sb = new StringBuilder(digest.length * 2);
      for (byte b : digest) sb.append(String.format("%02x", b));
      return sb.toString();
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }
}
