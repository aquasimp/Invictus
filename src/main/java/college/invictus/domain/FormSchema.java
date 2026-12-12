package college.invictus.domain;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Dynamic, Google-Forms-style schema, conditional logic, validation rules,
 * presets, and response representation shared by Hackathon and Campus Events.
 */
public final class FormSchema {
  public static final int MAX_FIELDS = 40;
  public static final Pattern FIELD_ID = Pattern.compile("[a-zA-Z0-9_-]{1,48}");
  public static final List<String> ALL_FILE_EXTENSIONS = List.of(
      "pdf", "ppt", "pptx", "doc", "docx", "png", "jpg", "jpeg", "webp", "zip", "csv", "txt",
      "mp3", "wav", "mp4", "xlsx");

  public enum FieldType {
    SHORT_TEXT("Short text", false),
    PARAGRAPH("Paragraph", false),
    SINGLE_CHOICE("Multiple choice", true),
    DROPDOWN("Dropdown", true),
    CHECKBOXES("Checkboxes", true),
    NUMBER("Number", false),
    EMAIL("Email", false),
    PHONE("Phone", false),
    URL("HTTPS Link", false),
    DATE("Date", false),
    TIME("Time", false),
    LINEAR_SCALE("Linear scale", false),
    AGREEMENT("Agreement / Consent", false),
    FILE_UPLOAD("File upload (PPT / PDF / Docs)", false),
    SECTION("Section header", false);

    private final String label;
    private final boolean hasOptions;

    FieldType(String label, boolean hasOptions) {
      this.label = label;
      this.hasOptions = hasOptions;
    }

    public String label() {
      return label;
    }

    public boolean hasOptions() {
      return hasOptions;
    }

    public boolean isInput() {
      return this != SECTION;
    }
  }

  public enum ConditionOperator {
    EQUALS("equals"),
    NOT_EQUALS("does not equal"),
    CONTAINS("contains"),
    NOT_EMPTY("is answered");

    private final String label;

