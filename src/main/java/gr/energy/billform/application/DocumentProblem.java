package gr.energy.billform.application;

/** Why an upload of a supported type could not be turned into page images. {name} stands for a parameter. */
public enum DocumentProblem {
    PDF_PASSWORD_PROTECTED("The PDF is password-protected. Upload an unprotected copy."),
    PDF_UNREADABLE("The PDF could not be read."),
    PDF_NO_PAGES("The PDF has no pages."),
    PDF_EMPTY_PAGE("The PDF has an empty page."),
    IMAGE_UNREADABLE("The image could not be read."),
    IMAGE_TOO_LARGE("The image is too large to process (over {megapixels} megapixels)."),
    PAGE_NOT_ENCODED("The page could not be encoded as an image.");

    private final String englishTemplate;

    DocumentProblem(String englishTemplate) {
        this.englishTemplate = englishTemplate;
    }

    public String englishTemplate() {
        return englishTemplate;
    }
}
