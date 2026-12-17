package gr.energy.billform.application;

import gr.energy.billform.domain.ValidationIssue;
import java.util.List;
import java.util.Objects;

/**
 * A submitted form has issues. The user corrects the fields they name and submits again. The message
 * holds only their number, never a value from the form.
 */
public class InvalidFormException extends RuntimeException {

    private final List<ValidationIssue> issues;

    public InvalidFormException(List<ValidationIssue> issues) {
        super("The form has " + Objects.requireNonNull(issues, "issues").size() + " issue(s)");
        if (issues.isEmpty()) {
            throw new IllegalArgumentException("An invalid form has at least one issue");
        }
        this.issues = List.copyOf(issues);
    }

    public List<ValidationIssue> issues() {
        return issues;
    }
}
