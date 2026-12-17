package gr.energy.billform.document;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Phone cameras store the picture as the sensor saw it and record how to turn it upright in the EXIF
 * Orientation tag. ImageIO ignores that tag, so without this a portrait photo of a bill reaches the
 * model lying on its side.
 */
final class ExifOrientation {

    static final int UPRIGHT = 1;

    private static final Logger log = LoggerFactory.getLogger(ExifOrientation.class);
    private static final int FIRST_SWAPPING_ORIENTATION = 5;

    private ExifOrientation() {
    }

    /**
     * The EXIF Orientation value (1 to 8), or {@link #UPRIGHT} when the file has none or its metadata
     * is damaged: a bad tag should not block an otherwise readable photo.
     */
    static int read(byte[] content) {
        try {
            ExifIFD0Directory exif = ImageMetadataReader.readMetadata(new ByteArrayInputStream(content))
                    .getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (exif == null || !exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                return UPRIGHT;
            }
            return exif.getInt(ExifIFD0Directory.TAG_ORIENTATION);
        } catch (ImageProcessingException | IOException | MetadataException | RuntimeException e) {
            log.debug("Unreadable EXIF metadata; treating the image as upright", e);
            return UPRIGHT;
        }
    }

    /** Applies the orientation, so the returned image is the way the photographer saw it. */
    static BufferedImage upright(BufferedImage image, int orientation) {
        int width = image.getWidth();
        int height = image.getHeight();
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);        // mirrored left-right
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);  // rotated 180°
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);       // mirrored top-bottom
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);             // mirrored along the main diagonal
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);       // needs 90° clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);  // mirrored along the other diagonal
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);        // needs 90° anticlockwise
            default -> null;
        };
        if (transform == null) {
            return image;
        }
        boolean swapsSides = orientation >= FIRST_SWAPPING_ORIENTATION;
        BufferedImage turned = new BufferedImage(
                swapsSides ? height : width, swapsSides ? width : height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = turned.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, turned.getWidth(), turned.getHeight());
            graphics.drawImage(image, transform, null);
        } finally {
            graphics.dispose();
        }
        return turned;
    }
}
