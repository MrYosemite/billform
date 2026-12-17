package gr.energy.billform.application;

import gr.energy.billform.domain.BillReading;
import java.util.Objects;

/**
 * Reads an uploaded bill for the form: the upload becomes page images, and the models read them. The web
 * layer and the measurement runner both go through here, so the runner measures what users get.
 */
public final class ExtractBillUseCase {

    private final DocumentPreprocessor preprocessor;
    private final BillReader reader;

    public ExtractBillUseCase(DocumentPreprocessor preprocessor, BillReader reader) {
        this.preprocessor = Objects.requireNonNull(preprocessor, "preprocessor");
        this.reader = Objects.requireNonNull(reader, "reader");
    }

    /**
     * @param upload the file as uploaded: a PDF, JPEG or PNG, recognised by its content
     * @throws UnsupportedDocumentException if it is none of those
     * @throws UnreadableDocumentException  if it cannot be turned into page images
     * @throws ExtractionException          if the models could not read it; the user fills in the form by hand
     */
    public BillReading extract(byte[] upload) {
        return reader.read(preprocessor.toPageImages(upload));
    }
}
