package college.invictus.export;

import college.invictus.domain.CampusEvent.ActivityDetails;
import college.invictus.domain.CampusEvent.RosterEntry;
import college.invictus.domain.FormSchema.Answer;
import college.invictus.domain.FormSchema.Field;
import college.invictus.service.FormService;
import java.io.StringWriter;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.*;
import org.h2.tools.Csv;
import org.h2.tools.SimpleResultSet;

public final class CampusRosterCsv {
  private CampusRosterCsv() {}

  public static String export(String question, List<RosterEntry> entries) {
    try (var records = new SimpleResultSet()) {
      column(records, "Participant");
      column(records, "Email");
      column(records, "Registered at (UTC)");
      column(records, "Checked in at (UTC)");
      boolean withAnswer = question != null && !question.isBlank();
      if (withAnswer) column(records, "Answer — " + question);
      for (var person : entries) {
        String registered = Instant.ofEpochMilli(person.joinedAt()).toString();
        String checked = person.checkedAt() == null ? "" : Instant.ofEpochMilli(person.checkedAt()).toString();
        if (withAnswer) {
          records.addRow(cell(person.name()), cell(person.email()), registered, checked, cell(person.answer()));
        } else {
          records.addRow(cell(person.name()), cell(person.email()), registered, checked);
        }
      }
      var out = new StringWriter();
      new Csv().write(out, records);
      return out.toString();
    } catch (SQLException ex) {
      throw new IllegalStateException("Cannot write activity roster.", ex);
    }
  }

  public static String export(ActivityDetails details, List<RosterEntry> entries, FormService forms) {
    if (details.formFields().isEmpty() && !details.isTeamActivity()
        && details.approvalMode() == college.invictus.domain.CampusEvent.ApprovalMode.INSTANT
        && !details.allowWaitlist() && !details.rules().submissions()
        && entries.stream().noneMatch(e -> e.submittedAt() != null)) {
      return export(details.question(), entries);
    }
    List<String> headers = new ArrayList<>();
    headers.add("Participant");
    headers.add("Email");
    headers.add("Status");
    headers.add("Pass Code");
    if (details.isTeamActivity()) {
      headers.add("Team Name");
      headers.add("Teammates");
      headers.add("Member details");
    }
    headers.add("Submission file");
    headers.add("Submitted at (UTC)");
    headers.add("Registered at (UTC)");
    headers.add("Checked in at (UTC)");
    boolean withLegacy = details.formFields().isEmpty() && !details.question().isBlank();
    if (withLegacy) headers.add("Answer — " + details.question());
    List<Field> inputFields = details.formFields().stream().filter(f -> f.type().isInput()).toList();
    for (Field f : inputFields) headers.add(f.label());

    List<List<String>> rows = new ArrayList<>();
    for (var person : entries) {
      List<String> row = new ArrayList<>();
      row.add(person.name());
      row.add(person.email());
      row.add(person.status());
      row.add(person.passCode());
      if (details.isTeamActivity()) {
        row.add(person.teamName());
        row.add(String.join(", ", person.teamMembers()));
        row.add(String.join(" | ", person.members().stream().map(m -> m.summary()).toList()));
      }
      row.add(person.submissionName() == null ? "" : person.submissionName());
      row.add(person.submittedAt() == null ? "" : Instant.ofEpochMilli(person.submittedAt()).toString());
      row.add(Instant.ofEpochMilli(person.joinedAt()).toString());
      row.add(person.checkedAt() == null ? "" : Instant.ofEpochMilli(person.checkedAt()).toString());
      if (withLegacy) row.add(person.answer());
      Map<String, Answer> parsed = forms.parseAnswers(person.answersJson());
      for (Field f : inputFields) {
        Answer a = parsed.get(f.id());
        row.add(a == null ? "" : a.displayValue());
      }
      rows.add(row);
    }
    return DynamicRosterCsv.export(headers, rows);
  }

  private static void column(SimpleResultSet records, String name) {
    records.addColumn(name, Types.VARCHAR, 0, 0);
  }

  private static String cell(String value) {
    if (value == null || value.isEmpty()) return "";
    String first = value.stripLeading();
    return !first.isEmpty() && "=+-@＝＋－＠".indexOf(first.charAt(0)) >= 0 ? "'" + value : value;
  }
}
