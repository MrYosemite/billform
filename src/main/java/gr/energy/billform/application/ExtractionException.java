package gr.energy.billform.application;

/**
 * The model call failed. {@code retryable} tells the retry decorator whether trying again can help
 * (timeouts, rate limits, server errors) or not (bad request, rejected key).
 */
public class ExtractionException extends RuntimeException {

    private final ExtractionFailure failure;
    private final boolean retryable;

    public ExtractionException(ExtractionFailure failure, String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.failure = java.util.Objects.requireNonNull(failure, "failure");
        this.retryable = retryable;
    }

    public ExtractionFailure failure() {
        return failure;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
