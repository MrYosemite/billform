package gr.energy.billform.web;

import gr.energy.billform.domain.BillForm;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;

/**
 * What the page submits: the final form, and the values the model proposed for it, or null if the user
 * filled it by hand. The page sends the proposal back so the server keeps no state between reading and
 * submitting. {@code confirmDuplicate} is true when the user was warned that the form repeats an earlier
 * submission and chose to submit anyway.
 */
record SubmissionRequest(@NotNull @Valid FormRequest form, @Valid FormRequest extracted, boolean confirmDuplicate) {

    Optional<BillForm> extractedForm() {
        return Optional.ofNullable(extracted).map(FormRequest::toForm);
    }
}
