package college.invictus.export;

import college.invictus.data.CertificateStore.Credential;
import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.stereotype.Component;

/** Produces a portable MIME draft with its own PDF attachment for offline delivery. */
@Component
public class CertificateEmail {
    private final CertificatePdf pdf;
    public CertificateEmail(CertificatePdf pdf) { this.pdf=pdf; }
    public byte[] draft(Credential certificate) {
        String boundary="invictus_"+certificate.code();
        String message="Hello "+certificate.holder()+",\r\n\r\nYour Invictus certificate for "+certificate.project()+
            " is attached. Your team placed #"+certificate.rank()+".\r\nVerification reference: "+certificate.code()+"\r\n\r\nInvictus organising desk";
        var encoding=Base64.getMimeEncoder(76,new byte[]{13,10});
        var attachment=new DataHandler(new PdfAttachment(pdf.render(certificate)));
        try(var bytes=new ByteArrayOutputStream()) {
            attachment.writeTo(bytes);
            String mime="X-Unsent: 1\r\nTo: "+certificate.recipient()+"\r\nSubject: Your Invictus certificate\r\nMIME-Version: 1.0\r\n"+
                "Content-Type: multipart/mixed; boundary=\""+boundary+"\"\r\n\r\n--"+boundary+"\r\nContent-Type: text/plain; charset=UTF-8\r\n"+
                "Content-Transfer-Encoding: base64\r\n\r\n"+encoding.encodeToString(message.getBytes(StandardCharsets.UTF_8))+"\r\n--"+boundary+
                "\r\nContent-Type: application/pdf\r\nContent-Disposition: attachment; filename=\"Invictus-certificate.pdf\"\r\nContent-Transfer-Encoding: base64\r\n\r\n"+
                encoding.encodeToString(bytes.toByteArray())+"\r\n--"+boundary+"--\r\n";
            return mime.getBytes(StandardCharsets.UTF_8);
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
    }
    private record PdfAttachment(byte[] bytes) implements DataSource {
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        public OutputStream getOutputStream() throws IOException { throw new IOException("Read-only attachment"); }
        public String getContentType() { return "application/pdf"; }
        public String getName() { return "Invictus-certificate.pdf"; }
    }
}
