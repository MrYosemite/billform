package gr.energy.billform.domain;

import java.util.Map;
import java.util.Objects;

/**
 * A reason for the user to check one form field, shown next to it. The parameters may quote values from
 * the bill, so an issue is never logged.
 */
public record ValidationIssue(FormField field, IssueCode code, Map<String, String> params) {

    public ValidationIssue {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(code, "code");
        params = Map.copyOf(Objects.requireNonNull(params, "params"));
    }

    public ValidationIssue(FormField field, IssueCode code) {
        this(field, code, Map.of());
    }

    /** The reason in English, for API clients. */
    public String message() {
        return Messages.fill(code.englishTemplate(), params);
    }
}
