package gr.energy.billform.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * The outcome of one extraction. A provider adapter fills in the bill, the model and the tokens; the
 * retry decorator records how many calls it took ({@code attempts}, 1 without a retry); latency and cost
 * are added by the metering decorator, so {@code metrics} is empty until then.
 */
public record ExtractionResult(
        ExtractedBill bill,
        String model,
        TokenUsage tokenUsage,
        int attempts,
        Optional<UsageMetrics> metrics) {

    public ExtractionResult {
        Objects.requireNonNull(bill, "bill");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(tokenUsage, "tokenUsage");
        Objects.requireNonNull(metrics, "metrics");
        if (model.isBlank()) {
            throw new IllegalArgumentException("Model name must not be blank");
        }
        if (attempts < 1) {
            throw new IllegalArgumentException("A result takes at least one attempt");
        }
    }

    public static ExtractionResult unmetered(ExtractedBill bill, String model, TokenUsage tokenUsage) {
        return new ExtractionResult(bill, model, tokenUsage, 1, Optional.empty());
    }

    public ExtractionResult withMetrics(UsageMetrics usageMetrics) {
        Objects.requireNonNull(usageMetrics, "usageMetrics");
        return new ExtractionResult(bill, model, tokenUsage, attempts, Optional.of(usageMetrics));
    }

    /** The same result, reached after {@code count} calls: the failed ones before it included. */
    public ExtractionResult withAttempts(int count) {
        return new ExtractionResult(bill, model, tokenUsage, count, metrics);
    }
}
