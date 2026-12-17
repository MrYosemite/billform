package gr.energy.billform.document;

import gr.energy.billform.application.DocumentConverter;
import gr.energy.billform.application.DocumentProblem;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.config.DocumentProperties;
import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Turns a JPEG or PNG photo or scan into one upright page image within the size budget.
 */
@Component
public class ImageConverter implements DocumentConverter {

    private static final Logger log = LoggerFactory.getLogger(ImageConverter.class);
    private static final int FIRST_IMAGE = 0;
    private static final int ONLY_PAGE = 1;
    private static final double PIXELS_PER_MEGAPIXEL = 1_000_000.0;

    private final long maxSourcePixels;
    private final PageImageEncoder encoder;

    public ImageConverter(DocumentProperties properties, PageImageEncoder encoder) {
        this.maxSourcePixels = properties.maxSourcePixels();
        this.encoder = encoder;
    }

    @Override
    public boolean supports(DocumentType type) {
        return type == DocumentType.JPEG || type == DocumentType.PNG;
    }

    /** Shrinks before turning upright, so the full-size photo is never copied. */
    @Override
    public List<PageImage> convert(byte[] content) {
        BufferedImage fitted = encoder.fit(ONLY_PAGE, decode(content));
        BufferedImage upright = ExifOrientation.upright(fitted, ExifOrientation.read(content));
        return List.of(encoder.encode(ONLY_PAGE, upright));
    }

    /**
     * Reads the image size from the header first, so an oversized image is rejected before decoding.
     * Damaged files can make ImageIO throw unchecked exceptions too; only their type is logged.
     */
    private BufferedImage decode(byte[] content) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new UnreadableDocumentException(DocumentProblem.IMAGE_UNREADABLE);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                rejectIfTooLarge((long) reader.getWidth(FIRST_IMAGE) * reader.getHeight(FIRST_IMAGE));
                return reader.read(FIRST_IMAGE);
            } finally {
                reader.dispose();
            }
        } catch (UnreadableDocumentException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.warn("Image could not be read ({})", e.getClass().getName());
            throw new UnreadableDocumentException(DocumentProblem.IMAGE_UNREADABLE, e);
        }
    }

    private void rejectIfTooLarge(long pixels) {
        if (pixels > maxSourcePixels) {
            throw new UnreadableDocumentException(DocumentProblem.IMAGE_TOO_LARGE, Map.of("megapixels",
                    String.format(Locale.ROOT, "%.1f", maxSourcePixels / PIXELS_PER_MEGAPIXEL)), null);
        }
    }
}
