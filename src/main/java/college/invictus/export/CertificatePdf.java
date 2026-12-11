package college.invictus.export;

import college.invictus.data.CertificateStore.Credential;
import java.awt.Color;
import java.io.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import org.springframework.stereotype.Component;

@Component
public class CertificatePdf {
  private static final Color INK = new Color(34, 39, 43), PURPLE = new Color(84, 62, 150);
  private final BaseFont typeface;

  public CertificatePdf() throws IOException, DocumentException {
    try (var in =
        CertificatePdf.class.getResourceAsStream("/font-fallback/LiberationSans-Regular.ttf")) {
      if (in == null) throw new IOException("OpenPDF certificate font is missing");
      typeface =
          BaseFont.createFont(
              "LiberationSans.ttf", BaseFont.IDENTITY_H, true, false, in.readAllBytes(), null);
    }
  }

  public byte[] render(Credential c) {
    try {
      var bytes = new ByteArrayOutputStream();
      Document doc = new Document(PageSize.A4.rotate(), 58, 58, 42, 35);
      PdfWriter writer = PdfWriter.getInstance(doc, bytes);
      doc.addTitle("Invictus certificate — " + c.holder());
      doc.addAuthor("Invictus");
      doc.open();
      PdfContentByte bg = writer.getDirectContentUnder();
      bg.setColorFill(new Color(245, 247, 238));
      bg.rectangle(0, 0, 842, 595);
      bg.fill();
      bg.setColorFill(INK);
      bg.rectangle(0, 0, 18, 595);
      bg.fill();
      bg.setColorFill(new Color(201, 226, 146));
      bg.rectangle(18, 0, 5, 595);
      bg.fill();
      line(doc, "INVICTUS   /   " + c.eventTitle(), 15, Font.BOLD, INK, 28);
      line(doc, c.isCampus() ? "CERTIFICATE OF ACHIEVEMENT" : "CERTIFICATE OF PARTICIPATION", 13, Font.BOLD, PURPLE, 10);
      line(doc, c.holder(), 33, Font.BOLD, INK, 10);
      String achievement = c.isCampus()
          ? (c.team().isBlank()
              ? "participated in " + c.project() + "."
              : "represented " + c.team() + " in " + c.project() + ".")
          : "contributed to " + c.project() + " with " + c.team() + ".";
      line(doc, achievement, 17, Font.NORMAL, INK, 10);
      String recognition = c.isCampus()
          ? "Recognition: " + c.awardTitle()
          : "Final team rank   #" + c.rank()
              + (c.awardTitle() == null || c.awardTitle().isBlank() ? "" : "   ·   " + c.awardTitle());
      line(doc, recognition, 15, Font.BOLD, PURPLE, 18);
      var formatter =
          DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH)
              .withZone(ZoneId.of("Asia/Kolkata"));
      line(
          doc,
          "Issued " + formatter.format(c.issued()) + "   |   Invictus organising desk",
          12,
          Font.NORMAL,
          INK,
          4);
      line(
          doc,
          "Verify in the Invictus certificate register using " + c.code(),
          10,
          Font.NORMAL,
          INK,
          0);
      doc.close();
      return bytes.toByteArray();
    } catch (DocumentException ex) {
      throw new IllegalStateException("Certificate rendering failed", ex);
    }
  }

  private void line(Document doc, String text, float size, int style, Color color, float after)
      throws DocumentException {
    Paragraph line = new Paragraph(text, new Font(typeface, size, style, color));
    line.setLeading(size * 1.25f);
    line.setSpacingAfter(after);
    doc.add(line);
  }
}
