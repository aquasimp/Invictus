package college.invictus.export;

import college.invictus.data.CertificateStore.Credential;
import jakarta.activation.DataHandler;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Date;
import java.util.Properties;
import org.springframework.stereotype.Component;

/** An addressed, offline email draft that the organiser can open in a mail client. */
@Component
public class CertificateEmail {
  private final CertificatePdf pdf;
  private final Session session = Session.getInstance(new Properties());

  public CertificateEmail(CertificatePdf pdf) {
    this.pdf = pdf;
  }

  public byte[] draft(Credential credential) {
    try (var out = new ByteArrayOutputStream()) {
      var note = new MimeBodyPart();
      String summaryLine = credential.isCampus()
          ? "Activity: " + credential.project() + " (" + credential.awardTitle() + ")"
              + (credential.team().isBlank() ? "." : " with " + credential.team() + ".")
          : "Your team, " + credential.team() + ", placed #" + credential.rank()
              + " with " + credential.project()
              + (credential.awardTitle() == null || credential.awardTitle().isBlank()
                  ? "." : " (" + credential.awardTitle() + ").");
      note.setText(
          """
          Hello %s,

          Your certificate for %s is attached. %s
          Verification reference: %s

          Invictus organising desk
          """
              .formatted(
                  credential.holder(),
                  credential.eventTitle(),
                  summaryLine,
                  credential.code()),
          "UTF-8");
      var attachment = new MimeBodyPart();
      attachment.setDataHandler(
          new DataHandler(new ByteArrayDataSource(pdf.render(credential), "application/pdf")));
      attachment.setFileName("Invictus-certificate.pdf");
      var parts = new MimeMultipart("mixed");
      parts.addBodyPart(note);
      parts.addBodyPart(attachment);

      var message = new MimeMessage(session);
      message.setRecipient(
          Message.RecipientType.TO, new InternetAddress(credential.recipient(), true));
      message.setSubject("Your Invictus certificate", "UTF-8");
      message.setSentDate(Date.from(credential.issued()));
      message.setHeader("X-Unsent", "1");
      message.setContent(parts);
      message.writeTo(out);
      return out.toByteArray();
    } catch (MessagingException | IOException e) {
      throw new IllegalStateException("Could not prepare the certificate email", e);
    }
  }
}
