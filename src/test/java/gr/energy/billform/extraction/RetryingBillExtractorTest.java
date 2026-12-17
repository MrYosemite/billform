package gr.energy.billform.extraction;

import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RetryingBillExtractorTest {

    private static final List<PageImage> PAGE = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
    private static final ExtractedBill EMPTY_BILL = new ExtractedBill(
            ExtractedField.notFound(), ExtractedField.notFound(), ExtractedField.notFound(),
            ExtractedField.notFound(), ExtractedField.notFound());
    private static final ExtractionResult ANSWER = ExtractionResult.unmetered(EMPTY_BILL, "test-model", new TokenUsage(10, 5));
    private static final Duration BACKOFF = Duration.ofSeconds(2);

    private final List<Duration> waits = new ArrayList<>();

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void anAnswerAtTheFirstAttemptComesBackWithoutWaiting() {
        Scripted model = new Scripted();

        ExtractionResult result = retrying(model, 2).extract(PAGE);

        assertThat(result.attempts()).isEqualTo(1);
        assertThat(model.calls).isEqualTo(1);
        assertThat(waits).isEmpty();
    }

    @Test
    void aFailureThatCanPassIsTriedAgainAfterTheBackoff() {
        Scripted model = new Scripted(retryable("The model service returned an error (HTTP 503)."));

        ExtractionResult result = retrying(model, 2).extract(PAGE);

        assertThat(result.attempts()).isEqualTo(2);
        assertThat(model.calls).isEqualTo(2);
        assertThat(waits).containsExactly(BACKOFF);
    }

    @Test
    void aFailureThatWillNotPassIsPassedOnAtOnce() {
        ExtractionException quota = new ExtractionException(ExtractionFailure.UNAVAILABLE, "Quota used up for today.", false, null);
        Scripted model = new Scripted(quota);

        assertThatThrownBy(() -> retrying(model, 2).extract(PAGE)).isSameAs(quota);
        assertThat(model.calls).isEqualTo(1);
        assertThat(waits).isEmpty();
    }

    @Test
    void theLastFailureIsPassedOnWhenNoAttemptIsLeft() {
        ExtractionException last = retryable("second");
        Scripted model = new Scripted(retryable("first"), last, retryable("never reached"));

        assertThatThrownBy(() -> retrying(model, 2).extract(PAGE)).isSameAs(last);
        assertThat(model.calls).isEqualTo(2);
    }

    @Test
    void theWaitDoublesBeforeEachFurtherAttempt() {
        Scripted model = new Scripted(retryable("1"), retryable("2"), retryable("3"));

        ExtractionResult result = retrying(model, 4).extract(PAGE);

        assertThat(result.attempts()).isEqualTo(4);
        assertThat(waits).containsExactly(BACKOFF, BACKOFF.multipliedBy(2), BACKOFF.multipliedBy(4));
    }

    @Test
    void anInterruptedWaitStopsTheRetriesAndKeepsTheInterrupt() {
        Scripted model = new Scripted(retryable("503"));
        RetryingBillExtractor interrupted = new RetryingBillExtractor(model, 2, BACKOFF, duration -> {
            throw new InterruptedException();
        });

        assertThatThrownBy(() -> interrupted.extract(PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessage("Reading the bill was interrupted.");
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
        assertThat(model.calls).isEqualTo(1);
    }

    @Test
    void settingsThatAllowNoAttemptOrANegativeWaitAreRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryingBillExtractor(new Scripted(), 0, BACKOFF));
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryingBillExtractor(new Scripted(), 2, Duration.ofSeconds(-1)));
    }

    private RetryingBillExtractor retrying(BillExtractor model, int maxAttempts) {
        return new RetryingBillExtractor(model, maxAttempts, BACKOFF, waits::add);
    }

    private static ExtractionException retryable(String message) {
        return new ExtractionException(ExtractionFailure.UNAVAILABLE, message, true, null);
    }

    /** Fails with each given exception in turn, then answers. */
    private static final class Scripted implements BillExtractor {

        private final Deque<ExtractionException> failures;
        private int calls;

        Scripted(ExtractionException... failures) {
            this.failures = new ArrayDeque<>(Arrays.asList(failures));
        }

        @Override
        public ExtractionResult extract(List<PageImage> pages) {
            calls++;
            if (!failures.isEmpty()) {
                throw failures.removeFirst();
            }
            return ANSWER;
        }
    }
}
