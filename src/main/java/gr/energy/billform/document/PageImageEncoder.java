package gr.energy.billform.document;

import gr.energy.billform.application.DocumentProblem;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.config.DocumentProperties;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Fits a page into the size budget and encodes it as JPEG. Shared by the PDF and image converters so
 * every page sent to the model follows the same rules, whatever the upload was.
 */
@Component
public class PageImageEncoder {

    private static final Logger log = LoggerFactory.getLogger(PageImageEncoder.class);
    private static final String JPEG = "jpeg";
    private static final int HALVING_DIVISOR = 2;

    private final int maxLongEdgePx;
    private final long maxPagePixels;
    private final float jpegQuality;

    public PageImageEncoder(DocumentProperties properties) {
        this.maxLongEdgePx = properties.maxLongEdgePx();
        this.maxPagePixels = properties.maxPagePixels();
        this.jpegQuality = properties.jpegQuality();
    }

    /**
     * The factor that brings a page of this size to the budget: below 1 shrinks it, above 1 means it
     * could be drawn larger. The PDF converter renders at this scale directly.
     */
    public double scaleToFit(double width, double height) {
        if (!(width > 0 && height > 0)) {
            throw new IllegalArgumentException("Page size must be positive: " + width + "x" + height);
        }
        double byLongEdge = maxLongEdgePx / Math.max(width, height);
        double byArea = Math.sqrt(maxPagePixels / (width * height));
        return Math.min(byLongEdge, byArea);
    }

    /** Shrinks the image if it is over budget (never enlarges it) and encodes it as JPEG. */
    public PageImage encode(int pageNumber, BufferedImage image) {
        BufferedImage fitted = fit(pageNumber, image);
        return new PageImage(pageNumber, ImageFormat.JPEG, toJpeg(fitted), fitted.getWidth(), fitted.getHeight());
    }

    /**
     * Shrinks the image to the budget (never enlarges it) and returns it as RGB. Calling it on an
     * image that already fits, in either orientation, returns that image unchanged.
     */
    public BufferedImage fit(int pageNumber, BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        double scale = Math.min(1.0, scaleToFit(width, height));
        int targetWidth = Math.max(1, (int) Math.floor(width * scale));
        int targetHeight = Math.max(1, (int) Math.floor(height * scale));
        if (targetWidth != width || targetHeight != height) {
            log.info("Page {} downscaled from {}x{} to {}x{}", pageNumber, width, height, targetWidth, targetHeight);
        }
        return resize(image, targetWidth, targetHeight);
    }

    /**
     * Halves the image step by step until it reaches the target size. One big bilinear step skips
     * pixels and blurs small print; halving keeps text sharp. Also flattens transparency onto white,
     * because JPEG has no alpha channel.
     */
    private static BufferedImage resize(BufferedImage source, int targetWidth, int targetHeight) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB
                && source.getWidth() == targetWidth && source.getHeight() == targetHeight) {
            return source;
        }
        BufferedImage current = source;
        int width = source.getWidth();
        int height = source.getHeight();
        do {
            width = Math.max(targetWidth, width / HALVING_DIVISOR);
            height = Math.max(targetHeight, height / HALVING_DIVISOR);
            current = drawRgb(current, width, height);
        } while (width != targetWidth || height != targetHeight);
        return current;
    }

    private static BufferedImage drawRgb(BufferedImage source, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, Color.WHITE, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private byte[] toJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(JPEG).next();
        ImageWriteParam parameters = writer.getDefaultWriteParam();
        parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        parameters.setCompressionQuality(jpegQuality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), parameters);
        } catch (IOException e) {
            throw new UnreadableDocumentException(DocumentProblem.PAGE_NOT_ENCODED, e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
