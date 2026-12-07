package college.invictus.web;

import college.invictus.data.Directory;
import college.invictus.domain.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.server.ResponseStatusException;
import static college.invictus.web.Ui.*;

/** Request-local access to the signed-in identity and common page chrome. */
@Component @RequestScope
public class Workspace {
    private final HttpServletRequest request;
    private final Directory directory;
    public Workspace(HttpServletRequest request, Directory directory) { this.request=request; this.directory=directory; }
    public Account viewer() {
        var session=request.getSession(false);
        if(session==null || !(session.getAttribute("identity") instanceof Long id)) return null;
        return directory.byId(id).orElse(null);
    }
    public <T extends Account> T require(Class<T> type) {
        Account actor=viewer();
        if(!type.isInstance(actor)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Sign in with the appropriate role.");
        return type.cast(actor);
    }
    public void signIn(Account account) {
        request.getSession().invalidate();
        request.getSession(true).setAttribute("identity",account.id());
    }
    public void signOut() { request.getSession().invalidate(); }
    public String token() {
        var session=request.getSession();
        if(session.getAttribute("token")==null) session.setAttribute("token",UUID.randomUUID().toString());
        return session.getAttribute("token").toString();
    }
    public String form(String path,String fields,String submit) {
        return "<form method='post' class='form' action='"+esc(path)+"'><input type='hidden' name='_csrf' value='"+token()+"'>"+fields+"<button type='submit'>"+esc(submit)+"</button></form>";
    }
    public String page(String active,String title,String sub,String body) {
        var actor=viewer();
        String identity=icon("user")+"<div><strong>"+esc(actor==null?"Guest access":actor.name())+"</strong><small>"+(actor==null?"Public workspace":actor.roleLabel())+"</small></div>";
        String navigation=publicNav(active);
        if(actor!=null) navigation+="<div class='navlabel'>My account</div>"+nav(actor.deskPath(),"settings",actor.deskLabel(),active);
        String outside=actor==null?"<a class='btn secondary' href='/login'>Sign in "+icon("arrow")+"</a>":form("/logout","","Sign out");
        var session=request.getSession(false);
        if(session!=null && session.getAttribute("flash") instanceof String message){
            body="<div role='status' class='flash'>"+esc(message)+"</div>"+body;
            session.removeAttribute("flash");
        }
        return layout(active,title,sub,body,navigation,identity,outside);
    }
    public void flash(String message) { request.getSession().setAttribute("flash",message); }
    public static String input(String label,String name,String type,String value,int max) {
        return "<label class='field'>"+esc(label)+"<input required type='"+type+"' name='"+name+"' maxlength='"+max+"' value='"+esc(value)+"'></label>";
    }
    public static String area(String label,String name,String value,int max) {
        return "<label class='field'>"+esc(label)+"<textarea required name='"+name+"' maxlength='"+max+"'>"+esc(value)+"</textarea></label>";
    }
    public static String hidden(String name,Object value) {
        return "<input type='hidden' name='"+name+"' value='"+esc(value)+"'>";
    }
    public static org.springframework.http.ResponseEntity<Void> go(String path) {
        return org.springframework.http.ResponseEntity.status(303).location(java.net.URI.create(path)).build();
    }
}
