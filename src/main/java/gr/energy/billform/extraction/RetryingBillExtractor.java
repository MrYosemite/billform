package gr.energy.billform.extraction;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decorator: tries a model call again when it failed for a reason that can pass (a timeout, a rate limit,
 * a server error), waiting twice as long before each further attempt. Failures that will not pass on
 * their own (a rejected key, a bad request, a used-up daily quota) are passed on at once. Each attempt is
 * bounded by the SDK client's timeout. The result records how many attempts it took.
 */
public final class RetryingBillExtractor implements BillExtractor {

    private static final Logger log = LoggerFactory.getLogger(RetryingBillExtractor.class);

    /** Waits between attempts; a parameter so tests do not wait. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final BillExtractor delegate;
    private final int maxAttempts;
    private final Duration firstBackoff;
    private final Sleeper sleeper;

    /**
     * @param maxAttempts  calls in all, the first one included: 2 means one retry
     * @param firstBackoff wait before the first retry; it doubles before each further one
     */
    public RetryingBillExtractor(BillExtractor delegate, int maxAttempts, Duration firstBackoff) {
        this(delegate, maxAttempts, firstBackoff, Thread::sleep);
    }

    RetryingBillExtractor(BillExtractor delegate, int maxAttempts, Duration firstBackoff, Sleeper sleeper) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.firstBackoff = Objects.requireNonNull(firstBackoff, "firstBackoff");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("At least one attempt is needed");
        }
        if (firstBackoff.isNegative()) {
            throw new IllegalArgumentException("The wait between attempts cannot be negative");
        }
        this.maxAttempts = maxAttempts;
    }

    @Override
    public ExtractionResult extract(List<PageImage> pages) {
        Duration backoff = firstBackoff;
        for (int attempt = 1; ; attempt++) {
            try {
                return delegate.extract(pages).withAttempts(attempt);
            } catch (ExtractionException e) {
                if (!e.isRetryable() || attempt == maxAttempts) {
                    throw e;
                }
                // What failed is already logged by the meter below.
                log.info("Model call {} of {} failed; trying again in {} ms", attempt, maxAttempts, backoff.toMillis());
                pause(backoff);
                backoff = backoff.multipliedBy(2);
            }
        }
    }

    private void pause(Duration duration) {
        try {
            sleeper.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "Reading the bill was interrupted.", false, e);
        }
    }
}
