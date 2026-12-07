package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import java.time.Clock;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Ui.*;
import static college.invictus.web.Workspace.*;

@RestController
public class ProjectsController {
    private final Workspace ws;
    private final ProjectStore projects;
    private final Directory people;
    private final EventStore events;
    private final CompetitionService service;
    private final RankingPolicy ranking;
    private final Clock clock;
    public ProjectsController(Workspace ws,ProjectStore projects,Directory people,EventStore events,CompetitionService service,RankingPolicy ranking,Clock clock) {
        this.ws=ws; this.projects=projects; this.people=people; this.events=events; this.service=service; this.ranking=ranking; this.clock=clock;
    }
    @GetMapping(value="/projects",produces="text/html") public String gallery() {
        StringBuilder cards=new StringBuilder("<div class='grid'>");
        for(var p:projects.current()) cards.append("<section class='card'><span class='pill'>").append(esc(p.team())).append("</span><h3>").append(esc(p.title())).append("</h3><p>").append(esc(p.pitch())).append("</p><a class='textlink' rel='noreferrer' href='").append(esc(p.link())).append("'>Project link ").append(icon("up")).append("</a><small class='receipt'>").append(p.receipt()).append(" · ").append(date(p.received(),"dd MMM, HH:mm")).append(" IST</small></section>");
        if(projects.current().isEmpty()) cards.append("<p class='empty'>Submitted projects will appear here.</p>");
        return ws.page("Projects","Project gallery","The latest submitted revision from each team.",cards.append("</div>").toString());
    }
    @GetMapping(value="/submission",produces="text/html") public String submission() {
        var actor=ws.require(Participant.class);
        Long team=people.member(actor.id()).teamId();
        if(team==null) throw new EventRuleException("Join a team to open a team submission.");
        var history=projects.history(team);
        var latest=history.isEmpty()?null:history.getFirst();
        var event=events.event();
        String form="<p>Submissions are closed.</p>";
        if(event.published()==null && clock.instant().isBefore(event.deadline())) {
            form="<p>Your first receipt fixes the team roster. A new revision requires a fresh review from every judge.</p>"+ws.form("/submission",
                hidden("expected",latest==null?0:latest.revision())+input("Project title","title","text",latest==null?"":latest.title(),100)+
                area("Project pitch","pitch",latest==null?"":latest.pitch(),1000)+input("Project URL (HTTPS)","link","url",latest==null?"":latest.link(),600),"Submit revision");
        }
        StringBuilder receipts=new StringBuilder("<section class='panel'><h2>Submission receipts</h2>");
        if(history.isEmpty()) receipts.append("<p>Your first submission creates a timestamped receipt.</p>");
        for(var p:history) {
            receipts.append("<article class='notice'><span class='pill'>").append(p.receipt()).append("</span><h3>").append(esc(p.title())).append("</h3><p>").append(esc(p.pitch())).append("</p><a class='textlink' href='").append(esc(p.link())).append("'>Submitted link ↗</a><small>").append(esc(p.author())).append(" · ").append(date(p.received(),"dd MMM yyyy, HH:mm:ss.SSS")).append(" IST</small></article>");
        }
        if(event.published()!=null && latest!=null) {
            receipts.append("<h2>Panel feedback</h2>");
            for(var r:projects.reviews(latest.id())) receipts.append("<article class='notice'><strong>").append(r.score().weighted()).append(" / 100</strong><p>").append(esc(r.score().feedback())).append("</p></article>");
        }
        return ws.page("Projects","Team submission","Deadline "+date(event.deadline(),"dd MMM yyyy, HH:mm:ss")+" IST · "+people.team(team).name(),
            "<div class='columns'><section class='panel'><h2>Project details</h2>"+form+"</section>"+receipts+"</section></div>");
    }
    @PostMapping("/submission") public ResponseEntity<Void> submit(@RequestParam int expected,@RequestParam String title,@RequestParam String pitch,@RequestParam String link) {
        var p=service.submit(ws.require(Participant.class),expected,title,pitch,link);
        ws.flash("Submission received. Receipt "+p.receipt()+"."); return go("/submission");
    }
    @GetMapping(value="/judge",produces="text/html") public String queue() {
        var judge=ws.require(Judge.class);
        StringBuilder rows=new StringBuilder("<section class='panel'><h2>Assigned projects</h2>");
        var current=projects.current();
        int complete=0;
        for(var p:current) {
            boolean done=projects.reviews(p.id()).stream().anyMatch(r->r.judgeId()==judge.id());
            if(done) complete++;
            rows.append("<a class='rowlink' href='/judge/project/").append(p.id()).append("'><div><strong>").append(esc(p.title())).append("</strong><small>").append(esc(p.team())).append(" · ").append(p.receipt()).append("</small></div><span class='pill'>").append(done?"Scored":"To review").append("</span></a>");
        }
        if(current.isEmpty()) rows.append("<p>No projects submitted yet.</p>");
        return ws.page(judge.deskLabel(),"Judge queue",complete+" of "+current.size()+" current projects scored by you.",rows.append("</section>").toString());
    }
    @GetMapping(value="/judge/project/{id}",produces="text/html") public String scorePage(@PathVariable long id) {
        var judge=ws.require(Judge.class); var p=projects.project(id);
        Scorecard previous=projects.reviews(id).stream().filter(r->r.judgeId()==judge.id()).map(ProjectStore.Review::score).findFirst().orElse(null);
        String details="<section class='panel'><span class='pill'>"+p.receipt()+"</span><h2>"+esc(p.title())+"</h2><p>"+esc(p.pitch())+"</p><a class='btn secondary' rel='noreferrer' href='"+esc(p.link())+"'>Open project "+icon("up")+"</a><div class='section-space'><h3>Rubric anchors</h3><p>Impact measures the value to intended users. Execution measures how well the prototype works. Originality measures the distinctiveness of the approach.</p><p>0 = no evidence · 5 = partial demonstration · 10 = convincingly demonstrated.</p></div></section>";
        boolean editable=events.event().published()==null && projects.history(p.teamId()).getFirst().id()==id;
        String form=editable?ws.form("/judge/project/"+id,scale("Impact · 40%","impact",previous==null?null:previous.impact())+
            scale("Execution · 40%","execution",previous==null?null:previous.execution())+
            scale("Originality · 20%","originality",previous==null?null:previous.originality())+
            area("Evidence and feedback","feedback",previous==null?"":previous.feedback(),600),"Save scorecard"):
            "<p>Scoring is closed for this revision.</p>"+(previous==null?"":"<p>Your score: "+previous.weighted()+" / 100</p><p>"+esc(previous.feedback())+"</p>");
        return ws.page("Judge queue","Review project",p.team()+" · Revision "+p.revision(),"<div class='columns'>"+details+"<section class='panel'><h2>Your scorecard</h2>"+form+"</section></div>");
    }
    private String scale(String label,String name,Integer value) {
        return "<label class='field'>"+label+"<input required type='number' min='0' max='10' step='1' name='"+name+"' value='"+(value==null?"":value)+"'></label>";
    }
    @PostMapping("/judge/project/{id}") public ResponseEntity<Void> score(@PathVariable long id,@RequestParam int impact,@RequestParam int execution,@RequestParam int originality,@RequestParam String feedback) {
        service.review(ws.require(Judge.class),id,new Scorecard(impact,execution,originality,feedback)); ws.flash("Scorecard saved for this revision."); return go("/judge");
    }
    @GetMapping(value="/leaderboard",produces="text/html") public String board() {
        boolean published=events.event().published()!=null;
        StringBuilder rows=new StringBuilder("<section class='panel'><div class='panel-head'><h2>Team standings</h2><span class='pill'>"+(published?"Final results":"Provisional")+"</span></div><div class='tablewrap'><table><thead><tr><th>Rank</th><th>Team & project</th><th>Score / 100</th><th>Reviews</th></tr></thead><tbody>");
        var ranked=ranking.rank(projects.entries());
        int panel=people.judgeCount();
        for(var row:ranked) {
            var e=row.entry();
            rows.append("<tr><td class='rank'>").append(row.rank()==0?"—":row.rank()).append("</td><td><strong>").append(esc(e.team())).append("</strong><small>").append(esc(e.title())).append("</small></td><td>").append(row.rank()==0?"Pending":String.format(Locale.ROOT,"%.2f",e.displayMean())).append("</td><td>").append(e.reviews().size()).append(" / ").append(panel).append("</td></tr>");
        }
        rows.append("</tbody></table></div>");
        if(ranked.isEmpty()) rows.append("<p>Standings will appear after the first submission.</p>");
        rows.append("<p>Equal weighted means are resolved by impact, then execution. Fully equal projects share a place.</p></section>");
        if(!published) rows.append("<script defer src='/live.js'></script>");
        return ws.page("Leaderboard",published?"Final results":"Live leaderboard",published?"Judging is complete. These results are final.":"Current revisions only. Standings refresh every 30 seconds.",rows.toString());
    }
}
