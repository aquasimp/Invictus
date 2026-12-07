package college.invictus.web;

import college.invictus.domain.EventRuleException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class RuleAdvice {
    private final Workspace workspace;
    public RuleAdvice(Workspace workspace) { this.workspace=workspace; }
    @ExceptionHandler(EventRuleException.class)
    public ResponseEntity<String> rule(EventRuleException error) { return explain(422,error.getMessage()); }
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<String> access(ResponseStatusException error) { return explain(error.getStatusCode().value(),error.getReason()); }
    private ResponseEntity<String> explain(int status,String reason) {
        var actor=workspace.viewer();
        String back=actor==null?"/login":actor.deskPath();
        String body="<section class='panel narrow'><p>"+Ui.esc(reason)+"</p><a class='btn secondary' href='"+back+"'>"+(actor==null?"Go to sign in":"Return to my workspace")+"</a></section>";
        return ResponseEntity.status(status).contentType(MediaType.TEXT_HTML).body(workspace.page("Event desk","Action needs attention","",body));
    }
}
