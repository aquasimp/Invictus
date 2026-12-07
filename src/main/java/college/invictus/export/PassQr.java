package college.invictus.export;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** The pass encodes only its opaque reference. Scanning it never changes attendance. */
public final class PassQr {
    private PassQr() {}

    public static byte[] png(String reference) {
        try (var output = new ByteArrayOutputStream()) {
            var matrix = new QRCodeWriter().encode(reference, BarcodeFormat.QR_CODE, 232, 232);
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return output.toByteArray();
        } catch (WriterException e) {
            throw new IllegalArgumentException("Invalid pass reference", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
