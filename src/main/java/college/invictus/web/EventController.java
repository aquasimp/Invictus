package college.invictus.web;

import college.invictus.data.EventStore;
import college.invictus.domain.*;
import college.invictus.service.CompetitionService;
import java.time.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Ui.*;
import static college.invictus.web.Workspace.*;

@RestController
public class EventController {
    private final Workspace ws;
    private final EventStore events;
    private final CompetitionService service;
    private final Clock clock;
    public EventController(Workspace ws,EventStore events,CompetitionService service,Clock clock) {
        this.ws=ws; this.events=events; this.service=service; this.clock=clock;
    }
    @GetMapping(value="/organiser/event",produces="text/html") public String editor() {
        ws.require(Organiser.class);
        var e=events.event();
        String content="<p>Published event. Changes are closed.</p>";
        if(e.published()==null) {
            String stamp=hidden("expected",e.deadline().toEpochMilli());
            content="<div class='columns'><section class='panel'><h2>Publish an announcement</h2>"+ws.form("/organiser/announce",input("Title","title","text","",100)+area("Message","body","",600),"Post announcement")+
                "</section><section class='panel'><h2>Submission deadline</h2><p>Current cutoff: "+date(e.deadline(),"dd MMM yyyy, HH:mm:ss")+" IST. The old and new cutoff and your reason are published to the event feed.</p>"+
                ws.form("/organiser/deadline",stamp+input("New cutoff · IST","when","datetime-local",date(e.deadline(),"yyyy-MM-dd'T'HH:mm"),20)+input("Reason for change","reason","text","",280),"Change deadline")+
                "<details><summary>Close submissions now</summary>"+ws.form("/organiser/close",stamp+input("Reason for closing","reason","text","",280),"Close submissions now")+"</details></section></div>";
        }
        return ws.page("Organiser desk","Event operations","Communicate changes to all participants.",content+"<div class='section-head'><h2>Event feed</h2></div><section class='panel'>"+notices(events.bulletins())+"</section>");
    }
    @PostMapping("/organiser/announce") public ResponseEntity<Void> announce(@RequestParam String title,@RequestParam String body) {
        service.announce(ws.require(Organiser.class),title,body); ws.flash("Announcement published."); return go("/organiser/event");
    }
    @PostMapping("/organiser/deadline") public ResponseEntity<Void> deadline(@RequestParam long expected,@RequestParam String when,@RequestParam String reason) {
        var actor=ws.require(Organiser.class);
        try { service.deadline(actor,expected,LocalDateTime.parse(when).atZone(ZONE).toInstant(),reason); }
        catch(java.time.format.DateTimeParseException ex) { throw new EventRuleException("Enter a valid local cutoff date and time."); }
        ws.flash("Deadline changed and recorded in the feed."); return go("/organiser/event");
    }
    @PostMapping("/organiser/close") public ResponseEntity<Void> close(@RequestParam long expected,@RequestParam String reason) {
        service.deadline(ws.require(Organiser.class),expected,clock.instant(),reason); ws.flash("Submissions closed."); return go("/organiser/event");
    }
}
