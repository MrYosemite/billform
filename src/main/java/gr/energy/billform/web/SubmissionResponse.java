package gr.energy.billform.web;

import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import java.util.List;
import java.util.UUID;

/** The saved submission's id, and the fields the user changed from what the model proposed. */
record SubmissionResponse(UUID id, List<String> correctedFields) {

    static SubmissionResponse from(Submission submission) {
        return new SubmissionResponse(submission.id(),
                submission.correctedFields().stream().sorted().map(FormField::formName).toList());
    }
}
