package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.domain.*;
import college.invictus.service.PeopleService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Workspace.*;

@RestController
public class AccountController {
    private final Workspace ws;
    private final PeopleService service;
    private final Directory people;
    private final boolean demo;
    public AccountController(Workspace ws,PeopleService service,Directory people,@Value("${invictus.demo}") boolean demo) {
        this.ws=ws; this.service=service; this.people=people; this.demo=demo;
    }
    @GetMapping(value="/login",produces="text/html") public String login() {
        String body="<div class='columns'><section class='panel'><h2>Account sign in</h2>"+ws.form("/login",
            input("Email","email","email","",180)+input("Password","password","password","",72),"Sign in")+
            "<p>New participant? <a class='textlink' href='/register'>Create an account →</a></p></section>";
        if(demo) {
            StringBuilder choices=new StringBuilder();
            String[][] roles={{"organiser","Organiser","Run check-in, manage deadlines and publish results."},
                {"participant","Participant","See your team, submit a project and collect your pass."},
                {"judge","Judge","Review current projects and record rubric scores."},{"judge2","Second judge","Complete the same panel as a second reviewer."}};
            for(String[] role:roles) choices.append("<div class='demo-row'><div><strong>").append(role[1]).append("</strong><small>").append(role[2]).append("</small></div>").append(ws.form("/demo",hidden("alias",role[0]),"Enter as "+role[1])).append("</div>");
            body+="<section class='panel'><h2>Demo access</h2><p>Choose a seeded role to explore the event.</p>"+choices+"</section>";
        }
        return ws.page("Sign in","Sign in to Invictus","Open your event workspace.",body+"</div>");
    }
    @GetMapping(value="/register",produces="text/html") public String registerPage() {
        return ws.page("Registration","Participant registration","Your account includes a check-in pass and access to open teams.",
            "<section class='panel narrow'><h2>Participant details</h2>"+ws.form("/register",accountFields()+input("Skills you can contribute","skills","text","",160),"Register participant")+"</section>");
    }
    static String accountFields() {
        return input("Display name","name","text","",80)+input("Email","email","email","",180)+input("Password (10 or more characters)","password","password","",72);
    }
    @PostMapping("/register") public ResponseEntity<Void> register(@RequestParam String name,@RequestParam String email,@RequestParam String password,@RequestParam String skills) {
        var account=service.register(name,email,password,skills);
        ws.signIn(account); ws.flash("Registration complete. Your check-in pass is ready."); return go(account.deskPath());
    }
    @PostMapping("/login") public ResponseEntity<Void> login(@RequestParam String email,@RequestParam String password) {
        var actor=service.signIn(email,password); ws.signIn(actor); return go(actor.deskPath());
    }
    @PostMapping("/demo") public ResponseEntity<Void> demo(@RequestParam String alias) {
        if(!demo || !java.util.Set.of("organiser","participant","judge","judge2").contains(alias))
            throw new EventRuleException("Demo access is unavailable.");
        var actor=people.byEmail(alias+"@invictus.test").orElseThrow(()->new EventRuleException("This demo identity is unavailable."));
        ws.signIn(actor); return go(actor.deskPath());
    }
    @PostMapping("/logout") public ResponseEntity<Void> logout() { ws.signOut(); return go("/"); }
}
