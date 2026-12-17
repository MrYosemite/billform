package gr.energy.billform.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * What the call that produced an extraction took: its latency and cost. Failed calls before it are not
 * in the latency; they are counted in {@link ExtractionResult#attempts()}.
 */
public record UsageMetrics(Duration latency, CostBreakdown cost) {

    public UsageMetrics {
        Objects.requireNonNull(latency, "latency");
        Objects.requireNonNull(cost, "cost");
    }
}
