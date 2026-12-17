package gr.energy.billform.extraction;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.UsageMetrics;
import gr.energy.billform.pricing.PriceList;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decorator: times one model's calls, prices them and logs one line per call, success or failure, with
 * the model, latency, tokens and cost. {@link BillExtractorFactory} wraps each provider adapter in one,
 * so it sits under the retry decorator: every attempt is a line of its own and a result carries the
 * latency of the call that produced it, not of the retries before it.
 *
 * <p>Nothing from the bill reaches the log: an {@link ExtractionException}'s message is the app's own
 * generic text, and of any other exception only the type is logged.
 */
final class MeteredBillExtractor implements BillExtractor {

    private static final Logger log = LoggerFactory.getLogger(MeteredBillExtractor.class);
    /** Enough to show a bill's cost, about a tenth of a cent, to four significant digits. */
    private static final int LOGGED_DECIMALS = 8;

    private final BillExtractor delegate;
    private final String model;
    private final PriceList prices;
    private final LongSupplier nanoTime;

    /**
     * @param model the model id the delegate calls, which names its price
     * @throws IllegalArgumentException if the price list has no price for the model
     */
    MeteredBillExtractor(BillExtractor delegate, String model, PriceList prices) {
        this(delegate, model, prices, System::nanoTime);
    }

    MeteredBillExtractor(BillExtractor delegate, String model, PriceList prices, LongSupplier nanoTime) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.model = Objects.requireNonNull(model, "model");
        this.prices = Objects.requireNonNull(prices, "prices");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        if (!prices.covers(model)) {
            throw new IllegalArgumentException("No price for model '" + model + "': add it to app.pricing.models");
        }
    }

    @Override
    public ExtractionResult extract(List<PageImage> pages) {
        long start = nanoTime.getAsLong();
        ExtractionResult result;
        try {
            result = delegate.extract(pages);
        } catch (ExtractionException e) {
            log.warn("Model call failed: model={} latencyMs={} retryable={} error=\"{}\"",
                    model, elapsed(start).toMillis(), e.isRetryable(), e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            log.warn("Model call failed: model={} latencyMs={} error={}", model, elapsed(start).toMillis(), e.getClass().getName());
            throw e;
        }
        Duration latency = elapsed(start);
        CostBreakdown cost = prices.cost(model, result.tokenUsage());
        log.info("Model call succeeded: model={} modelVersion={} latencyMs={} inputTokens={} outputTokens={} costUsd={} costEur={}",
                model, result.model(), latency.toMillis(),
                result.tokenUsage().inputTokens(), result.tokenUsage().outputTokens(),
                cost.totalCostUsd().setScale(LOGGED_DECIMALS, RoundingMode.HALF_UP).toPlainString(),
                cost.totalCostEur().setScale(LOGGED_DECIMALS, RoundingMode.HALF_UP).toPlainString());
        return result.withMetrics(new UsageMetrics(latency, cost));
    }

    private Duration elapsed(long start) {
        return Duration.ofNanos(nanoTime.getAsLong() - start);
    }
}
