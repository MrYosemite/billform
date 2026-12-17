package gr.energy.billform.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The upload formats the app accepts, recognised by the file's first bytes ("magic numbers") rather
 * than its name or the content type the browser claims.
 */
public enum DocumentType {
    PDF(new byte[] {'%', 'P', 'D', 'F', '-'}),
    JPEG(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    private final byte[] signature;

    DocumentType(byte[] signature) {
        this.signature = signature;
    }

    public static Optional<DocumentType> detect(byte[] content) {
        return Arrays.stream(values())
                .filter(type -> type.matches(content))
                .findFirst();
    }

    private boolean matches(byte[] content) {
        return content.length >= signature.length
                && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }
}
