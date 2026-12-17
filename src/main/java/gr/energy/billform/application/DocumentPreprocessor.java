package gr.energy.billform.application;

import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.util.List;
import java.util.Objects;

/**
 * Picks the converter for an upload by its detected content type and returns the page images.
 */
public class DocumentPreprocessor {

    private final List<DocumentConverter> converters;

    public DocumentPreprocessor(List<DocumentConverter> converters) {
        this.converters = List.copyOf(converters);
    }

    /**
     * @throws UnsupportedDocumentException if the content is not a PDF, JPEG or PNG
     * @throws UnreadableDocumentException  if the content cannot be decoded or rendered
     */
    public List<PageImage> toPageImages(byte[] content) {
        Objects.requireNonNull(content, "content");
        DocumentType type = DocumentType.detect(content).orElseThrow(UnsupportedDocumentException::new);
        return converterFor(type).convert(content);
    }

    private DocumentConverter converterFor(DocumentType type) {
        return converters.stream()
                .filter(converter -> converter.supports(type))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No converter registered for " + type));
    }
}
