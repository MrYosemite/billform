package gr.energy.billform.application;

import java.util.Objects;

/** The form repeats an earlier submission and the user has not confirmed it; nothing was saved. */
public class DuplicateSubmissionException extends RuntimeException {

    private final PriorSubmissions.Match match;

    public DuplicateSubmissionException(PriorSubmissions.Match match) {
        super("The form repeats submission " + Objects.requireNonNull(match, "match").reference());
        this.match = match;
    }

    public PriorSubmissions.Match match() {
        return match;
    }
}
