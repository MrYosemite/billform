package gr.energy.billform.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import java.awt.Color;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class PageImageEncoderTest {

    private final PageImageEncoder encoder = new PageImageEncoder(TestImages.properties());

    @Test
    void smallImageIsNotEnlarged() {
        PageImage page = encoder.encode(1, TestImages.redLeftBlueRight(100, 50));

        assertThat(page.width()).isEqualTo(100);
        assertThat(page.height()).isEqualTo(50);
    }

    @Test
    void largePhotoIsShrunkToThePixelBudgetKeepingItsShape() {
        PageImage page = encoder.encode(1, TestImages.redLeftBlueRight(4032, 3024));

        assertThat((long) page.width() * page.height()).isLessThanOrEqualTo(TestImages.MAX_PAGE_PIXELS);
        assertThat((double) page.width() / page.height()).isCloseTo(4032.0 / 3024, within(0.01));
    }

    @Test
    void longStripIsShrunkToTheLongEdgeLimit() {
        PageImage page = encoder.encode(1, TestImages.redLeftBlueRight(200, 6000));

        assertThat(page.height()).isLessThanOrEqualTo(TestImages.MAX_LONG_EDGE_PX);
    }

    @Test
    void producesAJpegOfTheReportedSize() {
        PageImage page = encoder.encode(3, TestImages.redLeftBlueRight(4032, 3024));

        assertThat(page.pageNumber()).isEqualTo(3);
        assertThat(page.format()).isEqualTo(ImageFormat.JPEG);
        assertThat(DocumentType.detect(page.bytes())).contains(DocumentType.JPEG);
        BufferedImage decoded = TestImages.decode(page.bytes());
        assertThat(decoded.getWidth()).isEqualTo(page.width());
        assertThat(decoded.getHeight()).isEqualTo(page.height());
    }

    @Test
    void transparentAreasBecomeWhiteNotBlack() {
        BufferedImage transparent = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);

        PageImage page = encoder.encode(1, transparent);

        Color pixel = new Color(TestImages.decode(page.bytes()).getRGB(20, 20));
        assertThat(pixel.getRed()).isGreaterThan(240);
        assertThat(pixel.getGreen()).isGreaterThan(240);
        assertThat(pixel.getBlue()).isGreaterThan(240);
    }

    @Test
    void fittingAnImageThatAlreadyFitsReturnsItUnchanged() {
        BufferedImage fitted = encoder.fit(1, TestImages.redLeftBlueRight(4032, 3024));

        assertThat(encoder.fit(1, fitted)).isSameAs(fitted);
    }

    @Test
    void zeroSizedPageIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> encoder.scaleToFit(0, 842));
    }

    @Test
    void pdfPageInPointsMayBeRenderedLargerThanItsNominalSize() {
        double a4WidthPt = 595;
        double a4HeightPt = 842;

        double scale = encoder.scaleToFit(a4WidthPt, a4HeightPt);

        assertThat(scale).isGreaterThan(1);
        assertThat(a4WidthPt * scale * a4HeightPt * scale).isLessThanOrEqualTo(TestImages.MAX_PAGE_PIXELS + 1);
    }
}
