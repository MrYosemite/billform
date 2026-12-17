package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DocumentTypeTest {

    @Test
    void recognisesPdfJpegAndPngByTheirFirstBytes() {
        assertThat(DocumentType.detect("%PDF-1.7 rest".getBytes(StandardCharsets.US_ASCII))).contains(DocumentType.PDF);
        assertThat(DocumentType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00})).contains(DocumentType.JPEG);
        assertThat(DocumentType.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0}))
                .contains(DocumentType.PNG);
    }

    @Test
    void rejectsOtherContentEvenIfItMentionsAFormat() {
        assertThat(DocumentType.detect("GIF89a".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(DocumentType.detect(" %PDF-1.7".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(DocumentType.detect("PK\u0003\u0004 docx".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
    }

    @Test
    void rejectsEmptyAndTooShortContent() {
        assertThat(DocumentType.detect(new byte[0])).isEmpty();
        assertThat(DocumentType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
    }
}
