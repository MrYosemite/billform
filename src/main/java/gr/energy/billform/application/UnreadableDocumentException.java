package gr.energy.billform.application;

import gr.energy.billform.domain.Messages;
import java.util.Map;
import java.util.Objects;

/**
 * The upload has a supported type but cannot be turned into page images: corrupt, password-protected,
 * empty, or too large to decode. The message, in English, is safe to show to the user.
 */
public class UnreadableDocumentException extends RuntimeException {

    private final DocumentProblem problem;
    private final Map<String, String> params;

    public UnreadableDocumentException(DocumentProblem problem, Map<String, String> params, Throwable cause) {
        super(Messages.fill(Objects.requireNonNull(problem, "problem").englishTemplate(), params), cause);
        this.problem = problem;
        this.params = Map.copyOf(params);
    }

    public UnreadableDocumentException(DocumentProblem problem, Throwable cause) {
        this(problem, Map.of(), cause);
    }

    public UnreadableDocumentException(DocumentProblem problem) {
        this(problem, Map.of(), null);
    }

    public DocumentProblem problem() {
        return problem;
    }

    public Map<String, String> params() {
        return params;
    }
}
