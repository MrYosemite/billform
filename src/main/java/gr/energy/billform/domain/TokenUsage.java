package gr.energy.billform.domain;

/**
 * Tokens billed for one model call, as reported by the provider.
 */
public record TokenUsage(long inputTokens, long outputTokens) {

    public TokenUsage {
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("Token counts cannot be negative");
        }
    }
}
