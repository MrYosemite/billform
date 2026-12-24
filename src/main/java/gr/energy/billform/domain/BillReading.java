package gr.energy.billform.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * What the app made of one bill: the model readings in the order they were made (one, or two when the
 * first needed a second look), the bill as the form shows it, and what the user should check.
 *
 * @param secondReadingFailure why a second reading that was needed failed, as a code; empty if none was
 *                             needed or it worked. The form does not change with it: the measurement needs
 *                             it to tell a bill read once from one whose second reading was lost
 */
public record BillReading(List<ExtractionResult> readings, ExtractedBill bill, List<ValidationIssue> issues,
                          Optional<String> secondReadingFailure) {

    /** A reading with no failed second reading. */
    public BillReading(List<ExtractionResult> readings, ExtractedBill bill, List<ValidationIssue> issues) {
        this(readings, bill, issues, Optional.empty());
    }

    public BillReading {
        readings = List.copyOf(Objects.requireNonNull(readings, "readings"));
        Objects.requireNonNull(bill, "bill");
        issues = List.copyOf(Objects.requireNonNull(issues, "issues"));
        Objects.requireNonNull(secondReadingFailure, "secondReadingFailure");
        if (readings.isEmpty()) {
            throw new IllegalArgumentException("A bill reading needs at least one model reading");
        }
    }

    /** The fields the form highlights for the user to check: LOW confidence or an issue. */
    public Set<FormField> fieldsToCheck() {
        return bill.fieldsToCheck(issues);
    }
}
