package gr.energy.billform.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What the app made of one bill: the model readings in the order they were made (one, or two when the
 * first needed a second look), the bill as the form shows it, and what the user should check.
 */
public record BillReading(List<ExtractionResult> readings, ExtractedBill bill, List<ValidationIssue> issues) {

    public BillReading {
        readings = List.copyOf(Objects.requireNonNull(readings, "readings"));
        Objects.requireNonNull(bill, "bill");
        issues = List.copyOf(Objects.requireNonNull(issues, "issues"));
        if (readings.isEmpty()) {
            throw new IllegalArgumentException("A bill reading needs at least one model reading");
        }
    }

    /** The fields the form highlights for the user to check: LOW confidence or an issue. */
    public Set<FormField> fieldsToCheck() {
        return bill.fieldsToCheck(issues);
    }
}
