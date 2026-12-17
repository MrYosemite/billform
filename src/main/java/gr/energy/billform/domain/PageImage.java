package gr.energy.billform.domain;

import java.util.Arrays;
import java.util.Objects;

/**
 * One page of a bill, encoded as an image and ready to send to a vision model. The byte array is copied
 * in and out so the record stays immutable, and equality compares the image content.
 */
public record PageImage(int pageNumber, ImageFormat format, byte[] bytes, int width, int height) {

    public PageImage {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(bytes, "bytes");
        if (pageNumber < 1 || width < 1 || height < 1) {
            throw new IllegalArgumentException("Page number and dimensions must be positive");
        }
        bytes = bytes.clone();
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PageImage that
                && pageNumber == that.pageNumber
                && width == that.width
                && height == that.height
                && format == that.format
                && Arrays.equals(bytes, that.bytes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(pageNumber, format, width, height, Arrays.hashCode(bytes));
    }

    @Override
    public String toString() {
        return "PageImage[page=%d, format=%s, %dx%d, %d bytes]"
                .formatted(pageNumber, format, width, height, bytes.length);
    }
}
