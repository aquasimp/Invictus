package college.invictus.export;

import static java.nio.file.StandardOpenOption.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpHeaders;

/** Stage a complete archive on disk before announcing a successful download. */
public final class ZipDownload {
  private ZipDownload() {}

  @FunctionalInterface
  public interface Contents {
    void write(ZipOutputStream zip) throws IOException;
  }

  public static void send(HttpServletResponse response, String name, Contents contents) throws IOException {
    var path = Files.createTempFile("invictus-", ".zip");
    try (var file = FileChannel.open(path, READ, WRITE, DELETE_ON_CLOSE);
         var zip = new ZipOutputStream(new BufferedOutputStream(Channels.newOutputStream(file)))) {
      contents.write(zip);
      zip.finish();
      zip.flush();
      file.position(0);
      response.setContentType("application/zip");
      response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"");
      response.setContentLengthLong(file.size());
      Channels.newInputStream(file).transferTo(response.getOutputStream());
    } finally {
      Files.deleteIfExists(path);
    }
  }
}
