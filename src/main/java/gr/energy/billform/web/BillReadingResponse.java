package gr.energy.billform.web;

import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.FormField;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What the form needs from a reading, field by field in form order: the value as read (empty when not
 * found), how sure the model was, whether the form highlights it for the user to check, and why. If the
 * bill repeats an earlier submission, {@code priorSubmission} says which; otherwise it is null.
 */
record BillReadingResponse(Map<String, Field> fields, PriorSubmissionResponse priorSubmission) {

    /**
     * @param toCheck LOW confidence or an issue: the form highlights the field
     * @param issues  what is wrong with the value, if anything
     */
    record Field(String value, Confidence confidence, boolean toCheck, List<IssueResponse> issues) {
    }

    static BillReadingResponse from(BillReading reading, Optional<PriorSubmissionResponse> prior) {
        Set<FormField> toCheck = reading.fieldsToCheck();
        Map<String, Field> fields = new LinkedHashMap<>();
        for (FormField field : FormField.values()) {
            ExtractedField read = reading.bill().field(field);
            List<IssueResponse> issues = reading.issues().stream()
                    .filter(issue -> issue.field() == field)
                    .map(IssueResponse::from)
                    .toList();
            fields.put(field.formName(), new Field(read.value().orElse(""), read.confidence(), toCheck.contains(field), issues));
        }
        return new BillReadingResponse(fields, prior.orElse(null));
    }
}
