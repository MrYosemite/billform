package gr.energy.billform.application;

/**
 * The upload is not a PDF, JPEG or PNG.
 */
public class UnsupportedDocumentException extends RuntimeException {

    public UnsupportedDocumentException() {
        super("Unsupported file type. Upload a PDF, JPG or PNG file.");
    }
}
