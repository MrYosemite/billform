package gr.energy.billform.document;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.application.DocumentConverter;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.config.DocumentProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Damages valid uploads in many random ways (fixed seed, so every run sees the same files) and checks
 * that each outcome is either page images or {@link UnreadableDocumentException}, which becomes a 4xx.
 * Any other exception would reach the user as a 500. With this seed, damaged copies 85 and 91 of the
 * sample bill make PDFBox throw ArrayIndexOutOfBoundsException while rendering page 2.
 */
class CorruptedUploadTest {

    private static final long SEED = 7L;
    /** Each damaged bill takes about 0.2 s to render, so the PDF gets fewer variants than the images. */
    private static final int PDF_VARIANTS = 100;
    private static final int IMAGE_VARIANTS = 400;
    private static final int MAX_DAMAGED_BYTES = 32;
    private static final int SIGNATURE_BYTES = 8;
    private static final int TRUNCATE_ONE_IN = 4;
    private static final int BYTE_VALUES = 256;
    /** Small pages keep hundreds of renders fast; the parsing code paths are the same as at full size. */
    private static final DocumentProperties SMALL_PAGES = new DocumentProperties(2, 512, 65_536, 0.85f, 50_000_000);

    private final PageImageEncoder encoder = new PageImageEncoder(SMALL_PAGES);

    @Test
    void damagedSampleBillIsEitherRenderedOrRejectedAsUnreadable() throws IOException {
        byte[] bill = Files.readAllBytes(Path.of(System.getProperty("basedir", ""), "samples/sample_1.pdf"));

        assertOnlyExpectedOutcomes(new PdfConverter(SMALL_PAGES, encoder), bill, PDF_VARIANTS);
    }

    @Test
    void damagedJpegWithExifIsEitherConvertedOrRejectedAsUnreadable() {
        byte[] jpeg = TestImages.jpegWithExifOrientation(TestImages.redLeftBlueRight(64, 32), 6);

        assertOnlyExpectedOutcomes(new ImageConverter(SMALL_PAGES, encoder), jpeg, IMAGE_VARIANTS);
    }

    @Test
    void damagedPngIsEitherConvertedOrRejectedAsUnreadable() {
        byte[] png = TestImages.encode(TestImages.redLeftBlueRight(64, 32), "png");

        assertOnlyExpectedOutcomes(new ImageConverter(SMALL_PAGES, encoder), png, IMAGE_VARIANTS);
    }

    private static void assertOnlyExpectedOutcomes(DocumentConverter converter, byte[] valid, int variants) {
        Random random = new Random(SEED);
        List<String> unexpected = new ArrayList<>();
        for (int variant = 0; variant < variants; variant++) {
            byte[] damaged = damage(valid, random);
            try {
                converter.convert(damaged);
            } catch (UnreadableDocumentException expected) {
                // a clean rejection is a correct outcome
            } catch (RuntimeException e) {
                unexpected.add("variant " + variant + ": " + e);
            }
        }
        assertThat(unexpected).isEmpty();
    }

    /** Overwrites some bytes after the signature, and sometimes cuts the file short. */
    private static byte[] damage(byte[] valid, Random random) {
        byte[] damaged = valid.clone();
        int count = 1 + random.nextInt(MAX_DAMAGED_BYTES);
        for (int i = 0; i < count; i++) {
            damaged[SIGNATURE_BYTES + random.nextInt(damaged.length - SIGNATURE_BYTES)] = (byte) random.nextInt(BYTE_VALUES);
        }
        if (random.nextInt(TRUNCATE_ONE_IN) == 0) {
            damaged = Arrays.copyOf(damaged, SIGNATURE_BYTES + random.nextInt(damaged.length - SIGNATURE_BYTES));
        }
        return damaged;
    }
}
