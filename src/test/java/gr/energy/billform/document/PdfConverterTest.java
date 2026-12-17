package gr.energy.billform.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;

class PdfConverterTest {

    private static final int KEY_LENGTH_BITS = 128;

    private final PdfConverter converter =
            new PdfConverter(TestImages.properties(), new PageImageEncoder(TestImages.properties()));

    @Test
    void supportsPdfOnly() {
        assertThat(converter.supports(DocumentType.PDF)).isTrue();
        assertThat(converter.supports(DocumentType.JPEG)).isFalse();
    }

    @Test
    void rendersOnlyTheFirstPagesOfALongPdf() throws IOException {
        List<PageImage> pages = converter.convert(pdfWithPages(5));

        assertThat(pages).extracting(PageImage::pageNumber).containsExactly(1, 2);
    }

    @Test
    void rendersEveryPageOfAShortPdf() throws IOException {
        assertThat(converter.convert(pdfWithPages(1))).hasSize(1);
    }

    @Test
    void rendersAnImageOnlySampleBillWithinTheBudget() throws IOException {
        byte[] bill = Files.readAllBytes(Path.of(System.getProperty("basedir", ""), "samples/sample_2.pdf"));

        List<PageImage> pages = converter.convert(bill);

        assertThat(pages).hasSize(2).allSatisfy(page -> {
            assertThat((long) page.width() * page.height()).isLessThanOrEqualTo(TestImages.MAX_PAGE_PIXELS);
            assertThat(page.height()).isGreaterThan(page.width());
        });
    }

    @Test
    void passwordProtectedPdfIsRejectedWithAClearMessage() throws IOException {
        byte[] locked = lockedPdf();

        assertThatThrownBy(() -> converter.convert(locked))
                .isInstanceOf(UnreadableDocumentException.class)
                .hasMessageContaining("password-protected");
    }

    @Test
    void scanCompressedAsJpeg2000IsRenderedNotBlank() throws IOException {
        BufferedImage page = TestImages.decode(converter.convert(pdfWithJpeg2000Image()).getFirst().bytes());

        // The test encoder stores full red as about 127, so compare the halves instead of expecting 255.
        Color left = new Color(page.getRGB(page.getWidth() / 4, page.getHeight() / 2));
        Color right = new Color(page.getRGB(page.getWidth() * 3 / 4, page.getHeight() / 2));
        assertThat(left.getRed()).as("left half is red, not blank").isGreaterThan(left.getBlue() + 50);
        assertThat(right.getBlue()).as("right half is blue, not blank").isGreaterThan(right.getRed() + 50);
    }

    @Test
    void jbig2DecoderForBlackAndWhiteScansIsInstalled() {
        assertThat(ImageIO.getImageReadersByFormatName("JBIG2").hasNext()).isTrue();
    }

    @Test
    void pdfWithAnEmptyPageIsRejected() throws IOException {
        byte[] empty;
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(new PDRectangle(0, 0)));
            empty = save(document);
        }

        assertThatThrownBy(() -> converter.convert(empty))
                .isInstanceOf(UnreadableDocumentException.class)
                .hasMessage("The PDF has an empty page.");
    }

    @Test
    void truncatedPdfIsRejected() {
        byte[] truncated = "%PDF-1.7\n1 0 obj".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> converter.convert(truncated))
                .isInstanceOf(UnreadableDocumentException.class)
                .hasMessage("The PDF could not be read.");
    }

    private static byte[] pdfWithPages(int count) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < count; i++) {
                document.addPage(new PDPage(PDRectangle.A4));
            }
            return save(document);
        }
    }

    /** One A4 page covered by a red/blue image stored with the JPXDecode (JPEG 2000) filter. */
    private static byte[] pdfWithJpeg2000Image() throws IOException {
        BufferedImage image = TestImages.redLeftBlueRight(200, 100);
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDImageXObject jpx = new PDImageXObject(document,
                    new ByteArrayInputStream(TestImages.encode(image, "jpeg2000")), COSName.JPX_DECODE,
                    image.getWidth(), image.getHeight(), 8, PDDeviceRGB.INSTANCE);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawImage(jpx, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            return save(document);
        }
    }

    private static byte[] lockedPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "user", new AccessPermission());
            policy.setEncryptionKeyLength(KEY_LENGTH_BITS);
            document.protect(policy);
            return save(document);
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        document.save(bytes);
        return bytes.toByteArray();
    }
}
