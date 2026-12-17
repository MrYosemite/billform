package gr.energy.billform.web;

import gr.energy.billform.domain.BillForm;
import jakarta.validation.constraints.Size;

/**
 * The form as the user submits it. A missing field counts as empty; the form's own rules are checked
 * afterwards, on the {@link BillForm}. Only the length is checked here, against requests no person types.
 */
record FormRequest(
        @Size(max = FormRequest.MAX_LENGTH) String fullName,
        @Size(max = FormRequest.MAX_LENGTH) String streetAddress,
        @Size(max = FormRequest.MAX_LENGTH) String postalCode,
        @Size(max = FormRequest.MAX_LENGTH) String cityArea,
        @Size(max = FormRequest.MAX_LENGTH) String supplyNumber) {

    /** Far longer than any name, street or area on a bill. The page's inputs have the same maxlength. */
    static final int MAX_LENGTH = 200;

    BillForm toForm() {
        return new BillForm(fullName, streetAddress, postalCode, cityArea, supplyNumber);
    }
}
