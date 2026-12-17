package gr.energy.billform.domain;

/**
 * The five fields of the contract form. Validation issues, change tracking and accuracy reports
 * refer to fields through this enum instead of free-text names.
 */
public enum FormField {
    FULL_NAME("fullName"),
    STREET_ADDRESS("streetAddress"),
    POSTAL_CODE("postalCode"),
    CITY_AREA("cityArea"),
    SUPPLY_NUMBER("supplyNumber");

    private final String formName;

    FormField(String formName) {
        this.formName = formName;
    }

    /** The field's name in the form, the API and the result files: the names the form and the API use. */
    public String formName() {
        return formName;
    }
}
