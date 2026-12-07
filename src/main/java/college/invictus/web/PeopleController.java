package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.export.*;
import college.invictus.service.PeopleService;
import java.time.Clock;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Ui.*;
import static college.invictus.web.Workspace.*;

@RestController
public class PeopleController {
    private final Workspace ws;
    private final Directory directory;
    private final PeopleService service;
    private final EventStore store;
    private final RosterCsv csv;
    private final Clock clock;
    public PeopleController(Workspace ws,Directory directory,PeopleService service,EventStore store,RosterCsv csv,Clock clock) {
        this.ws=ws; this.directory=directory; this.service=service; this.store=store; this.csv=csv; this.clock=clock;
    }
    private boolean open() { var e=store.event(); return e.published()==null && clock.instant().isBefore(e.deadline()); }

    @GetMapping(value="/participant",produces="text/html") public String participant() {
        var person=ws.require(Participant.class);
        var member=directory.member(person.id());
        String team=member.team()==null?"Find a team":esc(member.team());
        String teamActions="<a class='btn secondary' href='/teams'>Open team directory</a>";
        if(member.teamId()!=null) teamActions+=" <a class='btn' href='/submission'>Team submission "+icon("arrow")+"</a>";
        String profile=open()?ws.form("/participant/profile",input("Skills","skills","text",member.skills(),160),"Save skills"):"<p>"+esc(member.skills())+"</p>";
        String body="<div class='columns'><div class='stack'><section class='panel'><div class='overline'>My team</div><h2>"+team+"</h2><p>"+(member.team()==null?"Join an open team or start one with your own track.":"Your team shares one project and revision history.")+"</p><div class='actions'>"+teamActions+"</div></section><section class='panel'><h2>My skill profile</h2>"+profile+"</section><section class='panel'><h2>My certificate</h2><p>Available after final results for checked-in project contributors.</p><a class='textlink' href='/certificates'>Open certificates →</a></section></div>"+
            "<section class='panel'><div class='overline'>Event admission</div><h2>Participant pass</h2><p>Show this code to the check-in desk.</p><img class='passqr' src='/participant/pass.png' alt='QR code for your check-in reference'><h3 class='mono'>"+esc(member.pass())+"</h3><p>"+esc(person.name())+" · "+(member.checked()==null?"Awaiting check-in":"Checked in")+"</p></section></div>";
        return ws.page(person.deskLabel(),"My workspace","Your team, check-in pass and project.",body);
    }
    @GetMapping(value="/participant/pass.png",produces="image/png") public byte[] pass() {
        return PassQr.png(directory.member(ws.require(Participant.class).id()).pass());
    }
    @PostMapping("/participant/profile") public ResponseEntity<Void> profile(@RequestParam String skills) {
        service.profile(ws.require(Participant.class),skills); ws.flash("Skill profile updated."); return go("/participant");
    }
    @GetMapping(value="/teams",produces="text/html") public String teams() {
        var actor=ws.viewer();
        var own=actor instanceof Participant ? directory.member(actor.id()):null;
        boolean open=open();
        StringBuilder body=new StringBuilder("<div class='grid'>");
        for(var t:directory.teams()) {
            boolean mine=own!=null && Long.valueOf(t.id()).equals(own.teamId());
            body.append("<section class='card'><span class='pill'>").append(esc(t.track())).append("</span><h3>").append(esc(t.name())).append("</h3><p>").append(esc(t.wanted())).append("</p><small>")
                .append(t.members()).append(" / 4 members · ").append(t.submitted()?"Roster fixed":t.places()+" open places").append("</small>");
            if(mine) {
                body.append("<p><b>Your team</b></p><a class='textlink' href='/submission'>Team submission →</a>");
                if(!t.submitted() && open) body.append(ws.form("/teams/leave","","Leave team"));
            } else if(own!=null && own.teamId()==null && open && t.places()>0 && !t.submitted()) {
                body.append(ws.form("/teams/join",hidden("team",t.id()),"Join "+t.name()));
            }
            body.append("</section>");
        }
        body.append("</div>");
        if(directory.teams().isEmpty()) body.append("<p class='empty'>The first team can be created from a participant account.</p>");
        if(own!=null && own.teamId()==null && open) body.append("<section class='panel section-space'><h2>Create a team</h2>").append(ws.form("/teams/create",
            input("Team name","name","text","",60)+input("Track","track","text","",60)+input("Skills wanted","wanted","text","",180),"Create team")).append("</section>");
        if(actor!=null) {
            var solo=directory.roster().stream().filter(m->m.teamId()==null).toList();
            body.append("<div class='section-head'><h2>Looking for a team</h2></div><div class='grid'>");
            for(var m:solo) body.append("<div class='card'><strong>").append(esc(m.name())).append("</strong><p>").append(esc(m.skills())).append("</p></div>");
            body.append(solo.isEmpty()?"<p class='empty'>Everyone has a team.</p></div>":"</div>");
        } else body.append("<p><a class='textlink' href='/register'>Register to join a team →</a></p>");
        return ws.page("Teams","Team directory","Find teammates by track and skills. Each team has up to four members.",body.toString());
    }
    @PostMapping("/teams/create") public ResponseEntity<Void> create(@RequestParam String name,@RequestParam String track,@RequestParam String wanted) {
        service.formTeam(ws.require(Participant.class),name,track,wanted); ws.flash("Team created."); return go("/teams");
    }
    @PostMapping("/teams/join") public ResponseEntity<Void> join(@RequestParam long team) {
        service.join(ws.require(Participant.class),team); ws.flash("You joined the team."); return go("/teams");
    }
    @PostMapping("/teams/leave") public ResponseEntity<Void> leave() {
        service.leave(ws.require(Participant.class)); ws.flash("You left the team."); return go("/teams");
    }
    @GetMapping(value="/organiser",produces="text/html") public String organiser() {
        var actor=ws.require(Organiser.class);
        var counts=store.counts();
        String rosters="<section class='panel'><div class='panel-head'><h2>Attendance roster</h2><a href='/organiser/roster.csv'>Export CSV "+icon("up")+"</a></div>"+rosterTable(directory.roster())+"</section>";
        String manage="<section class='panel'><h2>Event operations</h2><a class='rowlink' href='/organiser/event'>Announcements & deadline "+icon("arrow")+"</a><a class='rowlink' href='/organiser/results'>Review coverage & publication "+icon("arrow")+"</a><a class='rowlink' href='/certificates'>Certificate register "+icon("arrow")+"</a></section>";
        String judgeForm=store.event().published()==null?"<section class='panel'><h2>Add a judge</h2><p>Every panel member scores every submitted project.</p>"+ws.form("/organiser/judges",AccountController.accountFields(),"Create judge account")+"</section>":"";
        return ws.page(actor.deskLabel(),"Organiser desk",counts.checked()+" of "+counts.participants()+" participants checked in.",
            "<div class='columns'><div class='stack'><section class='panel'><h2>Check in a participant</h2><p>Scan a pass with a keyboard scanner or enter the reference.</p>"+ws.form("/organiser/check-in",input("Pass reference","code","text","",20),"Check in")+"</section>"+manage+"</div>"+judgeForm+"</div><div class='section-space'>"+rosters+"</div>");
    }
    private String rosterTable(List<Directory.Member> members) {
        StringBuilder rows=new StringBuilder("<div class='tablewrap'><table><thead><tr><th>Participant</th><th>Team</th><th>Attendance</th><th>Pass reference</th></tr></thead><tbody>");
        for(var m:members) rows.append("<tr><td>").append(esc(m.name())).append("</td><td>").append(m.team()==null?"Solo":esc(m.team())).append("</td><td>").append(m.checked()==null?"Expected":"Checked in").append("</td><td class='mono'>").append(esc(m.pass())).append("</td></tr>");
        return rows.append("</tbody></table></div>").toString();
    }
    @PostMapping("/organiser/check-in") public ResponseEntity<Void> checkIn(@RequestParam String code) {
        boolean first=service.checkIn(ws.require(Organiser.class),code);
        ws.flash(first?"Participant checked in.":"Already checked in. The original time was retained."); return go("/organiser");
    }
    @PostMapping("/organiser/judges") public ResponseEntity<Void> judge(@RequestParam String name,@RequestParam String email,@RequestParam String password) {
        service.addJudge(ws.require(Organiser.class),name,email,password); ws.flash("Judge added to the common panel."); return go("/organiser");
    }
    @GetMapping("/organiser/roster.csv") public ResponseEntity<String> csv() {
        ws.require(Organiser.class);
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=Invictus-attendance.csv")
            .header("Content-Type","text/csv; charset=utf-8").body(csv.export());
    }
}
