package college.invictus.web;

import college.invictus.data.EventStore;
import java.time.Clock;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Ui.*;

@RestController
public class OverviewController {
    private final EventStore store;
    private final Clock clock;
    public OverviewController(EventStore store, Clock clock) { this.store=store; this.clock=clock; }

    @GetMapping(value="/", produces="text/html") public String overview() {
        var e=store.event();
        var c=store.counts();
        String status=e.published()!=null?"Results published":clock.instant().isBefore(e.deadline())?"Build sprint live":"Judging in progress";
        String hero="<section class='hero'><div class='hero-copy'><span class='live'><i></i>"+status+"</span><h2>Invictus <em>Hackathon</em></h2><div class='hero-meta'><span>"+icon("calendar")+date(e.opens(),"dd MMM")+" — "+date(e.deadline(),"dd MMM yyyy")+"</span><span>"+icon("pin")+"Innovation Lab, Hall B</span></div></div><div class='hero-art' aria-hidden='true'><div class='track'></div><b class='spark one'>✦</b><b class='spark two'>✦</b><div class='checker'></div></div></section>";
        String stats="<div class='stats'>"+stat("teams","lilac",c.participants(),"Participants")+stat("flag","peach",c.teams(),"Teams formed")+stat("pass","mint",c.checked(),"Checked in")+stat("projects","butter",c.projects(),"Projects submitted")+"</div>";
        String panels="<div class='columns'><section class='panel'><div class='panel-head'><h2>Event schedule</h2><a href='/schedule'>Full schedule "+icon("arrow")+"</a></div>"+timeline(e,clock.instant())+"</section><section class='panel'><div class='panel-head'><h2>Announcements</h2><a href='/announcements'>View all "+icon("arrow")+"</a></div>"+notices(store.bulletins().stream().limit(2).toList())+"</section></div>";
        return page("Overview","Event overview","Your hackathon at a glance.",hero+stats+panels);
    }
    @GetMapping(value="/schedule",produces="text/html") public String schedule() {
        return page("Schedule","Event schedule","All event times are in India Standard Time (UTC+05:30).","<section class='panel'>"+timeline(store.event(),clock.instant())+"</section>");
    }
    @GetMapping(value="/announcements",produces="text/html") public String announcements() {
        return page("Announcements","Announcements","Updates from the organising desk.","<section class='panel'>"+notices(store.bulletins())+"</section>");
    }
    private String page(String active,String title,String sub,String body) {
        return layout(active,title,sub,body,publicNav(active),icon("user")+"<div><strong>Guest access</strong><small>Public workspace</small></div>","<span class='topaction'>Event workspace</span>");
    }
}
