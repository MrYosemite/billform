package gr.energy.billform.web;

import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A saved submission as the submissions view lists it: the fields in form order and what the user corrected. */
record SubmissionView(UUID reference, Instant submittedAt, String submittedBy, Map<String, String> fields, List<String> correctedFields,
                      boolean filledByHand, UUID confirmedDuplicateOf) {

    static SubmissionView from(Submission submission) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FormField field : FormField.values()) {
            fields.put(field.formName(), submission.form().value(field));
        }
        return new SubmissionView(submission.id(), submission.submittedAt(), submission.submittedBy(), fields,
                submission.correctedFields().stream().sorted().map(FormField::formName).toList(),
                submission.extracted().isEmpty(), submission.confirmedDuplicateOf().orElse(null));
    }
}
