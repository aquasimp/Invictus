package college.invictus.web;

import college.invictus.data.*;
import college.invictus.domain.*;
import college.invictus.export.*;
import college.invictus.service.PublicationService;
import java.io.*;
import java.util.zip.*;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class ResultsController {
  private final Workspace ws;
  private final PublicationService publication;
  private final CertificateStore certs;
  private final EventStore events;
  private final CampusEventStore campusEvents;
  private final CertificatePdf pdf;
  private final CertificateEmail email;

  public ResultsController(
      Workspace ws,
      PublicationService publication,
      CertificateStore certs,
      EventStore events,
      CampusEventStore campusEvents,
      CertificatePdf pdf,
      CertificateEmail email) {
    this.ws = ws;
    this.publication = publication;
    this.certs = certs;
    this.events = events;
    this.campusEvents = campusEvents;
    this.pdf = pdf;
    this.email = email;
  }

  @GetMapping("/organiser/results")
  public ModelAndView readiness() {
    ws.require(Organiser.class);
    return ws.page(
            "results",
            "Results gate",
            "Results & publication",
            "Review attendance and panel coverage before issuing certificates.")
        .addObject("published", events.event().published() != null)
        .addObject("state", publication.readiness());
  }

  @PostMapping("/organiser/publish")
  public ResponseEntity<Void> publish(@RequestParam(defaultValue = "") String confirm) {
    var organiser = ws.require(Organiser.class);
    if (!"yes".equals(confirm))
      throw new EventRuleException("Confirm that attendance and review coverage are final.");
    int issued = publication.publish(organiser);
    ws.flash("Final results published. " + issued + " individual certificates issued.");
    return Workspace.go("/certificates");
  }

  @GetMapping("/certificates")
  public ModelAndView certificates() {
    var actor = ws.viewer();
    var page =
        ws.page(
                "certificates",
                "Certificates",
                "Certificates",
                "Collect and verify individual event credentials.")
            .addObject("published", events.event().published() != null);
    if (actor instanceof Organiser) page.addObject("issued", certs.all());
    if (actor instanceof Participant) {
      page.addObject("personal", certs.forPerson(actor.id()).orElse(null));
      page.addObject("campusPersonal", certs.campusForPerson(actor.id()));
    }
    return page;
  }

  @GetMapping("/verify")
  public ModelAndView verify(@RequestParam(defaultValue = "") String code) {
    var found = certs.byCode(code);
    var page =
        ws.page(
                "verify",
                "Certificates",
                "Certificate verification",
                "Invictus public credential register.")
            .addObject("credential", found.orElse(null));
    if (found.isEmpty()) page.setStatus(HttpStatus.NOT_FOUND);
    return page;
  }

  private CertificateStore.Credential accessible(String code) {
    var actor = ws.require(Account.class);
    var c = certs.byCode(code).orElseThrow(() -> new EventRuleException("Certificate not found."));
    if (actor instanceof Admin) return c;
    if (c.isCampus()) {
      boolean isOwner = actor instanceof Organiser org && campusEvents.isActivityOwnedBy(c.activityId(), org.id());
      if (!isOwner && c.person() != actor.id()) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This PDF belongs to another participant.");
      }
      return c;
    }
    if (!(actor instanceof Organiser) && c.person() != actor.id()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This PDF belongs to another participant.");
    }
    return c;
  }

  @GetMapping("/certificates/{code}.pdf")
  public ResponseEntity<byte[]> download(@PathVariable String code) {
    var c = accessible(code);
    return attachment("application/pdf", "Invictus-" + c.code() + ".pdf", pdf.render(c));
  }

  @GetMapping("/certificates/{code}.eml")
  public ResponseEntity<byte[]> mail(@PathVariable String code) {
    var actor = ws.require(Organiser.class);
    var c = accessible(code);
    if (c.isCampus() && !(actor instanceof Admin) && !campusEvents.isActivityOwnedBy(c.activityId(), actor.id())) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Certificate unavailable.");
    }
    return attachment("message/rfc822", "Invictus-" + c.code() + ".eml", email.draft(c));
  }

  @GetMapping("/organiser/certificates.zip")
  public ResponseEntity<byte[]> bulk() throws IOException {
    ws.require(Organiser.class);
    var bytes = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(bytes)) {
      for (var c : certs.all()) {
        zip.putNextEntry(new ZipEntry("Invictus-" + c.code() + ".pdf"));
        zip.write(pdf.render(c));
        zip.closeEntry();
      }
    }
    return attachment("application/zip", "Invictus-certificates.zip", bytes.toByteArray());
  }

  private ResponseEntity<byte[]> attachment(String type, String name, byte[] bytes) {
    return ResponseEntity.ok()
        .header("Content-Type", type)
        .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
        .body(bytes);
  }
}
