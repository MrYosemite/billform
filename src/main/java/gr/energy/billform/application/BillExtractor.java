package gr.energy.billform.application;

import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import java.util.List;

/**
 * Reads the form fields from the page images of one bill. Implemented once per model provider; the
 * rest of the app depends only on this interface.
 */
public interface BillExtractor {

    /**
     * @throws ExtractionException if the model cannot be reached or does not return a usable answer
     */
    ExtractionResult extract(List<PageImage> pages);
}
