package gr.energy.billform.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A submitted contract form. {@code extracted} is what the model proposed (empty when the user filled
 * the form by hand) and {@code correctedFields} lists the fields the user changed, which is the
 * real-world accuracy data. Without an extraction there is nothing to correct, so the set must be empty.
 * {@code confirmedDuplicateOf} names the earlier submission the user was warned about and submitted anyway.
 * {@code submittedBy} is the username of who entered it, for accountability.
 */
public record Submission(
        UUID id,
        Instant submittedAt,
        String submittedBy,
        BillForm form,
        Optional<BillForm> extracted,
        Set<FormField> correctedFields,
        Optional<UUID> confirmedDuplicateOf) {

    public Submission {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(submittedAt, "submittedAt");
        if (submittedBy == null || submittedBy.isBlank()) {
            throw new IllegalArgumentException("A submission records who entered it");
        }
        Objects.requireNonNull(form, "form");
        Objects.requireNonNull(extracted, "extracted");
        Objects.requireNonNull(correctedFields, "correctedFields");
        if (extracted.isEmpty() && !correctedFields.isEmpty()) {
            throw new IllegalArgumentException("A form filled by hand cannot have corrected fields");
        }
        correctedFields = Set.copyOf(correctedFields);
        Objects.requireNonNull(confirmedDuplicateOf, "confirmedDuplicateOf");
    }
}
