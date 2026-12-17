package gr.energy.billform.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Limits for turning an upload into page images. Bound from {@code app.document.*} and checked at
 * startup, so a bad value stops the app instead of failing on the first upload.
 *
 * @param maxPages        pages of a PDF sent to the model; later pages are ignored
 * @param maxLongEdgePx   longest side of a page image, in pixels
 * @param maxPagePixels   width × height of a page image; the main lever on image tokens and cost
 * @param jpegQuality     JPEG quality of the page images, from 0.1 to 1.0
 * @param maxSourcePixels largest uploaded photo or scan we agree to decode, against memory exhaustion
 */
@Validated
@ConfigurationProperties("app.document")
public record DocumentProperties(
        @Min(1) @Max(10) int maxPages,
        @Min(256) int maxLongEdgePx,
        @Min(65_536) long maxPagePixels,
        @DecimalMin("0.1") @DecimalMax("1.0") float jpegQuality,
        @Min(1) long maxSourcePixels) {
}
