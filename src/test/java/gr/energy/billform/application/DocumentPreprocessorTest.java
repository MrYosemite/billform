package gr.energy.billform.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentPreprocessorTest {

    private static final byte[] PDF = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final DocumentPreprocessor preprocessor = new DocumentPreprocessor(List.of(
            new FakeConverter(DocumentType.PDF, 1), new FakeConverter(DocumentType.PNG, 2)));

    @Test
    void sendsEachUploadToTheConverterForItsDetectedType() {
        assertThat(preprocessor.toPageImages(PDF)).singleElement().extracting(PageImage::pageNumber).isEqualTo(1);
        assertThat(preprocessor.toPageImages(PNG)).singleElement().extracting(PageImage::pageNumber).isEqualTo(2);
    }

    @Test
    void rejectsContentThatIsNotPdfJpegOrPng() {
        byte[] text = "name,address\n".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> preprocessor.toPageImages(text)).isInstanceOf(UnsupportedDocumentException.class);
    }

    @Test
    void nullContentNamesTheArgument() {
        assertThatNullPointerException().isThrownBy(() -> preprocessor.toPageImages(null)).withMessage("content");
    }

    /** Marks its output with a page number so the test can see which converter ran. */
    private record FakeConverter(DocumentType type, int marker) implements DocumentConverter {

        @Override
        public boolean supports(DocumentType candidate) {
            return candidate == type;
        }

        @Override
        public List<PageImage> convert(byte[] content) {
            return List.of(new PageImage(marker, ImageFormat.JPEG, new byte[] {1}, 1, 1));
        }
    }
}
