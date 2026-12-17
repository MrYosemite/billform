package gr.energy.billform.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImageConverterTest {

    private static final int EXIF_ROTATE_CLOCKWISE = 6;
    private static final int EXIF_ROTATE_ANTICLOCKWISE = 8;

    private final ImageConverter converter =
            new ImageConverter(TestImages.properties(), new PageImageEncoder(TestImages.properties()));

    @Test
    void supportsJpegAndPngOnly() {
        assertThat(converter.supports(DocumentType.JPEG)).isTrue();
        assertThat(converter.supports(DocumentType.PNG)).isTrue();
        assertThat(converter.supports(DocumentType.PDF)).isFalse();
    }

    @Test
    void pngBecomesOneJpegPage() {
        List<PageImage> pages = converter.convert(TestImages.encode(TestImages.redLeftBlueRight(80, 40), "png"));

        assertThat(pages).singleElement().satisfies(page -> {
            assertThat(page.pageNumber()).isEqualTo(1);
            assertThat(DocumentType.detect(page.bytes())).contains(DocumentType.JPEG);
        });
    }

    @Test
    void photoTakenSidewaysIsTurnedUpright() {
        byte[] photo = TestImages.jpegWithExifOrientation(TestImages.redLeftBlueRight(80, 40), EXIF_ROTATE_CLOCKWISE);

        PageImage page = converter.convert(photo).getFirst();

        assertThat(page.width()).isEqualTo(40);
        assertThat(page.height()).isEqualTo(80);
        BufferedImage upright = TestImages.decode(page.bytes());
        assertThat(isRed(upright.getRGB(20, 10))).as("top is the former left side").isTrue();
        assertThat(isRed(upright.getRGB(20, 70))).as("bottom is the former right side").isFalse();
    }

    @Test
    void anticlockwiseOrientationTurnsTheOtherWay() {
        byte[] photo = TestImages.jpegWithExifOrientation(TestImages.redLeftBlueRight(80, 40), EXIF_ROTATE_ANTICLOCKWISE);

        BufferedImage upright = TestImages.decode(converter.convert(photo).getFirst().bytes());

        assertThat(isRed(upright.getRGB(20, 70))).as("bottom is the former left side").isTrue();
    }

    @Test
    void largeSidewaysPhotoIsShrunkAndTurnedUpright() {
        byte[] photo = TestImages.jpegWithExifOrientation(TestImages.redLeftBlueRight(4000, 3000), EXIF_ROTATE_CLOCKWISE);

        PageImage page = converter.convert(photo).getFirst();

        assertThat(page.height()).isGreaterThan(page.width());
        assertThat((long) page.width() * page.height()).isLessThanOrEqualTo(TestImages.MAX_PAGE_PIXELS);
    }

    @Test
    void sizeLimitBelowOneMegapixelIsReportedReadably() {
        ImageConverter strict = new ImageConverter(
                TestImages.properties(2, 500_000), new PageImageEncoder(TestImages.properties()));
        byte[] png = TestImages.encode(TestImages.redLeftBlueRight(1000, 600), "png");

        assertThatThrownBy(() -> strict.convert(png)).hasMessageContaining("over 0.5 megapixels");
    }

    @Test
    void imageOverTheDecodeLimitIsRejectedBeforeDecoding() {
        ImageConverter strict = new ImageConverter(
                TestImages.properties(2, 1_000), new PageImageEncoder(TestImages.properties()));
        byte[] png = TestImages.encode(TestImages.redLeftBlueRight(50, 50), "png");

        assertThatThrownBy(() -> strict.convert(png))
                .isInstanceOf(UnreadableDocumentException.class)
                .hasMessageContaining("too large");
    }

    @Test
    void corruptImageIsRejectedWithAClearMessage() {
        byte[] corrupt = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3, 4, 5};

        assertThatThrownBy(() -> converter.convert(corrupt))
                .isInstanceOf(UnreadableDocumentException.class)
                .hasMessage("The image could not be read.");
    }

    private static boolean isRed(int rgb) {
        Color color = new Color(rgb);
        return color.getRed() > 200 && color.getBlue() < 80;
    }
}