    ConditionOperator(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  public record Condition(String fieldId, ConditionOperator operator, String value) {
    public Condition {
      fieldId = fieldId == null ? "" : fieldId.strip();
      operator = operator == null ? ConditionOperator.EQUALS : operator;
      value = value == null ? "" : value.strip();
    }

    public boolean isActive() {
      return !fieldId.isEmpty();
    }
  }

  public record FileConfig(List<String> allowedExtensions, int maxSizeMb) {
    public static final FileConfig DEFAULT_DECK =
        new FileConfig(List.of("pdf", "ppt", "pptx"), 15);

    public FileConfig {
      List<String> cleaned = new ArrayList<>();
      if (allowedExtensions != null) {
        for (String ext : allowedExtensions) {
          if (ext == null) continue;
          String norm = ext.strip().toLowerCase(Locale.ROOT).replaceFirst("^\\.", "");
          if (ALL_FILE_EXTENSIONS.contains(norm) && !cleaned.contains(norm)) {
            cleaned.add(norm);
          }
        }
      }
      if (cleaned.isEmpty()) cleaned = List.of("pdf", "ppt", "pptx");
      allowedExtensions = List.copyOf(cleaned);
      if (maxSizeMb < 1 || maxSizeMb > 25) {
        maxSizeMb = Math.min(25, Math.max(1, maxSizeMb == 0 ? 10 : maxSizeMb));
      }
    }

    public String acceptAttribute() {
      return allowedExtensions.stream().map(e -> "." + e).collect(java.util.stream.Collectors.joining(","));
    }

    public String summaryLabel() {
      return String.join(", ", allowedExtensions).toUpperCase(Locale.ROOT) + " · up to " + maxSizeMb + " MB";
    }
  }

  public record ScaleConfig(int min, int max, String minLabel, String maxLabel) {
    public static final ScaleConfig DEFAULT = new ScaleConfig(1, 5, "Low", "High");

    public ScaleConfig {
      if (min < 0 || min > 1) min = 1;
      if (max < min + 1 || max > 10) max = Math.max(min + 1, Math.min(10, max <= 0 ? 5 : max));
      minLabel = cleanOptional(minLabel, 40);
      maxLabel = cleanOptional(maxLabel, 40);
    }

    public List<Integer> values() {
      List<Integer> vals = new ArrayList<>();
      for (int i = min; i <= max; i++) vals.add(i);
      return vals;
    }
  }

  public record Field(
      String id,
      FieldType type,
      String label,
      String helpText,
      String placeholder,
      boolean required,
      List<String> options,
      boolean allowOther,
      Integer minLength,
      Integer maxLength,
      Double minNumber,
      Double maxNumber,
      FileConfig fileConfig,
      ScaleConfig scaleConfig,
      Condition condition,
      String pattern,
      String patternHint) {

    public Field(
        String id,
        FieldType type,
        String label,
        String helpText,
        String placeholder,
        boolean required,
        List<String> options,
        boolean allowOther,
        Integer minLength,
        Integer maxLength,
        Double minNumber,
        Double maxNumber,
        FileConfig fileConfig,
        ScaleConfig scaleConfig,
        Condition condition) {
      this(id, type, label, helpText, placeholder, required, options, allowOther,
          minLength, maxLength, minNumber, maxNumber, fileConfig, scaleConfig, condition, "", "");
    }

    public Field {
      if (id == null || !FIELD_ID.matcher(id.strip()).matches()) {
        throw new EventRuleException("Each form field needs a valid identifier.");
      }
      id = id.strip();
      type = type == null ? FieldType.SHORT_TEXT : type;
      label = Rules.text(label, "Question label", 160);
      if (label.chars().anyMatch(Character::isISOControl)) {
        throw new EventRuleException("Question label must fit on one line.");
      }
      helpText = cleanOptional(helpText, 400);
      placeholder = cleanOptionalLine(placeholder, 120);
      if (type == FieldType.SECTION) required = false;

      List<String> cleanOptions = new ArrayList<>();
      if (type.hasOptions()) {
        if (options != null) {
          for (String opt : options) {
            if (opt == null || opt.isBlank()) continue;
            String trimmed = opt.strip();
            if (trimmed.length() > 120 || trimmed.chars().anyMatch(Character::isISOControl)) {
              throw new EventRuleException("Choice option for '" + label + "' must be 1 to 120 characters on one line.");
            }
            if (trimmed.equals("__other__")) {
              throw new EventRuleException("Use a different option name for '" + label + "'.");
            }
            if (!cleanOptions.contains(trimmed)) cleanOptions.add(trimmed);
          }
        }
        if (cleanOptions.isEmpty()) {
          throw new EventRuleException("Add at least one option for '" + label + "'.");
        }
        if (cleanOptions.size() > 30) {
          throw new EventRuleException("Keep options for '" + label + "' at 30 or fewer.");
        }
      }
      options = List.copyOf(cleanOptions);
      if (type != FieldType.SINGLE_CHOICE && type != FieldType.CHECKBOXES) allowOther = false;

      if (minLength != null && minLength < 0) minLength = 0;
      if (maxLength != null && maxLength < 1) maxLength = null;
      if (minLength != null && maxLength != null && minLength > maxLength) {
        throw new EventRuleException("Minimum length cannot exceed maximum length for '" + label + "'.");
      }
      int possible = switch (type) {
        case CHECKBOXES -> options.size() + (allowOther ? 1 : 0);
        case SHORT_TEXT, PARAGRAPH -> maxLength == null
            ? (type == FieldType.PARAGRAPH ? 2000 : 240) : Math.min(maxLength, 4000);
        default -> Integer.MAX_VALUE;
      };
      if (minLength != null && minLength > possible) {
        throw new EventRuleException("The minimum for '" + label + "' exceeds " + possible + ".");
      }
      if (minNumber != null && maxNumber != null && minNumber > maxNumber) {
        throw new EventRuleException("Minimum number cannot exceed maximum number for '" + label + "'.");
      }

      pattern = cleanOptionalLine(pattern, 120);
      patternHint = cleanOptionalLine(patternHint, 140);
      if (!pattern.isEmpty() && type == FieldType.SHORT_TEXT) {
        try {
          Pattern.compile(pattern);
        } catch (java.util.regex.PatternSyntaxException ex) {
          throw new EventRuleException("Invalid regex pattern on '" + label + "'.");
        }
      } else if (type != FieldType.SHORT_TEXT) {
        pattern = "";
        patternHint = "";
      }

      fileConfig = type == FieldType.FILE_UPLOAD ? (fileConfig == null ? FileConfig.DEFAULT_DECK : fileConfig) : null;
      scaleConfig = type == FieldType.LINEAR_SCALE ? (scaleConfig == null ? ScaleConfig.DEFAULT : scaleConfig) : null;
      condition = (condition != null && condition.isActive()) ? condition : null;
    }

    public int effectiveMaxLength() {
      if (maxLength != null) return Math.min(maxLength, 4000);
      return type == FieldType.PARAGRAPH ? 2000 : 240;
    }

    public String conditionSummary(Map<String, Field> byId) {
      if (condition == null) return "";
      Field target = byId.get(condition.fieldId());
      String targetName = target == null ? condition.fieldId() : target.label();
      if (condition.operator() == ConditionOperator.NOT_EMPTY) {
        return "Shown when \"" + targetName + "\" is answered";
      }
      return "Shown when \"" + targetName + "\" " + condition.operator().label() + " \"" + condition.value() + "\"";
    }
  }

  public record Answer(
      String text,
      List<String> choices,
      String otherText,
      String fileToken,
      String fileName,
      Long fileSize,
      String fileExt) {

    public static Answer text(String value) {
      return new Answer(value == null ? "" : value, List.of(), "", null, null, null, null);
    }

    public static Answer choice(String value, String otherText) {
      return new Answer(value == null ? "" : value, List.of(), otherText == null ? "" : otherText, null, null, null, null);
    }

    public static Answer multi(List<String> values, String otherText) {
      return new Answer("", values == null ? List.of() : List.copyOf(values),
          otherText == null ? "" : otherText, null, null, null, null);
    }

    public static Answer file(String token, String name, long size, String ext) {
      return new Answer("", List.of(), "", token, name, size, ext);
    }

    public boolean isEmpty() {
      boolean hasText = text != null && !text.isBlank();
      boolean hasChoices = choices != null && !choices.isEmpty();
      boolean hasOther = otherText != null && !otherText.isBlank();
      boolean hasFile = fileToken != null && !fileToken.isBlank();
      return !hasText && !hasChoices && !hasOther && !hasFile;
    }

    public String displayValue() {
      if (fileToken != null && !fileToken.isBlank()) {
        String name = fileName == null ? "Attachment" : fileName;
        return fileSize == null ? name : name + " (" + humanBytes(fileSize) + ")";
      }
      if (choices != null && !choices.isEmpty()) {
        List<String> parts = new ArrayList<>();
        for (String c : choices) {
          if ("__other__".equals(c)) {
            if (otherText != null && !otherText.isBlank()) parts.add("Other: " + otherText);
          } else {
            parts.add(c);
          }
        }
        return String.join(", ", parts);
      }
      if ("__other__".equals(text)) {
        return otherText == null || otherText.isBlank() ? "Other" : "Other: " + otherText;
      }
      return text == null ? "" : text;
    }

    public boolean isFile() {
      return fileToken != null && !fileToken.isBlank();
    }

    public String fileSizeLabel() {
      return fileSize == null ? "" : humanBytes(fileSize);
    }
  }

  public record SummaryBar(String label, int count, int percent) {}

  public record FieldSummary(
      String fieldId,
      String label,
      FieldType type,
      int responseCount,
      List<SummaryBar> breakdown,
      String averageLabel,
      List<String> recentTexts,
      List<Answer> files) {}

  private FormSchema() {}

  public static List<Field> validateSchema(List<Field> fields) {
    if (fields == null || fields.isEmpty()) return List.of();
    if (fields.size() > MAX_FIELDS) {
      throw new EventRuleException("Forms can have at most " + MAX_FIELDS + " fields.");
    }
    Map<String, Field> byId = new LinkedHashMap<>();
    for (Field f : fields) {
      if (f == null) throw new EventRuleException("A form question cannot be null.");
      if (byId.containsKey(f.id())) {
        throw new EventRuleException("Duplicate field identifier '" + f.id() + "'.");
      }
      byId.put(f.id(), f);
    }
    for (Field f : fields) {
      if ((f.allowOther() && byId.containsKey("other_" + f.id()))
          || (f.type() == FieldType.FILE_UPLOAD && byId.containsKey("keep_" + f.id()))) {
        throw new EventRuleException("Conflicting field identifiers for '" + f.label() + "'.");
      }
      if (f.condition() != null) {
        Field target = byId.get(f.condition().fieldId());
        if (target == null || !target.type().isInput()) {
          throw new EventRuleException("Conditional rule on '" + f.label() + "' references an invalid question.");
        }
        if (target.id().equals(f.id())) {
          throw new EventRuleException("A question cannot depend on itself ('" + f.label() + "').");
        }
        Set<String> seen = new HashSet<>();
        String cur = f.id();
        while (cur != null) {
          if (!seen.add(cur)) {
            throw new EventRuleException("Conditional rules cannot form a cycle (check '" + f.label() + "').");
          }
          Field node = byId.get(cur);
          cur = node != null && node.condition() != null ? node.condition().fieldId() : null;
        }
      }
    }
    return List.copyOf(fields);
  }

  public static boolean isFieldVisible(Field field, List<Field> allFields, Map<String, Answer> answers) {
    Map<String, Field> byId = new LinkedHashMap<>();
    for (Field f : allFields) byId.put(f.id(), f);
    return isVisibleInternal(field, byId, answers, new HashSet<>());
  }

  private static boolean isVisibleInternal(
      Field field, Map<String, Field> byId, Map<String, Answer> answers, Set<String> visiting) {
    if (field.condition() == null || !field.condition().isActive()) return true;
    if (!visiting.add(field.id())) return false;
    Field target = byId.get(field.condition().fieldId());
    if (target == null) return false;
    if (!isVisibleInternal(target, byId, answers, visiting)) return false;
    Answer targetAnswer = answers.get(target.id());
    return matchesCondition(field.condition(), targetAnswer);
  }

  public static boolean matchesCondition(Condition cond, Answer answer) {
    if (cond == null || !cond.isActive()) return true;
    boolean empty = answer == null || answer.isEmpty();
    if (cond.operator() == ConditionOperator.NOT_EMPTY) return !empty;
    String expected = cond.value();
    if (empty) return cond.operator() == ConditionOperator.NOT_EQUALS;

    List<String> values = new ArrayList<>();
    if (answer.choices() != null && !answer.choices().isEmpty()) {
      for (String c : answer.choices()) {
        values.add("__other__".equals(c) ? answer.otherText() : c);
      }
    } else if ("__other__".equals(answer.text())) {
      values.add(answer.otherText());
    } else if (answer.isFile()) {
      values.add(answer.fileName() == null ? "" : answer.fileName());
    } else if (answer.text() != null) {
      values.add(answer.text());
    }

    return switch (cond.operator()) {
      case EQUALS -> values.stream().anyMatch(v -> v.equalsIgnoreCase(expected));
      case NOT_EQUALS -> values.stream().noneMatch(v -> v.equalsIgnoreCase(expected));
      case CONTAINS -> values.stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT)));
      case NOT_EMPTY -> true;
    };
  }

  public static List<FieldSummary> summarize(List<Field> fields, List<Map<String, Answer>> allResponses) {
    List<FieldSummary> summaries = new ArrayList<>();
    for (Field field : fields) {
      if (!field.type().isInput()) continue;
      int count = 0;
      Map<String, Integer> counts = new LinkedHashMap<>();
      if (field.type().hasOptions()) {
        for (String opt : field.options()) counts.put(opt, 0);
        if (field.allowOther()) counts.put("Other", 0);
      } else if (field.type() == FieldType.LINEAR_SCALE && field.scaleConfig() != null) {
        for (Integer v : field.scaleConfig().values()) counts.put(String.valueOf(v), 0);
      } else if (field.type() == FieldType.AGREEMENT) {
        counts.put("Agreed", 0);
      }

      double sum = 0;
      int numericCount = 0;
      List<String> recentTexts = new ArrayList<>();
      List<Answer> files = new ArrayList<>();

      for (Map<String, Answer> resp : allResponses) {
        Answer ans = resp.get(field.id());
        if (ans == null || ans.isEmpty()) continue;
        count++;
        if (field.type() == FieldType.FILE_UPLOAD && ans.isFile()) {
          files.add(ans);
        } else if (field.type() == FieldType.CHECKBOXES) {
          for (String c : ans.choices()) {
            String key = "__other__".equals(c) ? "Other" : c;
            counts.merge(key, 1, Integer::sum);
          }
        } else if (field.type() == FieldType.SINGLE_CHOICE || field.type() == FieldType.DROPDOWN) {
          String key = "__other__".equals(ans.text()) ? "Other" : ans.text();
          counts.merge(key, 1, Integer::sum);
        } else if (field.type() == FieldType.AGREEMENT) {
          counts.merge("Agreed", 1, Integer::sum);
        } else if (field.type() == FieldType.LINEAR_SCALE || field.type() == FieldType.NUMBER) {
          try {
            double val = Double.parseDouble(ans.text().strip());
            sum += val;
            numericCount++;
            if (field.type() == FieldType.LINEAR_SCALE) {
              counts.merge(String.valueOf((int) Math.round(val)), 1, Integer::sum);
            }
          } catch (NumberFormatException ignored) {}
        } else {
          if (recentTexts.size() < 6) recentTexts.add(ans.displayValue());
        }
      }

      List<SummaryBar> bars = new ArrayList<>();
      if (!counts.isEmpty()) {
        int denom = Math.max(1, count);
        for (var entry : counts.entrySet()) {
          int pct = (int) Math.round(entry.getValue() * 100.0 / denom);
          bars.add(new SummaryBar(entry.getKey(), entry.getValue(), pct));
        }
      }
      String avg = numericCount > 0
          ? String.format(Locale.ENGLISH, "%.2f avg (%d responses)", sum / numericCount, numericCount)
          : "";
      summaries.add(new FieldSummary(field.id(), field.label(), field.type(), count, bars, avg, recentTexts, files));
    }
    return summaries;
  }

  public static String humanBytes(long bytes) {
    if (bytes < 1024) return bytes + " B";
    double kb = bytes / 1024.0;
    if (kb < 1024) return String.format(Locale.ENGLISH, "%.1f KB", kb);
    return String.format(Locale.ENGLISH, "%.1f MB", kb / 1024.0);
  }

  private static String cleanOptional(String value, int max) {
    if (value == null || value.isBlank()) return "";
    return Rules.text(value, "Text", max);
  }

  private static String cleanOptionalLine(String value, int max) {
    String clean = cleanOptional(value, max);
    if (clean.chars().anyMatch(Character::isISOControl)) {
      throw new EventRuleException("Text must fit on one line.");
    }
    return clean;
  }

  // Built-in templates so organisers can populate rich forms in one click.
  public static Map<String, List<Field>> presets() {
    Map<String, List<Field>> map = new LinkedHashMap<>();

    map.put("hackathon_registration", List.of(
        new Field("sec_contact", FieldType.SECTION, "Participant Details", "Contact and academic profile used by the organising desk.", "", false, List.of(), false, null, null, null, null, null, null, null),
        new Field("phone", FieldType.PHONE, "WhatsApp / Phone number", "Used only for event-day coordination.", "+91 98765 43210", true, List.of(), false, null, null, null, null, null, null, null),
        new Field("year_branch", FieldType.DROPDOWN, "Year & Department", "", "", true, List.of("1st Year", "2nd Year", "3rd Year", "Final Year", "Postgraduate"), false, null, null, null, null, null, null, null),
        new Field("github", FieldType.URL, "GitHub or Portfolio URL", "Share your profile or past builds.", "https://github.com/username", false, List.of(), false, null, null, null, null, null, null, null),
        new Field("tshirt", FieldType.SINGLE_CHOICE, "T-Shirt / Swag Size", "", "", false, List.of("S", "M", "L", "XL", "XXL"), false, null, null, null, null, null, null, null),
        new Field("resume_pdf", FieldType.FILE_UPLOAD, "Resume or Student ID (PDF)", "Optional supporting document.", "", false, List.of(), false, null, null, null, null, new FileConfig(List.of("pdf"), 5), null, null)
    ));

    map.put("hackathon_team", List.of(
        new Field("sec_round1", FieldType.SECTION, "Round 1 Idea Screening", "Upload your team's pitch deck (PPT/PDF) and problem statement summary.", "", false, List.of(), false, null, null, null, null, null, null, null),
        new Field("problem_stmt", FieldType.SINGLE_CHOICE, "Problem Statement Category", "Select the core challenge your team is solving.", "", true, List.of("Campus & EdTech", "Healthcare & Accessibility", "FinTech & Security", "Climate & Sustainability", "Open Innovation"), true, null, null, null, null, null, null, null),
        new Field("idea_abstract", FieldType.PARAGRAPH, "Solution Abstract", "Describe the problem, proposed architecture, and expected impact.", "Summarize your idea in 3-5 sentences...", true, List.of(), false, 30, 1500, null, null, null, null, null),
        new Field("round1_deck", FieldType.FILE_UPLOAD, "Round 1 Pitch Deck (PPT / PPTX / PDF)", "Recommended 6-10 slides covering Problem, Architecture, Tech Stack, and Feasibility.", "", true, List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "ppt", "pptx"), 15), null, null),
        new Field("hardware_req", FieldType.SINGLE_CHOICE, "Do you need hardware or lab power equipment?", "", "", true, List.of("No, software only", "Yes, hardware / IoT setup"), false, null, null, null, null, null, null, null),
        new Field("hardware_list", FieldType.PARAGRAPH, "List required hardware / components", "Specify sensors, boards, or special power requirements.", "e.g. Raspberry Pi 5, 2 power strips", true, List.of(), false, null, 500, null, null, null, null, new Condition("hardware_req", ConditionOperator.EQUALS, "Yes, hardware / IoT setup"))
    ));

    map.put("hackathon_submission", List.of(
        new Field("sec_final", FieldType.SECTION, "Final Evaluation Details", "Additional evidence for the judging panel.", "", false, List.of(), false, null, null, null, null, null, null, null),
        new Field("arch_diagram", FieldType.FILE_UPLOAD, "Architecture / System Design Diagram (PDF or Image)", "Optional visual architecture or supplementary report.", "", false, List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "png", "jpg", "jpeg"), 10), null, null),
        new Field("built_during_event", FieldType.CHECKBOXES, "Deliverables included in this submission", "", "", true, List.of("Working prototype", "Source code repository", "Pitch deck (PPT/PDF)", "Demo video", "API / Docs"), false, null, null, null, null, null, null, null),
        new Field("readiness", FieldType.LINEAR_SCALE, "Prototype readiness level", "", "", false, List.of(), false, null, null, null, null, null, new ScaleConfig(1, 5, "Early concept", "Production ready"), null),
        new Field("ai_disclosure", FieldType.PARAGRAPH, "Third-party APIs, datasets & AI usage notes", "Acknowledge external datasets, open-source models, or pre-existing libraries.", "", false, List.of(), false, null, 800, null, null, null, null, null)
    ));

    map.put("campus_pitch", List.of(
        new Field("team_role", FieldType.DROPDOWN, "Participation Track", "", "", true, List.of("Software Prototype", "Business Case Study", "Research Poster", "Design Challenge"), false, null, null, null, null, null, null, null),
        new Field("deck_file", FieldType.FILE_UPLOAD, "Submission Deck (PPT / PPTX / PDF)", "Upload your presentation slides or case brief.", "", true, List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "ppt", "pptx"), 15), null, null),
        new Field("abstract", FieldType.PARAGRAPH, "Executive Summary", "", "Key takeaways of your submission", true, List.of(), false, null, 1000, null, null, null, null, null),
        new Field("contact", FieldType.PHONE, "Contact Number", "", "+91 ...", true, List.of(), false, null, null, null, null, null, null, null)
    ));

    map.put("campus_sports", List.of(
        new Field("jersey_size", FieldType.DROPDOWN, "Jersey / Kit Size", "", "", true, List.of("XS", "S", "M", "L", "XL", "XXL"), false, null, null, null, null, null, null, null),
        new Field("position", FieldType.SHORT_TEXT, "Preferred Position / Category", "", "e.g. All-rounder / Point Guard", true, List.of(), false, null, 100, null, null, null, null, null),
        new Field("college_id", FieldType.FILE_UPLOAD, "College ID Card Scan (PDF / Image)", "Upload proof of current enrollment.", "", false, List.of(), false, null, null, null, null, new FileConfig(List.of("pdf", "png", "jpg", "jpeg"), 5), null, null),
        new Field("emergency_phone", FieldType.PHONE, "Emergency Contact Phone", "", "+91 ...", true, List.of(), false, null, null, null, null, null, null, null)
    ));

    map.put("campus_workshop", List.of(
        new Field("experience", FieldType.LINEAR_SCALE, "Current comfort level with this topic", "", "", true, List.of(), false, null, null, null, null, null, new ScaleConfig(1, 5, "Complete beginner", "Advanced"), null),
        new Field("laptop_os", FieldType.SINGLE_CHOICE, "Operating System on your laptop", "", "", true, List.of("Windows", "macOS", "Linux", "Not bringing a laptop"), false, null, null, null, null, null, null, null),
        new Field("prereq", FieldType.CHECKBOXES, "Pre-session setup completed", "", "", false, List.of("Installed required SDK/IDE", "Created GitHub account", "Downloaded starter files"), false, null, null, null, null, null, null, null)
    ));

    return map;
  }
}
