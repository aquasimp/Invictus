package college.invictus.service;

import college.invictus.data.*;
import college.invictus.domain.*;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PublicationService {
    public record Readiness(List<String> blockers,List<RankingPolicy.Standing> standings,int judges,int eligible,List<String> absent) {
        public boolean ready() { return blockers.isEmpty(); }
    }
    private final EventStore events;
    private final ProjectStore projects;
    private final Directory people;
    private final RankingPolicy ranking;
    private final EventGate gate;
    private final Clock clock;
    private final JdbcTemplate db;
    public PublicationService(EventStore events,ProjectStore projects,Directory people,RankingPolicy ranking,EventGate gate,Clock clock,JdbcTemplate db) {
        this.events=events; this.projects=projects; this.people=people; this.ranking=ranking; this.gate=gate; this.clock=clock; this.db=db;
    }
    public Readiness readiness() {
        List<String> blockers=new ArrayList<>();
        var standings=ranking.rank(projects.entries());
        int judges=people.judgeCount();
        if(clock.instant().isBefore(events.event().deadline())) blockers.add("The submission window is still open.");
        if(standings.isEmpty()) blockers.add("At least one team must submit a project.");
        if(judges<2) blockers.add("At least two judges are required for final results.");
        int missing=0;
        Set<Long> submitted=new HashSet<>();
        for(var row:standings) {
            submitted.add(row.entry().teamId());
            missing+=judges-row.entry().reviews().size();
        }
        if(missing>0) blockers.add(missing+" current scorecard"+(missing==1?" is":"s are")+" outstanding.");
        var contributors=people.roster().stream().filter(m->submitted.contains(m.teamId())).toList();
        var absent=contributors.stream().filter(m->m.checked()==null).map(Directory.Member::name).toList();
        return new Readiness(List.copyOf(blockers),standings,judges,contributors.size()-absent.size(),absent);
    }
    @Transactional public int publish(Organiser organiser) {
        var state=gate.locked();
        if(state.published()!=null) return db.queryForObject("select count(*) from certificate",Integer.class);
        var check=readiness();
        if(!check.ready()) throw new EventRuleException(String.join(" ",check.blockers()));
        long now=clock.millis();
        for(var row:check.standings()) {
            var e=row.entry();
            db.update("""
                insert into certificate(code,participant_id,holder,team_name,project_title,placing,issued_at,recipient)
                select upper(replace(cast(random_uuid() as varchar),'-','')),id,display_name,?,?,?,?,email
                from account where team_id=? and checked_at is not null and role='PARTICIPANT'
                """,e.team(),e.title(),row.rank(),now,e.teamId());
        }
        db.update("update event_state set published_at=? where id=1",now);
        db.update("insert into bulletin(title,body,posted_at,category) values(?,?,?,?)","Final results published",
            "See the final leaderboard. Checked-in contributors can collect their individual certificates.",now,"Results");
        return check.eligible();
    }
}
