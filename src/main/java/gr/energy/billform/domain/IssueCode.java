package gr.energy.billform.domain;

/**
 * Why a field needs the user's attention. The page shows each code in the user's language; the English
 * message goes to API clients. {name} stands for a parameter of the issue.
 */
public enum IssueCode {
    FIELD_REQUIRED("This field is required."),
    FULL_NAME_NOT_A_NAME("A name has more letters than digits. Check that this is not another number on the bill."),
    POSTAL_CODE_NOT_5_DIGITS("A postal code has 5 digits, for example 113 62."),
    SUPPLY_NUMBER_NOT_11_DIGITS("A supply number has 11 digits, for example 1 23456789-01; some bills print one more digit after them."),
    AREA_DIFFERS_FROM_MAILING_ADDRESS("The mailing address on the bill has the same street and postal code but gives the area as {otherArea}. Check which one the contract needs.");

    private final String englishTemplate;

    IssueCode(String englishTemplate) {
        this.englishTemplate = englishTemplate;
    }

    public String englishTemplate() {
        return englishTemplate;
    }
}
