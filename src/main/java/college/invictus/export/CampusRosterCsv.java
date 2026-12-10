package college.invictus.export;

import college.invictus.domain.CampusEvent.RosterEntry;
import java.io.StringWriter;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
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
      boolean withAnswer = !question.isBlank();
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

  private static void column(SimpleResultSet records, String name) {
    records.addColumn(name, Types.VARCHAR, 0, 0);
  }

  private static String cell(String value) {
    String first = value.stripLeading();
    return !first.isEmpty() && "=+-@＝＋－＠".indexOf(first.charAt(0)) >= 0 ? "'" + value : value;
  }
}
