package gr.energy.billform.document;

import gr.energy.billform.config.DocumentProperties;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** Builds settings and small images for the document tests. */
final class TestImages {

    static final int MAX_LONG_EDGE_PX = 2576;
    static final long MAX_PAGE_PIXELS = 3_600_000;

    private TestImages() {
    }

    static DocumentProperties properties(int maxPages, long maxSourcePixels) {
        return new DocumentProperties(maxPages, MAX_LONG_EDGE_PX, MAX_PAGE_PIXELS, 0.85f, maxSourcePixels);
    }

    static DocumentProperties properties() {
        return properties(2, 50_000_000);
    }

    /** Left half red, right half blue, so a test can tell which way the image was turned. */
    static BufferedImage redLeftBlueRight(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height);
        graphics.dispose();
        return image;
    }

    static byte[] encode(BufferedImage image, String format) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, format, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** A JPEG with an EXIF APP1 segment whose only entry is the Orientation tag (0x0112). */
    static byte[] jpegWithExifOrientation(BufferedImage image, int orientation) {
        byte[] jpeg = encode(image, "jpeg");
        byte[] app1 = {
            (byte) 0xFF, (byte) 0xE1, 0x00, 0x22,           // APP1 marker, segment length 34
            'E', 'x', 'i', 'f', 0, 0,                        // EXIF header
            'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,    // big-endian TIFF header, IFD0 at offset 8
            0x00, 0x01,                                      // one entry
            0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01,  // Orientation, SHORT, count 1
            0x00, (byte) orientation, 0x00, 0x00,            // value
            0x00, 0x00, 0x00, 0x00                           // no next IFD
        };
        byte[] result = new byte[jpeg.length + app1.length];
        System.arraycopy(jpeg, 0, result, 0, 2);
        System.arraycopy(app1, 0, result, 2, app1.length);
        System.arraycopy(jpeg, 2, result, 2 + app1.length, jpeg.length - 2);
        return result;
    }

    static BufferedImage decode(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
