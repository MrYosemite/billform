package gr.energy.billform.document;

import gr.energy.billform.application.DocumentConverter;
import gr.energy.billform.application.DocumentProblem;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.config.DocumentProperties;
import gr.energy.billform.domain.DocumentType;
import gr.energy.billform.domain.PageImage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Renders the first pages of a PDF with PDFBox. Each page is rendered straight at the size it will be
 * sent at, so there is no full-size render that is then thrown away.
 */
@Component
public class PdfConverter implements DocumentConverter {

    private static final Logger log = LoggerFactory.getLogger(PdfConverter.class);

    private final int maxPages;
    private final PageImageEncoder encoder;

    public PdfConverter(DocumentProperties properties, PageImageEncoder encoder) {
        this.maxPages = properties.maxPages();
        this.encoder = encoder;
    }

    @Override
    public boolean supports(DocumentType type) {
        return type == DocumentType.PDF;
    }

    /**
     * PDFBox reports damaged files with unchecked exceptions as well as IOException, so both become
     * {@link UnreadableDocumentException}. Only the exception type is logged: PDFBox messages can quote
     * text from the file, which may be personal data.
     */
    @Override
    public List<PageImage> convert(byte[] content) {
        try (PDDocument document = Loader.loadPDF(content)) {
            return render(document);
        } catch (InvalidPasswordException e) {
            throw new UnreadableDocumentException(DocumentProblem.PDF_PASSWORD_PROTECTED, e);
        } catch (UnreadableDocumentException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.warn("PDF could not be read ({})", e.getClass().getName());
            throw new UnreadableDocumentException(DocumentProblem.PDF_UNREADABLE, e);
        }
    }

    private List<PageImage> render(PDDocument document) throws IOException {
        int pageCount = document.getNumberOfPages();
        if (pageCount == 0) {
            throw new UnreadableDocumentException(DocumentProblem.PDF_NO_PAGES);
        }
        int pagesToRender = Math.min(pageCount, maxPages);
        if (pageCount > pagesToRender) {
            log.info("PDF has {} pages; rendering the first {}", pageCount, pagesToRender);
        }
        PDFRenderer renderer = new PDFRenderer(document);
        // Decode embedded images at the size they are drawn, not at full size: bounds memory for a PDF
        // that hides a huge image, and is lossless when the image is no larger than the rendered page.
        renderer.setSubsamplingAllowed(true);
        List<PageImage> pages = new ArrayList<>(pagesToRender);
        for (int index = 0; index < pagesToRender; index++) {
            PDRectangle box = document.getPage(index).getCropBox();
            if (!(box.getWidth() > 0 && box.getHeight() > 0)) {
                throw new UnreadableDocumentException(DocumentProblem.PDF_EMPTY_PAGE);
            }
            float scale = (float) encoder.scaleToFit(box.getWidth(), box.getHeight());
            BufferedImage image = renderer.renderImage(index, scale, ImageType.RGB);
            pages.add(encoder.encode(index + 1, image));
        }
        return List.copyOf(pages);
    }
}
