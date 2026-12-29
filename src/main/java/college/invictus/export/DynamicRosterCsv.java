package college.invictus.export;

import java.io.StringWriter;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import org.h2.tools.Csv;
import org.h2.tools.SimpleResultSet;

public final class DynamicRosterCsv {
  private DynamicRosterCsv() {}

  public static String export(List<String> headers, List<List<String>> rows) {
    try (var records = new SimpleResultSet()) {
      for (String header : headers) {
        records.addColumn(cell(header), Types.VARCHAR, 0, 0);
      }
      for (List<String> row : rows) {
        if (row.size() != headers.size()) throw new IllegalArgumentException("CSV row does not match its headers.");
        Object[] cells = new Object[headers.size()];
        for (int i = 0; i < headers.size(); i++) {
          cells[i] = cell(row.get(i));
        }
        records.addRow(cells);
      }
      var out = new StringWriter();
      new Csv().write(out, records);
      return out.toString();
    } catch (SQLException ex) {
      throw new IllegalStateException("Cannot write roster export.", ex);
    }
  }

  public static String cell(String value) {
    if (value == null || value.isEmpty()) return "";
    String first = value.stripLeading();
    return !first.isEmpty() && "=+-@＝＋－＠".indexOf(first.charAt(0)) >= 0 ? "'" + value : value;
  }
}
