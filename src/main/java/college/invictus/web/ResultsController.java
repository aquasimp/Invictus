package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.export.*;
import college.invictus.service.PublicationService;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static college.invictus.web.Ui.*;
import static college.invictus.web.Workspace.*;

@RestController
public class ResultsController {
    private final Workspace ws;
    private final PublicationService publication;
    private final CertificateStore certs;
    private final EventStore events;
    private final CertificatePdf pdf;
    private final CertificateEmail email;
    public ResultsController(Workspace ws,PublicationService publication,CertificateStore certs,EventStore events,CertificatePdf pdf,CertificateEmail email) {
        this.ws=ws; this.publication=publication; this.certs=certs; this.events=events; this.pdf=pdf; this.email=email;
    }
    @GetMapping(value="/organiser/results",produces="text/html") public String readiness() {
        ws.require(Organiser.class);
        var state=publication.readiness();
        StringBuilder checks=new StringBuilder("<section class='panel'><h2>Publication checks</h2>");
        if(events.event().published()!=null) checks.append("<p>Results are published and locked.</p><a class='btn' href='/certificates'>Certificate register</a>");
        else {
            for(String b:state.blockers()) checks.append("<p>").append(esc(b)).append("</p>");
            checks.append("<p><b>").append(state.eligible()).append("</b> checked-in contributors qualify for certificates.</p>");
            if(!state.absent().isEmpty()) checks.append("<p>Missing check-ins on submitted teams: ").append(esc(String.join(", ",state.absent()))).append(".</p>");
            if(state.ready()) checks.append(ws.form("/organiser/publish","<label><input type='checkbox' required name='confirm' value='yes'> I reviewed eligibility and understand that publication locks this event.</label>","Publish final results"));
            else checks.append("<div class='actions'><a class='btn secondary' href='/organiser/event'>Manage cutoff</a><a class='btn secondary' href='/organiser'>Check-in desk</a></div>");
        }
        StringBuilder coverage=new StringBuilder("<section class='panel'><h2>Panel coverage</h2>");
        for(var row:state.standings()) {
            var e=row.entry();
            var scores=e.reviews().stream().mapToInt(Scorecard::weighted).summaryStatistics();
            boolean split=scores.getCount()>1 && scores.getMax()-scores.getMin()>=20;
            coverage.append("<article class='notice'><strong>").append(esc(e.team())).append("</strong><small>").append(e.reviews().size()).append(" / ").append(state.judges()).append(" reviews").append(split?" · 20+ point spread: discuss rubric evidence before publication.":"").append("</small></article>");
        }
        return ws.page("Organiser desk","Results & publication","Finalise once every project has been reviewed by the same panel.","<div class='columns'>"+checks+"</section>"+coverage+"</section></div>");
    }
    @PostMapping("/organiser/publish") public ResponseEntity<Void> publish(@RequestParam(defaultValue="") String confirm) {
        var organiser=ws.require(Organiser.class);
        if(!"yes".equals(confirm)) throw new EventRuleException("Confirm that attendance and review coverage are final.");
        int issued=publication.publish(organiser); ws.flash("Final results published. "+issued+" individual certificates issued."); return go("/certificates");
    }
    @GetMapping(value="/certificates",produces="text/html") public String certificates() {
        Account actor=ws.viewer();
        String verify="<section class='panel'><h2>Verify a certificate</h2><p>Enter the reference printed on an Invictus certificate.</p><form class='form' method='get' action='/verify'>"+
            input("Certificate reference","code","text","",40)+"<button>Verify certificate</button></form></section>";
        StringBuilder owned=new StringBuilder();
        if(actor instanceof Organiser) {
            var list=certs.all();
            owned.append("<section class='panel'><div class='panel-head'><h2>Issued certificates</h2><span class='pill'>").append(list.size()).append(" issued</span></div>");
            if(list.isEmpty()) owned.append("<p>Publication creates the individual records.</p><a class='textlink' href='/organiser/results'>Review publication checks →</a>");
            else {
                owned.append("<p><a class='btn secondary' href='/organiser/certificates.zip'>Download all PDFs</a></p>");
                for(var c:list) owned.append(credential(c,true));
            }
            owned.append("</section>");
        } else if(actor instanceof Participant) {
            owned.append("<section class='panel'><h2>My certificate</h2>");
            owned.append(certs.forPerson(actor.id()).map(c->credential(c,false)).orElse(events.event().published()==null?
                "<p>Your certificate will appear after results are published if you checked in and your team submitted a project.</p>":
                "<p>No certificate was issued to this account. Contact the event desk about your attendance and team submission.</p>")).append("</section>");
        }
        return ws.page("Certificates","Certificates","Collect and verify individual event credentials.","<div class='columns'>"+verify+owned+"</div>");
    }
    private String credential(CertificateStore.Credential c,boolean organiser) {
        String base="/certificates/"+esc(c.code());
        return "<article class='notice'><strong>"+esc(c.holder())+"</strong><small>"+esc(c.team())+" · Rank #"+c.rank()+"</small><div class='actions'><a class='textlink' href='"+base+".pdf'>Download PDF</a><a class='textlink' href='/verify?code="+esc(c.code())+"'>Verify</a>"+
            (organiser?"<a class='textlink' href='"+base+".eml'>Email draft</a>":"")+"</div></article>";
    }
    @GetMapping(value="/verify",produces="text/html") public ResponseEntity<String> verify(@RequestParam String code) {
        var result=certs.byCode(code);
        String body=result.map(c->"<span class='pill'>Verified</span><h2>"+esc(c.holder())+"</h2><p>"+esc(c.team())+" · "+esc(c.project())+"</p><p>Final rank #"+c.rank()+" · Issued "+date(c.issued(),"dd MMM yyyy")+"</p><small class='mono'>"+esc(c.code())+"</small>").orElse("<h2>No matching certificate</h2><p>Check the reference on the PDF and enter it again.</p>");
        return ResponseEntity.status(result.isPresent()?200:404).header("Content-Type","text/html;charset=UTF-8").body(ws.page("Certificates","Certificate verification","Invictus public credential register.","<section class='panel narrow'>"+body+"<p><a class='textlink' href='/certificates'>Verify another certificate →</a></p></section>"));
    }
    private CertificateStore.Credential accessible(String code) {
        var actor=ws.require(Account.class);
        var c=certs.byCode(code).orElseThrow(()->new EventRuleException("Certificate not found."));
        if(!(actor instanceof Organiser) && c.person()!=actor.id()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"This PDF belongs to another participant.");
        return c;
    }
    @GetMapping("/certificates/{code}.pdf") public ResponseEntity<byte[]> download(@PathVariable String code) {
        var c=accessible(code); return attachment("application/pdf","Invictus-"+c.code()+".pdf",pdf.render(c));
    }
    @GetMapping("/certificates/{code}.eml") public ResponseEntity<byte[]> mail(@PathVariable String code) {
        ws.require(Organiser.class);
        return attachment("message/rfc822","Invictus-"+code+".eml",email.draft(accessible(code)));
    }
    @GetMapping("/organiser/certificates.zip") public ResponseEntity<byte[]> bulk() throws IOException {
        ws.require(Organiser.class);
        var bytes=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(bytes)) {
            for(var c:certs.all()) {
                zip.putNextEntry(new ZipEntry("Invictus-"+c.code()+".pdf"));
                zip.write(pdf.render(c)); zip.closeEntry();
            }
        }
        return attachment("application/zip","Invictus-certificates.zip",bytes.toByteArray());
    }
    private ResponseEntity<byte[]> attachment(String type,String name,byte[] bytes) {
        return ResponseEntity.ok().header("Content-Type",type).header("Content-Disposition","attachment; filename=\""+name+"\"").body(bytes);
    }
}
