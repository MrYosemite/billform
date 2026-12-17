package gr.energy.billform.application;

import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.util.List;

/**
 * Turns an uploaded document into page images for the model. One implementation per kind of document.
 */
public interface DocumentConverter {

    boolean supports(DocumentType type);

    /**
     * @throws UnreadableDocumentException if the content cannot be decoded or rendered
     */
    List<PageImage> convert(byte[] content);
}
