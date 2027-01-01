package college.invictus.service;

import college.invictus.data.FileStore.Scope;
import college.invictus.data.StoredDataException;
import college.invictus.data.StoredJson;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.FormSchema;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.Field;
import college.invictus.domain.FormSchema.FieldType;
import college.invictus.domain.Rules;
import jakarta.servlet.http.HttpServletRequest;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class FormService {
  private static final Pattern PHONE = Pattern.compile("[+0-9()\\s-]{7,20}");
  private static final TypeReference<List<Field>> FIELD_LIST = new TypeReference<>() {};
  private static final TypeReference<Map<String, Answer>> ANSWER_MAP = new TypeReference<>() {};

  private final JsonMapper json;
  private final FileService files;

  public FormService(JsonMapper json, FileService files) {
    this.json = json;
    this.files = files;
  }

  public List<Field> parseSchema(String rawJson) {
    if (rawJson == null || rawJson.isBlank()) throw new EventRuleException("The form definition is missing.");
    try {
      List<Field> parsed = json.readValue(rawJson, FIELD_LIST);
      if (parsed == null) throw new EventRuleException("A form definition must be a list of questions.");
      return FormSchema.validateSchema(parsed);
    } catch (EventRuleException ex) {
      throw ex;
    } catch (JacksonException | IllegalArgumentException ex) {
      throw new EventRuleException("Invalid form definition. Review your questions and try again.");
    }
  }

  public String writeSchema(List<Field> fields) {
    return json.writeValueAsString(FormSchema.validateSchema(fields));
  }

  public Map<String, Answer> parseAnswers(String rawJson) {
    var parsed = StoredJson.read(json, rawJson, ANSWER_MAP, "form answers");
    for (var entry : parsed.entrySet()) {
      Answer a = entry.getValue();
      if (!FormSchema.FIELD_ID.matcher(entry.getKey()).matches() || a.isEmpty()
          || (a.choices() != null && a.choices().stream().anyMatch(Objects::isNull))
          || (a.isFile() && (a.fileName() == null || a.fileSize() == null || a.fileSize() <= 0))) {
        throw new StoredDataException("form answers");
      }
    }
    return Collections.unmodifiableMap(parsed);
  }

  public String writeAnswers(Map<String, Answer> answers) {
    return json.writeValueAsString(answers == null ? Map.of() : answers);
  }

  public List<String> parseStringList(String rawJson) {
    return List.copyOf(StoredJson.read(json, rawJson, new TypeReference<List<String>>() {}, "list"));
  }

  public String writeJson(Object value) {
    return json.writeValueAsString(value);
  }

  /** Fingerprint the same records the page rendered. Compare again under the event lock. */
  public String version(Object... state) {
    try {
      byte[] bytes = json.writeValueAsBytes(state);
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public void checkVersion(String expected, Object... state) {
    // Old direct clients do not post a version. Current HTML forms always include one.
    if (expected != null && !expected.equals(version(state)))
      throw new EventRuleException("This form or its saved details changed. Open the latest page and review before saving.");
  }

  public void checkRequest(HttpServletRequest request, Object... state) {
    if (request != null) checkVersion(request.getParameter("_version"), state);
  }

  /** Question IDs are the only link between stored answers and their labels in reports. */
  public void protectAnswers(List<Field> before, List<Field> after, Collection<String> responses) {
    if (before.equals(after)) return;
    Map<String, Field> next = new HashMap<>();
    for (Field field : after) next.put(field.id(), field);
    Set<String> used = new HashSet<>();
    for (String raw : responses) used.addAll(parseAnswers(raw).keySet());
    for (Field original : before) {
      if (!used.contains(original.id())) continue;
      Field replacement = next.get(original.id());
      if (replacement == null || replacement.type() != original.type()
          || !replacement.label().equals(original.label())
          || !replacement.options().containsAll(original.options())
          || (original.allowOther() && !replacement.allowOther())
          || !Objects.equals(original.condition(), replacement.condition())
          || !Objects.equals(original.scaleConfig(), replacement.scaleConfig())) {
        throw new EventRuleException("'" + original.label()
            + "' has saved answers. Keep the original question and add a new one for different information.");
      }
    }
  }

  public Map<String, Answer> collectFromRequest(
      List<Field> schema,
      HttpServletRequest request,
      Map<String, Answer> existingAnswers,
      Scope fileScope,
      long ownerId,
      Long teamId,
      Long activityId) {
    Map<String, Answer> existing = existingAnswers == null ? Map.of() : existingAnswers;
    if (schema == null || schema.isEmpty()) {
      if (!existing.isEmpty()) throw new EventRuleException("The form changed. Reload before saving.");
      return Map.of();
    }
    if (request == null) throw new EventRuleException("Complete the registration or submission form first.");
    if (!schema.stream().filter(f -> f.type().isInput()).map(Field::id).toList().containsAll(existing.keySet()))
      throw new EventRuleException("The form no longer matches your saved answers. Contact the organiser.");
    MultipartHttpServletRequest multipart = request instanceof MultipartHttpServletRequest m ? m : null;

    // A combined registration can reuse the same question ID in the team and personal forms.
    String prefix = fileScope == Scope.HACKATHON_TEAM && "true".equals(request.getParameter("teamFields"))
        ? "team_cf_" : "cf_";

    // Pass 1: extract raw/typed values for every input field so conditional visibility can evaluate cleanly.
    Map<String, Answer> candidate = new LinkedHashMap<>();
    for (Field field : schema) {
      if (!field.type().isInput()) continue;
      String name = prefix + field.id();
      String[] values = request.getParameterValues(name);
      if ((field.type() != FieldType.CHECKBOXES && values != null && values.length > 1)
          || (multipart != null && multipart.getFiles(name).size() > 1)) {
        throw new EventRuleException("Submit one response for '" + field.label() + "'.");
      }
      candidate.put(field.id(), extractRaw(field, request, multipart, existing.get(field.id()), prefix));
    }

    // Pass 2: validate visible fields and persist uploaded files only when visible.
    Map<String, Answer> validated = new LinkedHashMap<>();
    for (Field field : schema) {
      if (!field.type().isInput()) continue;
      if (!FormSchema.isFieldVisible(field, schema, candidate)) {
        continue;
      }
      Answer raw = candidate.get(field.id());
      Answer clean = validateAndPersist(
          field, raw, request, multipart, existing.get(field.id()),
          fileScope, ownerId, teamId, activityId, prefix);
      if (clean != null && !clean.isEmpty()) {
        validated.put(field.id(), clean);
      }
    }
    return validated;
  }

  private Answer extractRaw(
      Field field,
      HttpServletRequest request,
      MultipartHttpServletRequest multipart,
      Answer previous, String prefix) {
    String param = prefix + field.id();
    String otherParam = prefix + "other_" + field.id();
    if (field.type() == FieldType.AGREEMENT) {
      String value = cleanText(request.getParameter(param));
      boolean agreed = "yes".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "on".equalsIgnoreCase(value);
      return Answer.text(agreed ? "Agreed" : "");
    }
    if (field.type() == FieldType.CHECKBOXES) {
      String[] vals = request.getParameterValues(param);
      List<String> list = vals == null ? List.of()
          : Arrays.stream(vals).map(s -> s == null ? "" : s.strip()).filter(s -> !s.isEmpty()).toList();
      String other = cleanText(request.getParameter(otherParam));
      return Answer.multi(list, list.contains("__other__") ? other : "");
    }
    if (field.type() == FieldType.SINGLE_CHOICE) {
      String val = cleanText(request.getParameter(param));
      String other = cleanText(request.getParameter(otherParam));
      return Answer.choice(val, "__other__".equals(val) ? other : "");
    }
    if (field.type() == FieldType.FILE_UPLOAD) {
      MultipartFile file = multipart == null ? null : multipart.getFile(param);
      if (file != null && !file.isEmpty()) {
        return Answer.file("pending", FileService.sanitizeFilename(file.getOriginalFilename()),
            file.getSize(), FileService.extensionOf(FileService.sanitizeFilename(file.getOriginalFilename())));
      }
      String keepToken = cleanText(request.getParameter(prefix + "keep_" + field.id()));
      if (!keepToken.isEmpty() && previous != null && keepToken.equals(previous.fileToken())) {
        return previous;
      }
      return Answer.text("");
    }
    return Answer.text(cleanText(request.getParameter(param)));
  }

  private Answer validateAndPersist(
      Field field,
      Answer raw,
      HttpServletRequest request,
      MultipartHttpServletRequest multipart,
      Answer previous,
      Scope scope,
      long ownerId,
      Long teamId,
      Long activityId, String prefix) {
    String label = field.label();
    if (field.type() == FieldType.FILE_UPLOAD) {
      String param = prefix + field.id();
      MultipartFile upload = multipart == null ? null : multipart.getFile(param);
      FileService.rejectEmptySelection(upload, label);
      if (upload != null && !upload.isEmpty()) {
        return files.saveUpload(upload, label, field.fileConfig(), scope, ownerId, teamId, activityId,
            previous == null ? null : previous.fileToken());
      }
      String keep = request.getParameter(prefix + "keep_" + field.id());
      String keepToken = cleanText(keep);
      if (!keepToken.isEmpty()) {
        if (previous == null || !keepToken.equals(previous.fileToken()))
          throw new EventRuleException("The file for '" + label + "' changed. Reload before saving.");
        files.validateExisting(keepToken, label, field.fileConfig(), scope, ownerId, teamId, activityId);
        return previous;
      }
      if (keep == null && previous != null && previous.isFile())
        throw new EventRuleException("Confirm whether to keep or remove the file for '" + label + "'.");
      if (field.required()) {
        throw new EventRuleException(label + " requires uploading a file (" + field.fileConfig().summaryLabel() + ").");
      }
      return null;
    }

    if (field.type() == FieldType.CHECKBOXES) {
      List<String> selected = new ArrayList<>();
      boolean hasOther = false;
      for (String choice : raw.choices()) {
        if ("__other__".equals(choice) && field.allowOther()) {
          if (!hasOther) selected.add(choice);
          hasOther = true;
        } else if (field.options().contains(choice)) {
          if (!selected.contains(choice)) selected.add(choice);
        } else {
          throw new EventRuleException("Choose valid options for '" + label + "'.");
        }
      }
      String other = "";
      if (hasOther) {
        other = Rules.text(raw.otherText(), label + " (Other)", 160);
      }
      if (field.required() && selected.isEmpty()) {
        throw new EventRuleException("Select at least one option for '" + label + "'.");
      }
      if (field.minLength() != null && !selected.isEmpty() && selected.size() < field.minLength()) {
        throw new EventRuleException("Select at least " + field.minLength() + " options for '" + label + "'.");
      }
      if (field.maxLength() != null && selected.size() > field.maxLength()) {
        throw new EventRuleException("Select at most " + field.maxLength() + " options for '" + label + "'.");
      }
      return selected.isEmpty() ? null : Answer.multi(selected, other);
    }

    if (field.type() == FieldType.SINGLE_CHOICE || field.type() == FieldType.DROPDOWN) {
      String chosen = raw.text();
      if (chosen.isEmpty()) {
        if (field.required()) throw new EventRuleException("Select an option for '" + label + "'.");
        return null;
      }
      if ("__other__".equals(chosen) && field.allowOther()) {
        String other = Rules.text(raw.otherText(), label + " (Other)", 160);
        return Answer.choice("__other__", other);
      }
      if (!field.options().contains(chosen)) {
        throw new EventRuleException("Choose a valid option for '" + label + "'.");
      }
      return Answer.choice(chosen, "");
    }

    if (field.type() == FieldType.AGREEMENT) {
      if (!raw.isEmpty()) return raw;
      if (field.required()) {
        throw new EventRuleException("Please confirm '" + label + "'.");
      }
      return null;
    }

    String value = raw.text();
    if (value.isEmpty()) {
      if (field.required()) throw new EventRuleException("Enter a response for '" + label + "'.");
      return null;
    }

    return switch (field.type()) {
      case SHORT_TEXT -> {
        String clean = Rules.text(value, label, field.effectiveMaxLength());
        if (clean.chars().anyMatch(Character::isISOControl)) {
          throw new EventRuleException(label + " must fit on one line.");
        }
        checkMinLength(field, clean);
        if (field.pattern() != null && !field.pattern().isEmpty()
            && !Pattern.compile(field.pattern()).matcher(clean).matches()) {
          String hint = field.patternHint() != null && !field.patternHint().isEmpty()
              ? field.patternHint()
              : label + " does not match the required format.";
          throw new EventRuleException(hint);
        }
        yield Answer.text(clean);
      }
      case PARAGRAPH -> {
        String clean = Rules.text(value, label, field.effectiveMaxLength());
        checkMinLength(field, clean);
        yield Answer.text(clean);
      }
      case EMAIL -> Answer.text(Rules.email(value));
      case URL -> {
        String clean = Rules.projectLink(value);
        yield Answer.text(clean);
      }
      case PHONE -> {
        if (!PHONE.matcher(value).matches() || value.chars().filter(Character::isDigit).count() < 7) {
          throw new EventRuleException("Enter a valid phone number for '" + label + "'.");
        }
        yield Answer.text(value);
      }
      case DATE -> {
        try {
          LocalDate.parse(value);
          yield Answer.text(value);
        } catch (DateTimeParseException ex) {
          throw new EventRuleException("Enter a valid date (YYYY-MM-DD) for '" + label + "'.");
        }
      }
      case TIME -> {
        try {
          LocalTime.parse(value);
          yield Answer.text(value);
        } catch (DateTimeParseException ex) {
          throw new EventRuleException("Enter a valid time (HH:MM) for '" + label + "'.");
        }
      }
      case NUMBER -> {
        try {
          double num = Double.parseDouble(value);
          if (!Double.isFinite(num)) throw new NumberFormatException();
          if (field.minNumber() != null && num < field.minNumber()) {
            throw new EventRuleException(label + " must be at least " + formatNumber(field.minNumber()) + ".");
          }
          if (field.maxNumber() != null && num > field.maxNumber()) {
            throw new EventRuleException(label + " must be at most " + formatNumber(field.maxNumber()) + ".");
          }
          yield Answer.text(value);
        } catch (NumberFormatException ex) {
          throw new EventRuleException("Enter a valid number for '" + label + "'.");
        }
      }
      case LINEAR_SCALE -> {
        try {
          int val = Integer.parseInt(value);
          var sc = field.scaleConfig();
          if (val < sc.min() || val > sc.max()) {
            throw new EventRuleException(label + " must be between " + sc.min() + " and " + sc.max() + ".");
          }
          yield Answer.text(String.valueOf(val));
        } catch (NumberFormatException ex) {
          throw new EventRuleException("Choose a rating on the scale for '" + label + "'.");
        }
      }
      default -> Answer.text(value);
    };
  }

  private void checkMinLength(Field field, String clean) {
    if (field.minLength() != null && clean.length() < field.minLength()) {
      throw new EventRuleException(field.label() + " must be at least " + field.minLength() + " characters.");
    }
  }

  private static String formatNumber(double d) {
    return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
  }

  private static String cleanText(String raw) {
    return raw == null ? "" : raw.strip();
  }

  public static List<String> collectFileTokens(List<Map<String, Answer>> responses) {
    List<String> tokens = new ArrayList<>();
    for (Map<String, Answer> resp : responses) {
      for (Answer ans : resp.values()) {
        if (ans != null && ans.isFile() && !tokens.contains(ans.fileToken())) {
          tokens.add(ans.fileToken());
        }
      }
    }
    return tokens;
  }
}
