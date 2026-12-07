package college.invictus.export;

import java.io.StringWriter;
import org.h2.tools.Csv;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

@Component
public class RosterCsv {
    private final JdbcTemplate db;
    public RosterCsv(JdbcTemplate db) { this.db=db; }
    public String export() {
        // Prefix spreadsheet formula characters in every user-controlled cell.
        String query="""
            select case when regexp_like(trim(a.display_name),'^[=+@-]') then concat(char(39),a.display_name) else a.display_name end "Participant",
            case when regexp_like(trim(a.email),'^[=+@-]') then concat(char(39),a.email) else a.email end "Email",
            case when regexp_like(trim(t.name),'^[=+@-]') then concat(char(39),t.name) else t.name end "Team",
            case when checked_at is null then 'Expected' else 'Checked in' end "Attendance"
            from account a left join team t on a.team_id=t.id where role='PARTICIPANT' order by a.display_name
            """;
        return db.query(query,(ResultSetExtractor<String>) results -> {
            StringWriter out=new StringWriter();
            new Csv().write(out,results);
            return out.toString();
        });
    }
}
